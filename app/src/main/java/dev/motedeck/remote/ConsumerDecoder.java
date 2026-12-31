package dev.motedeck.remote;

import static android.view.KeyEvent.KEYCODE_VOICE_ASSIST;

import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decodes numeric getevent -t output from one pre-verified Chromecast node.
 * Only the three supported logical keys are actionable. Never pass a combined device stream.
 */
final class ConsumerDecoder {
    interface Sink { void onSignal(int key, boolean down); }

    static final int MAX_LINE = 96;
    private static final int MAX_FRAME = 32;
    private static final Pattern EVENT = Pattern.compile(
            "\\[ *([0-9]{1,12})\\.([0-9]{6})\\][ \\t]+([0-9a-fA-F]{4})[ \\t]+"
                    + "([0-9a-fA-F]{4})[ \\t]+([0-9a-fA-F]{8})[ \\t]*");
    private static final int EV_SYN = 0, EV_KEY = 1, EV_MSC = 4, MSC_SCAN = 4;
    private static final int KEY_UNKNOWN = 240, KEY_VOICECOMMAND = 582, KEY_ASSISTANT = 583;

    static boolean handlesScan(int scan) {
        return scan==KEY_UNKNOWN || scan==KEY_VOICECOMMAND || scan==KEY_ASSISTANT;
    }

    // Track physical sources independently. An unlabelled release can only close one
    // unambiguous KEY_UNKNOWN press, never an explicit voice key.
    private static final int YT = 1, NF = 2, VOICE_SCAN = 4, VOICE_COMMAND = 8, ASSISTANT = 16;
    private static final int LEARNED = 32;
    private static final int VOICE_SOURCES = VOICE_SCAN | VOICE_COMMAND | ASSISTANT | LEARNED;
    private static final int OTHER_PAGE = -1, EMPTY_SCAN = -2;

    private final Sink sink;
    private final Runnable onCancel;
    private final IntConsumer candidate;
    private final int learnedSignal, unknownSources;
    private final int[] edges = new int[MAX_FRAME];
    private final int[] pending = new int[MAX_FRAME];
    private int pendingCount, unknownProbe;
    private boolean searchProbe;
    private int held, staged, scan, count, lines;
    private long start;
    private boolean dropping;

    ConsumerDecoder(Sink sink) { this(sink, () -> {}); }

    ConsumerDecoder(Sink sink, Runnable onCancel) {
        this(sink, onCancel, 0, ignored -> {});
    }

    ConsumerDecoder(Sink sink, Runnable onCancel, int learnedSignal, IntConsumer candidate) {
        this.sink = sink;
        this.onCancel = onCancel;
        this.candidate = candidate;
        this.learnedSignal = VoiceSignal.valid(learnedSignal) ? learnedSignal : 0;
        unknownSources = YT | NF | VOICE_SCAN
                | (VoiceSignal.scan(this.learnedSignal) == KEY_UNKNOWN ? LEARNED : 0);
    }

    void accept(String line) {
        if (line == null || line.length() > MAX_LINE) {
            drop();
            return;
        }
        Matcher match = EVENT.matcher(line);
        if (!match.matches()) {
            drop();
            return;
        }
        int type = Integer.parseInt(match.group(3), 16);
        int code = Integer.parseInt(match.group(4), 16);
        int value = Integer.parseUnsignedInt(match.group(5), 16);
        boolean report = type == EV_SYN && code == 0;
        if (dropping) {
            if (report) dropping = false;
            return;
        }

        // Members of a real input packet share a timestamp. Allow minor driver skew,
        // but never join a stale MSC_SCAN to a later key if a report was lost.
        long time = Long.parseLong(match.group(1)) * 1_000_000L + Integer.parseInt(match.group(2));
        if (lines == 0) start = time;
        if (time < start || time - start > 50_000L || ++lines > MAX_FRAME) {
            drop();
            if (report) dropping = false;
        } else if (report) {
            if (scan != 0 || (value != 0 && value != 1)) cancel();
            else commit();
        } else if (type == EV_SYN) {
            // SYN_DROPPED invalidates the current packet and all events up to the next report.
            drop();
        } else if (type == EV_MSC && code == MSC_SCAN && scan == 0) {
            // Never accept keyboard-page usages, even if their low bits match.
            if (value == 0 || value == 0x000c0000) scan = EMPTY_SCAN;
            else scan = (value >>> 16) == 0x000c ? value & 0xffff : OTHER_PAGE;
        } else if (type == EV_KEY) {
            int usage = scan;
            scan = 0;
            if (value == 0 || value == 1) key(code, usage, value == 1);
            else if (value != 2) drop(); // Kernel repeat is not a second press.
        } else if (scan != 0) {
            drop(); // MSC_SCAN applies only to the immediately following EV_KEY.
        }
    }

    private void key(int code, int usage, boolean down) {
        int source;
        if (code == KEY_UNKNOWN) {
            source = unknownSource(usage, down);
            if (source == 0) return;
        } else if (code == KEY_VOICECOMMAND || code == KEY_ASSISTANT) {
            if (usage == 0x77 || usage == 0x78) return;
            source = code == KEY_VOICECOMMAND ? VOICE_COMMAND : ASSISTANT;
        } else if (code == VoiceSignal.SEARCH) {
            if (usage != 0 && usage != VoiceSignal.AC_SEARCH) return;
            int signal = (code << 16) | usage;
            if (down) {
                if (searchProbe || (VoiceSignal.scan(learnedSignal) == code && (staged & LEARNED) != 0)) return;
                // Some remotes only include AC Search on the first press. Both
                // forms deliver the same Android search scan for this remote.
                if (VoiceSignal.scan(learnedSignal) != code) {
                    searchProbe = true;
                    pending[pendingCount++] = signal;
                    return;
                }
            } else {
                searchProbe = false;
                // A search release without MSC must not end a learned KEY_UNKNOWN hold.
                if (VoiceSignal.scan(learnedSignal) != code) return;
            }
            source = LEARNED;
        } else {
            return;
        }
        int group = (source & VOICE_SOURCES) != 0 ? VOICE_SOURCES : source;
        boolean wasDown = (staged & group) != 0;
        staged = down ? staged | source : staged & ~source;
        if (wasDown == ((staged & group) != 0)) return;
        int logical = source == YT ? Keys.YOUTUBE : source == NF ? Keys.NETFLIX : KEYCODE_VOICE_ASSIST;
        edges[count++] = down ? logical : -logical;
    }

    private int unknownSource(int usage, boolean down) {
        switch (usage) {
            case OTHER_PAGE: return 0;
            case 0x77: return YT;
            case 0x78: return NF;
            // Voice Command and AL Context-aware Desktop Assistant.
            case 0x00cf, 0x01cb: return VOICE_SCAN;
            case 0, EMPTY_SCAN:
                int active = staged & unknownSources;
                if (down) {
                    if (active == 0 && unknownProbe == 0) {
                        unknownProbe = -1; // Diagnostic only. There is no reproducible ID to bind.
                        pending[pendingCount++] = -1;
                    }
                    return 0;
                }
                if (Integer.bitCount(active) + (unknownProbe == 0 ? 0 : 1) > 1) {
                    drop();
                    return 0;
                }
                unknownProbe = 0;
                return active;
            default:
                int signal = (KEY_UNKNOWN << 16) | usage;
                if (!VoiceSignal.valid(signal)) return 0;
                if (signal == learnedSignal) return LEARNED;
                if (down && unknownProbe == 0) {
                    unknownProbe = signal;
                    pending[pendingCount++] = signal;
                } else if (!down && unknownProbe == signal) {
                    unknownProbe = 0;
                }
                return 0;
        }
    }

    private void commit() {
        held = staged;
        int size = count, probes = pendingCount;
        count = lines = pendingCount = 0;
        for (int i = 0; i < size; i++) sink.onSignal(Math.abs(edges[i]), edges[i] > 0);
        for (int i = 0; i < probes; i++) candidate.accept(pending[i]);
    }

    private void drop() {
        cancel();
        dropping = true;
    }

    /** Call when this node disconnects. A canceled hold must not synthesize a tap. */
    void cancel() {
        boolean active = held != 0;
        held = staged = scan = count = lines = 0;
        pendingCount = unknownProbe = 0;
        searchProbe = false;
        dropping = false;
        if (active) onCancel.run();
    }
}

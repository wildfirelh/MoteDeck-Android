package dev.motedeck.remote;

import static android.view.KeyEvent.KEYCODE_VOICE_ASSIST;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decodes numeric getevent -t output from one pre-verified Chromecast node.
 * Only the three supported logical keys survive parsing. Never pass a combined device stream.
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
    private static final int UNKNOWN_SOURCES = YT | NF | VOICE_SCAN;
    private static final int VOICE_SOURCES = VOICE_SCAN | VOICE_COMMAND | ASSISTANT;
    private static final int OTHER = -1;

    private final Sink sink;
    private final Runnable onCancel;
    private final int[] edges = new int[MAX_FRAME];
    private int held, staged, scan, count, lines;
    private long start;
    private boolean dropping;

    ConsumerDecoder(Sink sink) { this(sink, () -> {}); }

    ConsumerDecoder(Sink sink, Runnable onCancel) {
        this.sink = sink;
        this.onCancel = onCancel;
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
            scan = switch (value) {
                case 0x000c0077 -> YT;
                case 0x000c0078 -> NF;
                // Linux HID Consumer Voice Command (drivers/hid/hid-input.c, usage 0xcf).
                case 0x000c00cf -> VOICE_SCAN;
                default -> OTHER;
            };
        } else if (type == EV_KEY) {
            int source = scan;
            scan = 0;
            if (value == 0 || value == 1) key(code, source, value == 1);
            else if (value != 2) drop(); // Kernel repeat is not a second press.
        } else if (scan != 0) {
            drop(); // MSC_SCAN applies only to the immediately following EV_KEY.
        }
    }

    private void key(int code, int source, boolean down) {
        if (code == KEY_UNKNOWN) {
            if (source == OTHER) return;
            if (source == 0) {
                if (down) return;
                source = staged & UNKNOWN_SOURCES;
                if (source == 0) return;
                if (Integer.bitCount(source) != 1) {
                    drop();
                    return;
                }
            }
        } else if (code == KEY_VOICECOMMAND || code == KEY_ASSISTANT) {
            if (source == YT || source == NF) return;
            source = code == KEY_VOICECOMMAND ? VOICE_COMMAND : ASSISTANT;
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

    private void commit() {
        held = staged;
        int size = count;
        count = lines = 0;
        for (int i = 0; i < size; i++) sink.onSignal(Math.abs(edges[i]), edges[i] > 0);
    }

    private void drop() {
        cancel();
        dropping = true;
    }

    /** Call when this node disconnects. A canceled hold must not synthesize a tap. */
    void cancel() {
        boolean active = held != 0;
        held = staged = scan = count = lines = 0;
        dropping = false;
        if (active) onCancel.run();
    }
}

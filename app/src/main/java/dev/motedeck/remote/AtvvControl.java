package dev.motedeck.remote;

import java.util.function.Consumer;

/** Decodes the Chromecast ATVV control characteristic on a single serial clock. */
final class AtvvControl {
    private static final int SEARCH_ONLY = -1;
    private static final long PULSE_MS = 120, ECHO_MS = 50, MAX_HOLD_MS = 15_000;
    private final KeyRouter.Clock clock;
    private final Consumer<Boolean> edge;
    private final Runnable cancel;
    private Press active;
    private int lastSession;
    private long releasedAt = -1;

    private static final class Press {
        final long started;
        int session;
        Press(long started, int session) {
            this.started = started;
            this.session = session;
        }
    }

    AtvvControl(KeyRouter.Clock clock, Consumer<Boolean> edge, Runnable cancel) {
        this.clock = clock;
        this.edge = edge;
        this.cancel = cancel;
    }

    void accept(byte[] frame) {
        if (frame == null || frame.length == 0) return;
        boolean search = frame.length == 1 && frame[0] == 0x08;
        boolean start = frame.length == 4 && frame[0] == 0x04 && frame[1] == 0x03 && frame[2] == 0x02;
        boolean stop = frame.length <= 2 && frame[0] == 0x00;
        if (!search && !start && !stop) return;

        long now = clock.now();
        // Handle a delayed timer before it can merge a later press into this one.
        if (active != null && now - active.started >= timeout(active)) expire(active);
        if (stop) {
            // The remote may send STOP before unrelated buttons too.
            if (active != null) {
                releasedAt = now;
                lastSession = active.session;
                active = null;
                edge.accept(false);
            }
            return;
        }

        int session = search ? SEARCH_ONLY : frame[3] & 0xff;
        if (active != null) {
            // The same physical press can send START_SEARCH and a hold header
            // in either order. Only the latter establishes a real hold.
            if (start && active.session == SEARCH_ONLY) {
                active.session = session;
                schedule(active);
            }
            return;
        }
        // A trailing START_SEARCH or retransmitted header can arrive just after
        // STOP. A new session ID unambiguously starts a new press, even here.
        if (releasedAt >= 0 && now - releasedAt < ECHO_MS && (search || session == lastSession)) return;
        active = new Press(now, session);
        schedule(active);
        edge.accept(true);
    }

    private long timeout(Press press) {
        return press.session == SEARCH_ONLY ? PULSE_MS : MAX_HOLD_MS;
    }

    private void schedule(Press press) {
        long delay = Math.max(0, press.started + timeout(press) - clock.now());
        clock.post(() -> expire(press), delay);
    }

    private void expire(Press press) {
        if (active != press || clock.now() - press.started < timeout(press)) return;
        active = null;
        if (press.session == SEARCH_ONLY) edge.accept(false);
        else cancel.run(); // Lost release. Never synthesize a tap for a hold.
    }

    void reset() {
        releasedAt = -1;
        boolean pressed = active != null;
        active = null;
        if (pressed) cancel.run();
    }
}

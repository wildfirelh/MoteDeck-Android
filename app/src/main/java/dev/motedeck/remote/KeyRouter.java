package dev.motedeck.remote;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/** All key events and clock callbacks run on the same thread. */
public final class KeyRouter {
    public interface Clock {
        long now();
        void post(Runnable task, long delayMs);
    }

    private static final long DOUBLE_MS = 300;
    private static final long HOLD_MS = 520;
    private final Clock clock;
    // Ownership lasts until up, even after a timer fires or the foreground app changes.
    private final Set<Long> consumed = new HashSet<>();
    private final Map<Long, Press> pending = new HashMap<>();

    public KeyRouter(Clock clock) {
        this.clock = clock;
    }

    public boolean down(int deviceId, int rawKey, int repeatCount,
                        Action single, Action twice, Action hold,
                        BiPredicate<Action, Integer> dispatch) {
        long key = keyId(deviceId, rawKey);
        if (repeatCount > 0) return consumed.contains(key);

        // A fresh down replaces a press whose release was lost.
        consumed.remove(key);
        Press first = pending.remove(key);
        if (twice == Action.PASS && hold == Action.PASS) {
            if (single == Action.PASS || !dispatch.test(single, 0)) return false;
            consumed.add(key);
            return true;
        }

        long now = clock.now();
        boolean second = false;
        if (first != null && first.releasedAt >= 0 && first.single == single
                && first.twice == twice && first.hold == hold) {
            second = now - first.releasedAt < DOUBLE_MS;
            // The handler may still have an expired single queued behind this event.
            if (!second) first.tap();
        }
        Press press = new Press(now, second, single, twice, hold, dispatch);
        consumed.add(key);
        pending.put(key, press);
        if (hold != Action.PASS) {
            clock.post(() -> {
                // Match this exact press, since another down may have reused the same key.
                if (press.releasedAt < 0 && pending.remove(key, press)) {
                    dispatch.test(hold, 2);
                }
            }, HOLD_MS);
        }
        return true;
    }

    public boolean up(int deviceId, int rawKey, boolean canceled) {
        long key = keyId(deviceId, rawKey);
        if (!consumed.remove(key)) return false;
        Press press = pending.remove(key);
        if (press == null || canceled) return true;

        press.releasedAt = clock.now();
        if (press.hold != Action.PASS && press.releasedAt - press.startedAt >= HOLD_MS) {
            // Resolve a late hold timer here, before interpreting the release as a tap.
            press.dispatch.test(press.hold, 2);
        } else if (press.second) {
            press.dispatch.test(press.twice, 1);
        } else if (press.twice != Action.PASS) {
            pending.put(key, press);
            clock.post(() -> {
                if (pending.remove(key, press)) press.tap();
            }, DOUBLE_MS);
        } else {
            press.tap();
        }
        return true;
    }

    public void cancelPending() {
        pending.clear();
    }

    public void clear() {
        cancelPending();
        consumed.clear();
    }

    private static long keyId(int deviceId, int keyCode) {
        return ((long) deviceId << 32) | (keyCode & 0xffffffffL);
    }

    private static final class Press {
        final long startedAt;
        final boolean second;
        final Action single, twice, hold;
        final BiPredicate<Action, Integer> dispatch;
        long releasedAt = -1;

        Press(long startedAt, boolean second, Action single, Action twice, Action hold,
              BiPredicate<Action, Integer> dispatch) {
            this.startedAt = startedAt;
            this.second = second;
            this.single = single;
            this.twice = twice;
            this.hold = hold;
            this.dispatch = dispatch;
        }

        void tap() {
            if (single != Action.PASS) dispatch.test(single, 0);
        }
    }
}

package dev.motedeck.remote;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import org.junit.Test;

public class AtvvControlTest {
    private final TestClock clock = new TestClock();
    private final List<String> events = new ArrayList<>();
    private final AtvvControl control = new AtvvControl(clock,
            down -> events.add(down ? "down" : "up"), () -> events.add("cancel"));

    private void frame(int... data) {
        byte[] bytes = new byte[data.length];
        for (int i = 0; i < data.length; i++) bytes[i] = (byte)data[i];
        control.accept(bytes);
    }

    private void expect(String... expected) { assertEquals(Arrays.asList(expected), events); }

    @Test public void onlyExactPhysicalStartsAndStopsAreAccepted() {
        control.accept(null);
        frame();
        frame(0);
        frame(0, 2);
        frame(8, 0);
        frame(4);
        frame(4, 3, 2);
        frame(4, 3, 2, 1, 0);
        frame(4, 0, 2, 0);
        frame(4, 3, 1, 1);
        frame(11, 1, 0, 2, 3, 0, 160, 0, 0);
        expect();
        frame(4, 3, 2, 255);
        frame(0, 2, 0);
        frame(10, 2, 0, 0, 0, 0, 0);
        expect("down");
        frame(0, 2);
        frame(0);
        expect("down", "up");
    }

    @Test public void searchWithoutReleaseIsOneTapAndDoesNotExtendOnDuplicates() {
        frame(8);
        clock.advance(66);
        frame(8);
        clock.advance(53);
        expect("down");
        clock.advance(1);
        expect("down", "up");
        frame(0, 2);
        clock.advance(16_000);
        expect("down", "up");
    }

    @Test public void holdHeaderThenSearchWaitsForOnlyOneRealRelease() {
        frame(4, 3, 2, 70);
        clock.advance(47);
        frame(8);
        clock.advance(700);
        frame(4, 3, 2, 70);
        frame(8);
        expect("down");
        frame(0, 2);
        frame(0, 2);
        clock.advance(16_000);
        expect("down", "up");
    }

    @Test public void searchUpgradedToHoldIgnoresQueuedPulseTimer() {
        frame(8);
        clock.advance(119);
        frame(4, 3, 2, 0);
        clock.advance(620);
        expect("down");
        frame(0);
        clock.advance(15_000);
        expect("down", "up");
    }

    @Test public void lateEchoIsIgnoredButNewSessionCanStartImmediately() {
        frame(4, 3, 2, 255);
        clock.advance(36);
        frame(0, 2);
        clock.advance(9);
        frame(8);
        frame(4, 3, 2, 255);
        expect("down", "up");
        frame(4, 3, 2, 0);
        frame(8);
        frame(0);
        expect("down", "up", "down", "up");
    }

    @Test public void explicitEarlyReleaseDoesNotShortenSecondPulse() {
        frame(8);
        clock.advance(20);
        frame(0);
        clock.advance(55);
        frame(8);
        clock.advance(119);
        expect("down", "up", "down");
        clock.advance(1);
        expect("down", "up", "down", "up");
    }

    @Test public void twoStandalonePulsesRemainSeparateEvenWithDelayedTimer() {
        frame(8);
        clock.now += 121;
        frame(8);
        clock.advance(2);
        expect("down", "up", "down");
        clock.advance(118);
        expect("down", "up", "down", "up");
    }

    @Test public void missingReleaseCancelsHoldFromOriginalStartExactlyOnce() {
        frame(8);
        clock.advance(30);
        frame(4, 3, 2, 4);
        clock.advance(14_969);
        expect("down");
        clock.advance(1);
        frame(0, 2);
        control.reset();
        expect("down", "cancel");
    }

    @Test public void disconnectClearsEchoGuardAndInvalidatesTimers() {
        frame(8);
        control.reset();
        control.reset();
        clock.advance(20);
        frame(4, 3, 2, 7);
        clock.advance(200);
        expect("down", "cancel", "down");
        control.reset();
        frame(0);
        frame(4, 3, 2, 7);
        clock.advance(14_900);
        frame(0);
        control.reset();
        frame(8);
        clock.advance(120);
        expect("down", "cancel", "down", "cancel", "down", "up", "down", "up");
    }

    private static final class TestClock implements KeyRouter.Clock {
        final TreeMap<Long, List<Runnable>> tasks = new TreeMap<>();
        long now;
        public long now() { return now; }
        public void post(Runnable task, long delayMs) {
            tasks.computeIfAbsent(now + delayMs, ignored -> new ArrayList<>()).add(task);
        }
        void advance(long ms) {
            long end = now + ms;
            while (!tasks.isEmpty() && tasks.firstKey() <= end) {
                now = Math.max(now, tasks.firstKey());
                tasks.pollFirstEntry().getValue().forEach(Runnable::run);
            }
            now = end;
        }
    }
}

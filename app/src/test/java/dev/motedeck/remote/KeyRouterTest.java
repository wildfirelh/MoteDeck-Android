package dev.motedeck.remote;

import static dev.motedeck.remote.Action.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.Test;

public class KeyRouterTest {
    private final FakeClock clock = new FakeClock();
    private final KeyRouter router = new KeyRouter(clock);
    private final List<String> sent = new ArrayList<>();

    private boolean send(Action action, int slot) {
        return sent.add(action.name() + slot);
    }

    private void expect(String... expected) {
        assertEquals(Arrays.asList(expected), sent);
    }

    private void down() {
        assertTrue(router.down(1, 20, 0, NEXT, TAP, BACK, this::send));
    }

    private void up() {
        assertTrue(router.up(1, 20, false));
    }

    @Test public void ordinarySingleIsInstantAndNeverRepeats() {
        assertTrue(router.down(1, 20, 0, NEXT, PASS, PASS, this::send));
        expect("NEXT0");
        assertTrue(router.down(1, 20, 1, PASS, PASS, PASS, this::send));
        clock.advance(600);
        up();
        assertFalse(router.up(1, 20, false));
        expect("NEXT0");
    }

    @Test public void nativePressStaysNativeWhenMappingBecomesActive() {
        assertFalse(router.down(1, 20, 0, PASS, PASS, PASS, this::send));
        assertFalse(router.down(1, 20, 1, NEXT, TAP, BACK, this::send));
        assertFalse(router.up(1, 20, false));
        clock.advance(600);
        expect();
    }

    @Test public void rejectedImmediateActionPassesThroughUntilNextPress() {
        assertFalse(router.down(1, 20, 0, NEXT, PASS, PASS, (action, slot) -> false));
        assertFalse(router.down(1, 20, 1, NEXT, PASS, PASS, this::send));
        assertFalse(router.up(1, 20, false));
        assertTrue(router.down(1, 20, 0, NEXT, PASS, PASS, this::send));
        up();
        expect("NEXT0");
    }

    @Test public void withHoldOnlySingleFiresOnRelease() {
        assertTrue(router.down(1, 20, 0, NEXT, PASS, HOME, this::send));
        clock.advance(519);
        expect();
        up();
        expect("NEXT0");
        clock.advance(600);
        expect("NEXT0");
    }

    @Test public void doubleWindowStartsOnReleaseAndOutlivesCanceledHoldTimer() {
        down();
        clock.advance(450);
        up();
        clock.advance(299);
        expect();
        clock.advance(1);
        expect("NEXT0");
    }

    @Test public void secondDownClaimsDoubleEvenIfSecondReleaseComesLater() {
        down();
        clock.advance(50);
        up();
        clock.advance(299);
        down();
        clock.advance(400);
        expect();
        up();
        clock.advance(600);
        expect("TAP1");
    }

    @Test public void thirdTapBeginsAnotherSequence() {
        for (int i = 0; i < 3; i++) {
            down();
            up();
            clock.advance(80);
        }
        expect("TAP1");
        clock.advance(600);
        expect("TAP1", "NEXT0");
    }

    @Test public void longHoldFiresWithoutRepeatsAndSwallowsAnyLaterRepeats() {
        down();
        clock.advance(519);
        expect();
        clock.advance(1);
        expect("BACK2");
        assertTrue(router.down(1, 20, 1, NEXT, TAP, BACK, this::send));
        clock.advance(1000);
        up();
        clock.advance(600);
        expect("BACK2");
    }

    @Test public void heldSecondPressOverridesDouble() {
        down();
        up();
        clock.advance(100);
        down();
        clock.advance(520);
        up();
        clock.advance(600);
        expect("BACK2");
    }

    @Test public void unboundSingleIsConsumedWithoutDispatch() {
        assertTrue(router.down(1, 20, 0, PASS, TAP, PASS, this::send));
        up();
        clock.advance(300);
        assertTrue(router.down(1, 20, 0, PASS, PASS, BACK, this::send));
        up();
        clock.advance(600);
        expect();
    }

    @Test public void devicesAndPhysicalKeysNeverCompleteEachOthersGestures() {
        down();
        up();
        assertTrue(router.down(2, 20, 0, PREVIOUS, TAP, BACK, this::send));
        assertTrue(router.down(1, 19, 0, LEFT, TAP, BACK, this::send));
        assertFalse(router.up(2, 19, false));
        assertTrue(router.up(2, 20, false));
        clock.advance(520);
        assertTrue(router.up(1, 19, false));
        expect("NEXT0", "PREVIOUS0", "BACK2");
    }

    @Test public void canceledReleasesDiscardSingleAndDouble() {
        down();
        assertTrue(router.up(1, 20, true));
        down();
        up();
        down();
        assertTrue(router.up(1, 20, true));
        clock.advance(900);
        expect();
    }

    @Test public void appSwitchCancelsTimersButConsumesOwnedRepeatsAndUps() {
        down();
        up();
        assertTrue(router.down(2, 20, 0, PREVIOUS, PASS, HOME, this::send));
        router.cancelPending();
        assertTrue(router.down(2, 20, 1, PASS, PASS, PASS, this::send));
        assertTrue(router.up(2, 20, false));
        down();
        up();
        clock.advance(600);
        expect("NEXT0");
    }

    @Test public void disconnectForgetsHeldKeysAndInvalidatesTimers() {
        down();
        router.clear();
        assertFalse(router.down(1, 20, 1, PASS, PASS, PASS, this::send));
        assertFalse(router.up(1, 20, false));
        clock.advance(600);
        expect();
    }

    @Test public void freshDownReplacesLostReleaseAndInvalidatesItsTimer() {
        down();
        clock.advance(500);
        down();
        clock.advance(30);
        expect();
        assertFalse(router.down(1, 20, 0, PASS, PASS, PASS, this::send));
        assertFalse(router.up(1, 20, false));
        clock.advance(600);
        expect();
    }

    @Test public void changedMappingCannotCompleteStaleDouble() {
        down();
        up();
        assertTrue(router.down(1, 20, 0, PREVIOUS, TAP, BACK, this::send));
        up();
        clock.advance(600);
        expect("PREVIOUS0");
    }

    @Test public void queuedHoldTimeoutLosesRaceToReleaseWithoutFiringTwice() {
        down();
        clock.time += 520;
        up();
        expect("BACK2");
        clock.advance(600);
        expect("BACK2");
    }

    @Test public void queuedSingleTimeoutCannotTurnAnExpiredTapIntoADouble() {
        down();
        up();
        clock.time += 300;
        down();
        expect("NEXT0");
        up();
        clock.advance(600);
        expect("NEXT0", "NEXT0");
    }

    private static final class FakeClock implements KeyRouter.Clock {
        final TreeMap<Long, List<Runnable>> tasks = new TreeMap<>();
        long time;

        @Override public long now() { return time; }

        @Override public void post(Runnable task, long delayMs) {
            tasks.computeIfAbsent(time + delayMs, key -> new ArrayList<>()).add(task);
        }

        void advance(long ms) {
            long end = time + ms;
            while (!tasks.isEmpty() && tasks.firstKey() <= end) {
                Map.Entry<Long, List<Runnable>> entry = tasks.pollFirstEntry();
                time = Math.max(time, entry.getKey());
                entry.getValue().forEach(Runnable::run);
            }
            time = end;
        }
    }
}

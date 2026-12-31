package dev.motedeck.remote;

import static org.junit.Assert.*;

import org.junit.Test;

public class ActionTest {
    @Test public void nextSwipesUpAndPreviousSwipesDown() {
        assertTrue(Action.NEXT.startY > Action.NEXT.endY);
        assertTrue(Action.PREVIOUS.startY < Action.PREVIOUS.endY);
        assertEquals(Action.NEXT.startX, Action.NEXT.endX, 0);
        assertEquals(Action.PREVIOUS.startX, Action.PREVIOUS.endX, 0);
    }

    @Test public void horizontalSwipesFollowFingerDirection() {
        assertTrue(Action.LEFT.startX > Action.LEFT.endX);
        assertTrue(Action.RIGHT.startX < Action.RIGHT.endX);
        assertEquals(Action.LEFT.startY, Action.LEFT.endY, 0);
        assertEquals(Action.RIGHT.startY, Action.RIGHT.endY, 0);
    }

    @Test public void gesturesStayInsideDisplayAndTapHasNoMovement() {
        for (Action action : new Action[]{Action.PASS, Action.BACK, Action.HOME}) {
            assertFalse(action.isGesture());
            assertFalse(action.isSwipe());
        }
        for (Action action : new Action[]{Action.NEXT, Action.PREVIOUS, Action.LEFT,
                                         Action.RIGHT, Action.TAP}) {
            assertTrue(action.isGesture());
            assertEquals(action != Action.TAP, action.isSwipe());
            for (float value : new float[]{action.startX, action.startY, action.endX, action.endY}) {
                assertTrue(value > 0 && value < 1);
            }
        }
        assertEquals(0.5f, Action.TAP.startX, 0);
        assertEquals(0.5f, Action.TAP.startY, 0);
    }
}

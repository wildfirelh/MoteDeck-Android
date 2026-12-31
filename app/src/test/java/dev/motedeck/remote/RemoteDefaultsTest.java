package dev.motedeck.remote;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static android.view.KeyEvent.*;
import static org.junit.Assert.*;

public class RemoteDefaultsTest {
    @Test public void upperAndLowerRingHaveMatchingPageKeyAliases() {
        assertEquals(Action.PREVIOUS, Profiles.defaultAction(KEYCODE_DPAD_UP));
        assertEquals(Action.PREVIOUS, Profiles.defaultAction(KEYCODE_PAGE_UP));
        assertEquals(Action.NEXT, Profiles.defaultAction(KEYCODE_DPAD_DOWN));
        assertEquals(Action.NEXT, Profiles.defaultAction(KEYCODE_PAGE_DOWN));
        assertTrue(Keys.supported(KEYCODE_PAGE_UP));
        assertTrue(Keys.supported(KEYCODE_PAGE_DOWN));
    }

    @Test public void centerAndEnterShareTheSameOptionalBinding() {
        assertEquals(KEYCODE_DPAD_CENTER, Keys.canonical(KEYCODE_ENTER));
        assertEquals(KEYCODE_DPAD_CENTER, Keys.canonical(KEYCODE_NUMPAD_ENTER));
        assertEquals(Action.PASS, Profiles.defaultAction(KEYCODE_DPAD_CENTER));
    }

    @Test public void systemAndVolumeKeysAreOptIn() {
        for (int key : new int[] {KEYCODE_VOLUME_UP, KEYCODE_VOLUME_DOWN, KEYCODE_VOLUME_MUTE,
                KEYCODE_HOME, KEYCODE_BACK, KEYCODE_POWER, KEYCODE_ASSIST, KEYCODE_TV_INPUT}) {
            assertTrue(Keys.supported(key));
            assertEquals(Action.PASS, Profiles.defaultAction(key));
        }
        for (int key : new int[] {KEYCODE_A, KEYCODE_1,
                KEYCODE_UNKNOWN, KEYCODE_SPACE, KEYCODE_DEL}) assertFalse(Keys.supported(key));
    }

    @Test public void eachRemoteControlHasOneRowAndExtrasAlwaysPassByDefault() {
        Set<Integer> rows = new HashSet<>();
        for (int key : Keys.MAIN) assertTrue(rows.add(Keys.canonical(key)));
        for (int key : Keys.EXTRA) {
            assertTrue(rows.add(Keys.canonical(key)));
            assertEquals(Action.PASS, Profiles.defaultAction(key));
        }
    }

    @Test public void volumeOverlayDoesNotReplaceForegroundButOtherWindowsDo() {
        assertTrue(RemoteService.isVolumePanel("com.android.systemui",
                "com.android.systemui.volume.VolumeDialogImpl$CustomDialog"));
        assertFalse(RemoteService.isVolumePanel("com.android.systemui", "NotificationShade"));
        assertFalse(RemoteService.isVolumePanel("other.package", "VolumeActivity"));
        assertFalse(RemoteService.isVolumePanel(null, "VolumeActivity"));
    }
}

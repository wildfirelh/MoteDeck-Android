package dev.motedeck.remote;

import org.junit.Test;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;

public class KeySignalTest {
    private final KeySignal sample=new KeySignal("remote",KEYCODE_UNKNOWN,240,0x301);

    @Test public void onlyLinuxUnknownAndAndroidUnknownTogetherCountAsAmbiguous() {
        assertTrue(sample.ambiguous());
        assertFalse(KeySignal.ambiguous(240,240));
        assertFalse(KeySignal.ambiguous(0,239));
        assertFalse(KeySignal.ambiguous(0,241));
        assertFalse(KeySignal.ambiguous(KEYCODE_VOICE_ASSIST,582));
    }

    @Test public void avoidOldLastWriterWinsAliasesWithoutBreakingNormalAliases() {
        assertTrue(KeySignal.legacy("deviceKey/remote/0/240"));
        assertFalse(KeySignal.legacy(sample.alias()));
        assertNotEquals("deviceKey/remote/0/240",sample.alias());
        assertEquals("deviceKey/remote/0/239",new KeySignal("remote",0,239,0x301).alias());
        assertEquals("deviceKey/remote/19/103",new KeySignal("remote",19,103,0x301).alias());
    }

    @Test public void sharedSignalStaysLocalToItsRemoteAndInputSource() {
        assertNotEquals(sample.alias(),new KeySignal("other",0,240,0x301).alias());
        assertNotEquals(sample.alias(),new KeySignal("remote",0,240,0x101).alias());
        assertNotEquals(KeySignal.routingId(0,240,0x301),KeySignal.routingId(0,240,0x101));
        assertEquals(-239,KeySignal.routingId(0,239,0x301));
        assertEquals(19,KeySignal.routingId(19,103,0x301));
    }

    @Test public void equalTimeAloneIsNotADuplicate() {
        assertTrue(sample.samePress(11,123,new KeySignal("remote",0,240,0x301),11,123));
        assertFalse(sample.samePress(11,123,sample,12,123));
        assertFalse(sample.samePress(11,123,sample,11,124));
        assertFalse(sample.samePress(11,123,new KeySignal("remote",0,239,0x301),11,123));
        assertFalse(sample.samePress(11,123,new KeySignal("remote",0,240,0x101),11,123));
    }

    @Test public void rawServiceOnlyRoutesThreeKeysAndSharedKeyDefaultsToPassThrough() {
        for (int scan:new int[]{240,582,583}) assertTrue(ConsumerDecoder.handlesScan(scan));
        for (int scan:new int[]{0,103,108,KEYCODE_ASSIST,KEYCODE_VOICE_ASSIST})
            assertFalse(ConsumerDecoder.handlesScan(scan));
        for (int key : new int[]{Keys.YOUTUBE, Keys.NETFLIX, KEYCODE_VOICE_ASSIST})
            assertTrue(Keys.dedicated(key));
        for (int key : new int[]{Keys.SHARED, KEYCODE_DPAD_UP, KEYCODE_A, 240, KEYCODE_UNKNOWN})
            assertFalse(Keys.dedicated(key));
        assertTrue(Keys.supported(Keys.SHARED));
        assertEquals(Action.PASS,Profiles.defaultAction(Keys.SHARED));
    }
}

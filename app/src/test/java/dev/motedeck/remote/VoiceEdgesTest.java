package dev.motedeck.remote;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceEdgesTest {
    private final VoiceEdges keys=new VoiceEdges();

    @Test public void onlyFirstSourceReleasesAHold() {
        assertTrue(keys.accept(true,true,0));
        assertTrue(keys.bluetoothHeld());
        assertFalse(keys.accept(false,true,30));
        assertFalse(keys.accept(false,false,200));
        assertFalse(keys.accept(true,true,210));
        assertTrue(keys.accept(true,false,550));
        assertFalse(keys.bluetoothHeld());
    }

    @Test public void crossChannelEchoCannotBecomeASecondTap() {
        assertTrue(keys.accept(false,true,0));
        assertTrue(keys.accept(false,false,30));
        assertFalse(keys.accept(true,true,42));
        assertFalse(keys.accept(true,false,68));
        assertTrue(keys.accept(false,true,80));
        assertTrue(keys.accept(false,false,120));
        assertTrue(keys.accept(true,true,300));
    }

    @Test public void disconnectDropsOwnershipAndEchoWindow() {
        assertTrue(keys.accept(true,true,5));
        keys.reset();
        assertFalse(keys.accept(true,false,10));
        assertTrue(keys.accept(false,true,25));
        assertFalse(keys.bluetoothHeld());
    }
}

package dev.motedeck.remote;

/** Some firmware reports one press on both HID and ATVV. Keep the first source's release. */
final class VoiceEdges {
    private static final int NONE=0, HID=1, ATVV=2;
    private int owner,lastSource;
    private long lastDown;

    boolean accept(boolean bluetooth,boolean down,long now) {
        int source=bluetooth?ATVV:HID;
        if (down) {
            if (owner!=NONE || lastSource!=NONE && lastSource!=source && now-lastDown<150) return false;
            lastSource=owner=source;
            lastDown=now;
        } else {
            if (owner!=source) return false;
            owner=NONE;
        }
        return true;
    }

    boolean bluetoothHeld() { return owner==ATVV; }
    void reset() { owner=lastSource=NONE; }
}

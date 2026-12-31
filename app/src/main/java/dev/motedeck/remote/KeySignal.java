package dev.motedeck.remote;

import android.view.KeyEvent;

/** Persistent aliases must use stable device identity, never the temporary input ID or press time. */
final class KeySignal {
    final String descriptor;
    final int code, scan, source;

    KeySignal(String descriptor,int code,int scan,int source) {
        this.descriptor=descriptor;
        this.code=code;
        this.scan=scan;
        this.source=source;
    }

    static boolean ambiguous(int code,int scan) {
        return code==KeyEvent.KEYCODE_UNKNOWN && scan==240; // Linux KEY_UNKNOWN
    }

    boolean ambiguous() { return ambiguous(code,scan); }

    static int routingId(int code,int scan,int source) {
        if (ambiguous(code,scan)) return Integer.MIN_VALUE | source;
        return code==KeyEvent.KEYCODE_UNKNOWN ? -scan : code;
    }

    String alias() {
        // 2.0.1 recorded the last button learned for 0/240. Never reuse that guess.
        String base="deviceKey/"+descriptor+"/"+code+"/"+scan;
        return ambiguous() ? base+"/"+source : base;
    }

    static boolean legacy(String name) {
        return name.startsWith("deviceKey/") && name.endsWith("/0/240");
    }

    boolean samePress(int deviceId,long time,KeySignal other,int otherDevice,long otherTime) {
        return other!=null && deviceId==otherDevice && time==otherTime && source==other.source
                && code==other.code && scan==other.scan && descriptor.equals(other.descriptor);
    }
}

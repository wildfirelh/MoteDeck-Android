package dev.motedeck.remote;

/** Stable identifier for one explicitly approved Consumer-page button on one remote. */
final class VoiceSignal {
    static final int SEARCH = 217, UNKNOWN = 240;
    static final int AC_SEARCH = 0x0221;
    private VoiceSignal() {}

    static int scan(int signal) { return signal >>> 16; }
    static int usage(int signal) { return signal & 0xffff; }

    static boolean valid(int signal) {
        int id = usage(signal);
        return switch (scan(signal)) {
            case SEARCH -> id == 0 || id == AC_SEARCH;
            case UNKNOWN -> id == AC_SEARCH || reserved(id);
            default -> false;
        };
    }

    // Only unassigned IDs from USB HID Usage Tables 1.6, Consumer Page, section 15.
    // Known controls (including volume, camera, app launch and navigation) cannot be learned.
    // https://www.usb.org/sites/default/files/hut1_6.pdf#page=126
    private static boolean reserved(int id) {
        return id >= 0x0007 && id <= 0x001f || id >= 0x0023 && id <= 0x002f
                || id >= 0x0037 && id <= 0x003f || id >= 0x0049 && id <= 0x005f
                || id == 0x009f || id >= 0x00a5 && id <= 0x00af
                || id >= 0x00da && id <= 0x00df || id >= 0x00eb && id <= 0x00ef
                || id >= 0x00f6 && id <= 0x00ff || id >= 0x010e && id <= 0x014f
                || id >= 0x0156 && id <= 0x015f || id >= 0x016b && id <= 0x016f
                || id >= 0x0175 && id <= 0x017f || id == 0x01bb
                || id >= 0x01cc && id <= 0x01ff || id >= 0x020a && id <= 0x0219
                || id >= 0x02a3 && id <= 0x02af || id >= 0x02b1 && id <= 0x02bf
                || id >= 0x02cd && id <= 0x02cf || id >= 0x02d5 && id <= 0x04ff
                || id >= 0x0515;
    }
}

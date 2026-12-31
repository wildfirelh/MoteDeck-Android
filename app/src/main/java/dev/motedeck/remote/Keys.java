package dev.motedeck.remote;

import android.os.Build;
import android.view.InputDevice;
import android.view.KeyEvent;
import static android.view.KeyEvent.*;

// Key codes are numeric constants. New codes can be imported on an older phone without calling new APIs.
@android.annotation.SuppressLint("InlinedApi")
final class Keys {
    private Keys() {}

    // These logical labels have no universal Android key codes. Learn them per input device.
    static final int YOUTUBE = 10001, NETFLIX = 10002, SHARED = 10003;
    static final int[] MAIN = { KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER,
            KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT, KEYCODE_BACK, KEYCODE_VOICE_ASSIST,
            KEYCODE_HOME, KEYCODE_VOLUME_MUTE, YOUTUBE, NETFLIX, KEYCODE_POWER, KEYCODE_TV_INPUT,
            KEYCODE_VOLUME_UP, KEYCODE_VOLUME_DOWN };
    static final int[] EXTRA = { SHARED, KEYCODE_MUTE, KEYCODE_MEDIA_PLAY_PAUSE, KEYCODE_MEDIA_NEXT, KEYCODE_MEDIA_PREVIOUS,
            KEYCODE_CHANNEL_UP, KEYCODE_CHANNEL_DOWN, KEYCODE_MEDIA_PLAY, KEYCODE_MEDIA_PAUSE,
            KEYCODE_BUTTON_A, KEYCODE_BUTTON_B, KEYCODE_BUTTON_X, KEYCODE_BUTTON_Y,
            KEYCODE_BOOKMARK, KEYCODE_MENU, KEYCODE_PROG_RED, KEYCODE_PROG_GREEN,
            KEYCODE_PROG_YELLOW, KEYCODE_PROG_BLUE, KEYCODE_MEDIA_REWIND, KEYCODE_MEDIA_FAST_FORWARD,
            KEYCODE_BUTTON_1, KEYCODE_BUTTON_2, KEYCODE_BUTTON_3, KEYCODE_BUTTON_4,
            KEYCODE_F1, KEYCODE_F2, KEYCODE_F3, KEYCODE_F4, KEYCODE_F5, KEYCODE_F6, KEYCODE_F7,
            KEYCODE_F8, KEYCODE_F9, KEYCODE_F10, KEYCODE_F11, KEYCODE_F12, KEYCODE_MEDIA_STOP, KEYCODE_MEDIA_SKIP_FORWARD,
            KEYCODE_MEDIA_SKIP_BACKWARD, KEYCODE_NAVIGATE_NEXT, KEYCODE_NAVIGATE_PREVIOUS,
            KEYCODE_MEDIA_RECORD, KEYCODE_SEARCH, KEYCODE_APP_SWITCH, KEYCODE_EXPLORER,
            KEYCODE_GUIDE, KEYCODE_SETTINGS, KEYCODE_CAPTIONS, KEYCODE_INFO, KEYCODE_TV,
            KEYCODE_VIDEO_APP_1, KEYCODE_VIDEO_APP_2, KEYCODE_VIDEO_APP_3, KEYCODE_VIDEO_APP_4,
            KEYCODE_VIDEO_APP_5, KEYCODE_VIDEO_APP_6, KEYCODE_MUSIC, KEYCODE_ALL_APPS };

    // Treat page controls like their corresponding arrows on remotes with alternate firmware.
    static int canonical(int key) {
        return switch (key) {
            case KEYCODE_ASSIST -> KEYCODE_VOICE_ASSIST;
            case KEYCODE_TV_POWER -> KEYCODE_POWER;
            case KEYCODE_PAGE_UP -> KEYCODE_DPAD_UP;
            case KEYCODE_PAGE_DOWN -> KEYCODE_DPAD_DOWN;
            case KEYCODE_ENTER, KEYCODE_NUMPAD_ENTER -> KEYCODE_DPAD_CENTER;
            default -> key;
        };
    }

    static boolean supported(int key) {
        int normalized = canonical(key);
        for (int k : MAIN) if (k == normalized) return true;
        for (int k : EXTRA) if (k == normalized) return true;
        return false;
    }

    static String label(int key) {
        return switch (key) {
            case KEYCODE_BACK -> "返回键";
            case KEYCODE_HOME -> "主页键";
            case KEYCODE_VOICE_ASSIST, KEYCODE_ASSIST -> "语音助手";
            case KEYCODE_POWER, KEYCODE_TV_POWER -> "电源键";
            case YOUTUBE -> "YouTube";
            case NETFLIX -> "Netflix";
            case SHARED -> "共享键";
            case KEYCODE_UNKNOWN -> "未命名按键";
            case KEYCODE_DPAD_UP -> "上键";
            case KEYCODE_DPAD_DOWN -> "下键";
            case KEYCODE_DPAD_LEFT -> "左键";
            case KEYCODE_DPAD_RIGHT -> "右键";
            case KEYCODE_DPAD_CENTER -> "确认键";
            case KEYCODE_ENTER, KEYCODE_NUMPAD_ENTER -> "回车键";
            case KEYCODE_PAGE_UP -> "上一页";
            case KEYCODE_PAGE_DOWN -> "下一页";
            case KEYCODE_VOLUME_UP -> "音量加";
            case KEYCODE_VOLUME_DOWN -> "音量减";
            case KEYCODE_VOLUME_MUTE -> "静音";
            case KEYCODE_MUTE -> "麦克风静音";
            case KEYCODE_MEDIA_PLAY_PAUSE -> "播放 / 暂停";
            case KEYCODE_MEDIA_PLAY -> "播放";
            case KEYCODE_MEDIA_PAUSE -> "暂停";
            case KEYCODE_MEDIA_NEXT -> "下一曲";
            case KEYCODE_MEDIA_PREVIOUS -> "上一曲";
            case KEYCODE_CHANNEL_UP -> "频道加";
            case KEYCODE_CHANNEL_DOWN -> "频道减";
            case KEYCODE_TV_INPUT -> "信号源";
            case KEYCODE_MENU -> "菜单键";
            case KEYCODE_SEARCH -> "搜索";
            case KEYCODE_VIDEO_APP_1, KEYCODE_VIDEO_APP_2, KEYCODE_VIDEO_APP_3,
                    KEYCODE_VIDEO_APP_4, KEYCODE_VIDEO_APP_5, KEYCODE_VIDEO_APP_6 ->
                    "视频应用键 " + (key - KEYCODE_VIDEO_APP_1 + 1);
            default -> KeyEvent.keyCodeToString(key).replace("KEYCODE_", "");
        };
    }

    static boolean special(int code) {
        return switch (canonical(code)) {
            case KEYCODE_HOME, KEYCODE_POWER, KEYCODE_BACK, KEYCODE_VOICE_ASSIST,
                    KEYCODE_APP_SWITCH, KEYCODE_ALL_APPS -> true;
            default -> false;
        };
    }

    static boolean needsLearning(int code) { return code == YOUTUBE || code == NETFLIX || code == SHARED; }

    static boolean dedicated(int code) { return code==YOUTUBE || code==NETFLIX || code==KEYCODE_VOICE_ASSIST; }
    static boolean directCandidate(KeyEvent e) {
        return ConsumerDecoder.handlesScan(e.getScanCode());
    }

    // Never learn typing, credential input, or the phone's software navigation buttons.
    static boolean detectable(KeyEvent e) {
        int k = e.getKeyCode();
        if (needsLearning(k) || (special(k) && !external(e.getDevice()))) return false;
        if (supported(k)) return true;
        if (!external(e.getDevice()) || e.getScanCode() <= 0) return false;
        return k == KEYCODE_UNKNOWN || (!e.isPrintingKey() && !KeyEvent.isModifierKey(k)
                && k != KEYCODE_DEL && k != KEYCODE_FORWARD_DEL && k != KEYCODE_TAB);
    }

    static String actionLabel(Action action) { return action.title; }

    static boolean external(InputDevice device) {
        if (device == null || device.isVirtual()) return false;
        if (Build.VERSION.SDK_INT >= 29) return device.isExternal();
        return device.getVendorId() != 0 || device.getProductId() != 0;
    }
}

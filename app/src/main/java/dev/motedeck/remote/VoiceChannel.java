package dev.motedeck.remote;

/** The only data sent over Binder for the optional control channel. No payload or address. */
final class VoiceChannel {
    static final int OFF=0, CONNECTING=1, DISCOVERING=2, SUBSCRIBING=3, READY=4;
    static final int NO_CONTEXT=10, DENIED=11, NO_ADDRESS=12, NOT_BONDED=13, BLUETOOTH_OFF=14,
            NO_SERVICE=15, NO_CONTROL=16, FAILED=17, LOST=18, TIMEOUT=19, REJECTED=20;
    static final int DOWN=30, UP=31, CANCEL=32;

    private VoiceChannel() {}

    static boolean pending(int state) { return state>=CONNECTING && state<=SUBSCRIBING; }

    static String label(int state) {
        return switch (state) {
            case OFF -> "可选 · 方向键正常但黑键没反应时试用";
            case CONNECTING -> "正在连接指定的遥控器…";
            case DISCOVERING -> "正在查找语音控制服务…";
            case SUBSCRIBING -> "正在订阅黑键通知…";
            case READY -> "控制通道已连接，请按黑键";
            case NO_CONTEXT -> "当前系统或授权工具未提供可用的蓝牙环境";
            case DENIED -> "系统未允许授权进程使用此蓝牙服务";
            case NO_ADDRESS -> "系统未提供可核实的遥控器蓝牙地址";
            case NOT_BONDED -> "未匹配到已配对的遥控器，请重新连接";
            case BLUETOOTH_OFF -> "请检查手机蓝牙是否已开启";
            case NO_SERVICE -> "没有发现 ATVV 语音控制服务";
            case NO_CONTROL -> "遥控器未提供可订阅的黑键通知";
            case LOST -> "蓝牙控制通道已断开，点此重连";
            case TIMEOUT -> "连接超时，请按方向键唤醒遥控器后重试";
            case REJECTED -> "未能订阅黑键通知，系统或设备可能限制访问";
            default -> "蓝牙连接失败，点此重试";
        };
    }
}

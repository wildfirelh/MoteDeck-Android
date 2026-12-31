package dev.motedeck.remote;

/** Coordinates are fractions of the default display, measured from its top left. */
public enum Action {
    PASS("系统默认"),
    NEXT("上滑 · 下一条",.48f,.72f,.48f,.28f),
    PREVIOUS("下滑 · 上一条",.48f,.28f,.48f,.72f),
    LEFT("向左滑动",.75f,.5f,.25f,.5f),
    RIGHT("向右滑动",.25f,.5f,.75f,.5f),
    TAP("轻点屏幕中央",.5f,.5f,.5f,.5f),
    DOUBLE_TAP("双击屏幕中央"), LONG_TAP("长按屏幕中央"), POINT("点击指定位置"),
    POINTER("鼠标模式"), BACK("返回"), HOME("回到桌面"), RECENTS("最近任务"),
    NOTIFICATIONS("展开通知"), QUICK_SETTINGS("快捷设置"), SCREENSHOT("系统截屏"),
    LOCK("锁定屏幕"), PLAY_PAUSE("播放 / 暂停"), PREV_TRACK("上一曲"), NEXT_TRACK("下一曲"),
    REWIND("快退"), FAST_FORWARD("快进"), VOLUME_UP("音量加"), VOLUME_DOWN("音量减"),
    MUTE("切换静音"), LAUNCH("打开应用"), WEB("打开网页"), VOICE("语音转文字"),
    ASSISTANT("系统助手"), SEARCH("系统搜索"), BLOCK("不执行动作");

    public final String title;
    public final float startX, startY, endX, endY;
    Action(String title) { this(title,0,0,0,0); }
    Action(String title,float x,float y,float tx,float ty) {
        this.title=title;
        startX=x;
        startY=y;
        endX=tx;
        endY=ty;
    }
    public boolean isGesture() { return this == TAP || isSwipe(); }
    public boolean isSwipe() { return startX != endX || startY != endY; }
}

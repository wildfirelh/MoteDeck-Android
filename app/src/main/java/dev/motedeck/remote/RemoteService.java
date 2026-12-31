package dev.motedeck.remote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.Path;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;
import java.util.*;
import static android.view.KeyEvent.*;

/** Callbacks, overlay control, and multi-press timeouts all run on the main looper. */
public final class RemoteService extends AccessibilityService {
    interface Monitor {
        void statusChanged();
        boolean testing();
        void detected(KeyEvent event,boolean fromService);
    }

    static Monitor monitor;
    static boolean connected;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final KeyRouter router = new KeyRouter(new KeyRouter.Clock() {
        public long now() { return SystemClock.uptimeMillis(); }
        public void post(Runnable task,long delay) { handler.postDelayed(task,delay); }
    });
    private final Map<Long,Integer> pointerPresses = new HashMap<>();
    private Profiles profiles;
    private Pointer pointer;
    private String foreground;
    private KeyguardManager keyguard;
    private PowerManager power;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p,k) -> cancel();
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent intent) {
            foreground=null;
            cancel();
        }
    };

    @Override protected void onServiceConnected() {
        if (profiles==null) {
            profiles = new Profiles(this);
            keyguard = getSystemService(KeyguardManager.class);
            power = getSystemService(PowerManager.class);
            pointer = new Pointer(this,(x,y) -> touch(x,y,70,false));
            profiles.prefs.registerOnSharedPreferenceChangeListener(changed);
            registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));
        }
        foreground=null;
        connected=true;
        if (monitor!=null) monitor.statusChanged();
    }

    private void cancel() {
        router.cancelPending();
        pointerPresses.clear();
        if (pointer!=null) pointer.hide();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        String name=event.getPackageName()==null ? null : event.getPackageName().toString();
        String window=String.valueOf(event.getClassName());
        if (isVolumePanel(name,window)) return;
        if (!Objects.equals(name,foreground)) cancel();
        foreground=name;
    }

    static boolean isVolumePanel(String name,String windowClass) {
        return ("com.android.systemui".equals(name) || "miui.systemui.plugin".equals(name)
                || "com.oplus.systemui".equals(name))
                && windowClass.toLowerCase(Locale.ROOT).contains("volume");
    }

    private boolean unlocked() {
        return connected && power.isInteractive() && !keyguard.isKeyguardLocked();
    }

    private boolean allowed(String pkg) {
        return unlocked() && pkg!=null && !pkg.equals(getPackageName()) && pkg.equals(foreground)
                && !profiles.paused() && profiles.scope(pkg)!=null;
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        int code=event.getKeyCode(), deviceId=event.getDeviceId(), scan=event.getScanCode();
        int raw=code==KEYCODE_UNKNOWN ? -scan : code;
        long owner=(((long)deviceId)<<32) | (raw & 0xffffffffL);
        if (event.getAction()==KeyEvent.ACTION_UP) {
            pointerPresses.remove(owner);
            return router.up(deviceId,raw,event.isCanceled());
        }
        if (event.getAction()!=KeyEvent.ACTION_DOWN || !connected) return false;
        int repeats=event.getRepeatCount();
        if (repeats>0) {
            Integer current=pointerPresses.get(owner);
            if (current!=null && allowed(foreground)) pointer.handle(deviceId,current,repeats);
            return router.down(deviceId,raw,repeats,Action.PASS,Action.PASS,Action.PASS,(a,i)->false);
        }
        pointerPresses.remove(owner);
        if (!unlocked() || !Keys.detectable(event)) return false;
        InputDevice device=event.getDevice();
        if (monitor!=null && monitor.testing()) {
            monitor.detected(event,true);
            return Keys.external(device) && consume(deviceId,raw);
        }
        String pkg=foreground;
        if (!event.hasNoModifiers() || !allowed(pkg) || !profiles.accepts(device)) return false;
        int key=profiles.logical(device,code,scan);
        if (!Keys.supported(key)) return false;
        if (pointer.handle(deviceId,key,0)) {
            pointerPresses.put(owner,key);
            return consume(deviceId,raw);
        }
        Binding[] actions=profiles.bindings(profiles.scope(pkg),key);
        return router.down(deviceId,raw,0,actions[0].action,actions[1].action,actions[2].action,
                (action,slot) -> allowed(pkg) && send(actions[slot],deviceId));
    }

    private boolean consume(int id,int raw) {
        return router.down(id,raw,0,Action.BLOCK,Action.PASS,Action.PASS,(a,i)->true);
    }

    @SuppressWarnings("deprecation")
    private Point size() {
        Display display=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Point size=new Point();
        if (display!=null && display.getState()==Display.STATE_ON) display.getRealSize(size);
        return size;
    }

    private boolean touch(float x,float y,int ms,boolean twice) {
        Path point=new Path();
        point.moveTo(x,y);
        GestureDescription.Builder builder=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(point,0,ms));
        if (twice) builder.addStroke(new GestureDescription.StrokeDescription(point,ms+85,ms));
        return dispatchGesture(builder.build(),null,null);
    }

    private boolean media(int code) {
        AudioManager audio=getSystemService(AudioManager.class);
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
        return true;
    }

    private boolean volume(int direction) {
        getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                direction,AudioManager.FLAG_SHOW_UI);
        return true;
    }

    private boolean open(Intent intent) {
        if (intent==null) throw new ActivityNotFoundException();
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }

    private boolean send(Binding binding,int deviceId) {
        Action action=binding.action;
        try {
            if (action.isSwipe()) {
                Point s=size();
                if (s.x<=0 || s.y<=0) return false;
                Path path=new Path();
                path.moveTo(s.x*action.startX,s.y*action.startY);
                path.lineTo(s.x*action.endX,s.y*action.endY);
                GestureDescription.StrokeDescription stroke=new GestureDescription.StrokeDescription(
                        path,0,profiles.duration());
                return dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(),null,null);
            }
            return switch (action) {
                case TAP,DOUBLE_TAP,LONG_TAP,POINT -> {
                    Point s=size();
                    if (s.x<=0 || s.y<=0) yield false;
                    float x=action==Action.POINT ? binding.percent(0)/100f : .5f;
                    float y=action==Action.POINT ? binding.percent(1)/100f : .5f;
                    yield touch(s.x*x,s.y*y,action==Action.LONG_TAP ? 720 : 65,action==Action.DOUBLE_TAP);
                }
                case BACK -> performGlobalAction(GLOBAL_ACTION_BACK);
                case HOME -> performGlobalAction(GLOBAL_ACTION_HOME);
                case RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS);
                case NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                case QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
                case SCREENSHOT -> Build.VERSION.SDK_INT>=28 && performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                case LOCK -> Build.VERSION.SDK_INT>=28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                case PLAY_PAUSE -> media(KEYCODE_MEDIA_PLAY_PAUSE);
                case NEXT_TRACK -> media(KEYCODE_MEDIA_NEXT);
                case PREV_TRACK -> media(KEYCODE_MEDIA_PREVIOUS);
                case REWIND -> media(KEYCODE_MEDIA_REWIND);
                case FAST_FORWARD -> media(KEYCODE_MEDIA_FAST_FORWARD);
                case VOLUME_UP -> volume(AudioManager.ADJUST_RAISE);
                case VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER);
                case MUTE -> volume(AudioManager.ADJUST_TOGGLE_MUTE);
                case LAUNCH -> open(getPackageManager().getLaunchIntentForPackage(binding.arg));
                case WEB -> open(new Intent(Intent.ACTION_VIEW,Uri.parse(binding.arg))
                        .addCategory(Intent.CATEGORY_BROWSABLE));
                case VOICE -> open(new Intent(this,VoiceActivity.class));
                case ASSISTANT -> open(new Intent(Intent.ACTION_ASSIST));
                case SEARCH -> open(new Intent(Intent.ACTION_WEB_SEARCH));
                case POINTER -> pointer.toggle(deviceId);
                case BLOCK -> true;
                default -> false;
            };
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException failed) {
            Toast.makeText(this,"手机无法执行「"+action.title+"」，请检查应用和系统设置",Toast.LENGTH_SHORT).show();
            return true;
        }
    }

    @Override public void onInterrupt() { cancel(); }

    @Override public void onDestroy() {
        connected=false;
        foreground=null;
        cancel();
        router.clear();
        handler.removeCallbacksAndMessages(null);
        if (profiles!=null) {
            profiles.prefs.unregisterOnSharedPreferenceChangeListener(changed);
            unregisterReceiver(screenOff);
        }
        if (monitor!=null) monitor.statusChanged();
        super.onDestroy();
    }
}

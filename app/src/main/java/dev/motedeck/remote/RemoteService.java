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
        void directDetected(InputDevice device,int code,boolean bluetooth);
    }

    static Monitor monitor;
    static RemoteLink link;
    // A system assistant can take focus before Shizuku delivers a voice event.
    // An explicit, time-limited test may retain just its result until the page resumes.
    static final class VoiceTest {
        private static int sequence;
        final int token=++sequence;
        final long until=SystemClock.uptimeMillis()+8000;
        InputDevice hit,device;
        boolean probing,bluetooth;
        int candidate;
        boolean active() { return SystemClock.uptimeMillis()<=until; }
    }
    static VoiceTest voiceTest;
    static boolean connected;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final KeyRouter.Clock clock = new KeyRouter.Clock() {
        public long now() { return SystemClock.uptimeMillis(); }
        public void post(Runnable task,long delay) { handler.postDelayed(task,delay); }
    };
    private final KeyRouter router=new KeyRouter(clock), directRouter=new KeyRouter(clock);
    private final Map<Long,Integer> pointerPresses = new HashMap<>();
    private Profiles profiles;
    private Pointer pointer;
    private String foreground;
    private KeyguardManager keyguard;
    private PowerManager power;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p,k) -> {
        cancel();
        if ("remoteReader".equals(k) || "device".equals(k) || "paused".equals(k))
            handler.post(()->{
                if (link!=null) link.refresh();
                StatusService.refresh(this);
            });
    };
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent intent) {
            if (Intent.ACTION_USER_PRESENT.equals(intent.getAction()) || Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                if (link!=null) link.refresh();
                return;
            }
            foreground=null;
            voiceTest=null;
            cancel();
            if (link!=null) link.suspend();
        }
    };

    @Override protected void onServiceConnected() {
        if (profiles==null) {
            profiles = new Profiles(this);
            keyguard = getSystemService(KeyguardManager.class);
            power = getSystemService(PowerManager.class);
            pointer = new Pointer(this,(x,y) -> touch(x,y,70,false));
            profiles.prefs.registerOnSharedPreferenceChangeListener(changed);
            IntentFilter state=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            state.addAction(Intent.ACTION_USER_PRESENT);
            state.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenOff,state);
            link=new RemoteLink(this,profiles);
        }
        foreground=null;
        connected=true;
        link.refresh();
        StatusService.refresh(this);
        if (monitor!=null) monitor.statusChanged();
    }

    private void cancel() {
        router.cancelPending();
        cancelDirect();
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

    boolean unlocked() {
        return connected && power.isInteractive() && !keyguard.isKeyguardLocked();
    }

    private boolean allowed(String pkg) {
        return unlocked() && pkg!=null && !pkg.equals(getPackageName()) && pkg.equals(foreground)
                && !profiles.paused() && profiles.scope(pkg)!=null;
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        int code=event.getKeyCode(), deviceId=event.getDeviceId(), scan=event.getScanCode();
        int raw=KeySignal.routingId(code,scan,event.getSource());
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
        if (!unlocked()) return false;
        InputDevice device=event.getDevice();
        if (!Keys.detectable(event)) return false;
        // The same physical button may also have an ordinary Android event. Only one
        // route may run mappings. The detector still shows an unmatched Android signal.
        boolean direct=link.directCandidate(device,event);
        if (monitor!=null && monitor.testing()) {
            monitor.detected(event,true);
            return Keys.external(device) && consume(deviceId,raw);
        }
        String pkg=foreground;
        if (!event.hasNoModifiers() || !allowed(pkg) || !profiles.accepts(device)) return false;
        if (direct) {
            // Android may also deliver an ordinary voice key. Only take ownership if
            // a voice action is configured. Scan 240 can include unrelated controls.
            return scan!=VoiceSignal.UNKNOWN && profiles.configured(profiles.scope(pkg),KEYCODE_VOICE_ASSIST)
                    && consume(deviceId,raw);
        }
        int key=profiles.logical(new KeySignal(device.getDescriptor(),code,scan,event.getSource()));
        if (!Keys.supported(key)) return false;
        if (pointer.handle(deviceId,key,0)) {
            pointerPresses.put(owner,key);
            return consume(deviceId,raw);
        }
        Binding[] actions=profiles.bindings(profiles.scope(pkg),key);
        return router.down(deviceId,raw,0,actions[0].action,actions[1].action,actions[2].action,
                (action,slot) -> allowed(pkg) && send(actions[slot],deviceId));
    }

    void cancelDirect() { directRouter.clear(); }

    void direct(InputDevice device,int code,boolean down,boolean bluetooth) {
        int id=device.getId();
        if (!down) { directRouter.up(id,code,false); return; }
        if (!unlocked() || profiles.paused()) return;
        if (code==KEYCODE_VOICE_ASSIST && voiceTest!=null && voiceTest.active()) {
            voiceTest.hit=device;
            voiceTest.bluetooth=bluetooth;
            voiceTest.candidate=0;
            if (monitor!=null) monitor.directDetected(device,code,bluetooth);
            return;
        }
        if (monitor!=null && monitor.testing()) {
            monitor.directDetected(device,code,bluetooth);
            return;
        }
        String pkg=foreground;
        if (!allowed(pkg)) return;
        Binding[] b=profiles.bindings(profiles.scope(pkg),code);
        directRouter.down(id,code,0,b[0].action,b[1].action,b[2].action,
                (action,slot)->allowed(pkg) && link!=null && link.handles(device) && send(b[slot],id));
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
        voiceTest=null;
        if (link!=null) link.close();
        link=null;
        StatusService.refresh(this);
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

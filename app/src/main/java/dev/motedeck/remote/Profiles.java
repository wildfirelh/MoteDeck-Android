package dev.motedeck.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;
import java.util.*;
import static android.view.KeyEvent.*;

final class Profiles {
    static final String DOUYIN = "com.ss.android.ugc.aweme", GLOBAL = "*";
    static final String[] PRESETS = {"短视频", "网页阅读", "音乐播放", "仅使用通用映射"};
    final SharedPreferences prefs;

    Profiles(Context context) {
        prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE);
        if (!prefs.contains("v2")) {
            Set<String> apps = apps();
            apps.add(DOUYIN);
            SharedPreferences.Editor e = prefs.edit();
            for (String app : apps) {
                // Materialize v1's implied arrow mappings, preserving explicit PASS and custom actions.
                for (int code : new int[]{KEYCODE_DPAD_UP,KEYCODE_DPAD_DOWN}) {
                    String k = key(app,code,0);
                    if (!prefs.contains(k)) e.putString(k,defaultAction(code).name());
                }
            }
            apps.add(GLOBAL);
            e.putBoolean("v2",true).putStringSet("apps",apps).putBoolean("off/"+GLOBAL,true)
                    .putString("name/"+GLOBAL,"通用映射").putString("name/"+DOUYIN,"抖音").apply();
        }
    }

    Set<String> apps() { return new HashSet<>(prefs.getStringSet("apps",Collections.emptySet())); }
    String selected() { return prefs.getString("selected",DOUYIN); }
    void select(String app) { prefs.edit().putString("selected",app).apply(); }
    String label(String app) { return GLOBAL.equals(app) ? "通用映射" : prefs.getString("name/"+app,app); }

    void add(String app,String name) {
        Set<String> apps = apps();
        boolean fresh = apps.add(app);
        SharedPreferences.Editor e = prefs.edit().putStringSet("apps",apps)
                .putString("name/"+app,name).putString("selected",app);
        if (fresh) arrows(e,app);
        e.apply();
    }

    void remove(String app) {
        if (DOUYIN.equals(app) || GLOBAL.equals(app)) return;
        Set<String> apps = apps();
        apps.remove(app);
        clearKeys(app).putStringSet("apps",apps).remove("name/"+app)
                .remove("off/"+app).putString("selected",DOUYIN).apply();
    }

    boolean enabled(String app) {
        return app != null && prefs.getStringSet("apps",Collections.emptySet()).contains(app)
                && !prefs.getBoolean("off/"+app,false);
    }
    String scope(String app) {
        if (app == null || app.isEmpty()) return null;
        if (prefs.getStringSet("apps",Collections.emptySet()).contains(app)) return enabled(app) ? app : null;
        return enabled(GLOBAL) ? GLOBAL : null;
    }
    void enable(String app,boolean on) { prefs.edit().putBoolean("off/"+app,!on).apply(); }
    boolean paused() { return prefs.getBoolean("paused",false); }
    void pause(boolean pause) { prefs.edit().putBoolean("paused",pause).apply(); }
    int duration() { return prefs.getInt("duration",220); }
    void duration(int ms) { prefs.edit().putInt("duration",ms).apply(); }

    String deviceName() { return prefs.getString("deviceName","所有外接设备"); }
    boolean pinned() { return prefs.contains("device"); }
    void pin(InputDevice device) {
        prefs.edit().putString("device",device == null ? null : device.getDescriptor())
                .putString("deviceName",device == null ? null : device.getName()).apply();
    }
    boolean accepts(InputDevice device) {
        if (device == null || device.isVirtual()) return false;
        return pinned() ? device.getDescriptor().equals(prefs.getString("device","")) : Keys.external(device);
    }

    String advanced() { return prefs.getString("remoteReader",null); }
    boolean voiceChannel(String descriptor) {
        return descriptor!=null && descriptor.equals(advanced()) &&
                descriptor.equals(prefs.getString("voiceChannel",null));
    }
    void voiceChannel(String descriptor,boolean enabled) {
        if (descriptor!=null && descriptor.equals(advanced()))
            prefs.edit().putString("voiceChannel",enabled?descriptor:null).apply();
    }
    int voiceSignal(String descriptor) {
        int signal=prefs.getInt("voiceSignal/"+descriptor,0);
        return VoiceSignal.valid(signal)?signal:0;
    }
    void voiceSignal(String descriptor,int signal) {
        if (descriptor==null || !descriptor.equals(advanced())) return;
        String key="voiceSignal/"+descriptor;
        if (signal==0) prefs.edit().remove(key).apply();
        else if (VoiceSignal.valid(signal)) prefs.edit().putInt(key,signal).apply();
    }
    void advanced(InputDevice device) {
        String selected=device==null?null:device.getDescriptor();
        SharedPreferences.Editor change=prefs.edit();
        if (selected==null || !selected.equals(advanced())) change.remove("voiceChannel");
        change.putString("remoteReader",selected)
                .putString("remoteLabel",device==null?null:device.getName()).apply();
    }
    int logical(KeySignal signal) {
        if (signal==null) return KEYCODE_UNKNOWN;
        return prefs.getInt(signal.alias(),Keys.canonical(signal.code));
    }
    void learn(KeySignal signal,int target) {
        if (signal.ambiguous() != (target==Keys.SHARED)) throw new IllegalArgumentException();
        prefs.edit().putInt(signal.alias(),target).apply();
    }
    void forget(int target) {
        SharedPreferences.Editor e = prefs.edit();
        for (var pair : prefs.getAll().entrySet()) {
            if (pair.getKey().startsWith("deviceKey/") && Integer.valueOf(target).equals(pair.getValue()))
                e.remove(pair.getKey());
        }
        e.apply();
    }
    boolean learned(int target) {
        String prefix = "deviceKey/"+(pinned() ? prefs.getString("device","")+"/" : "");
        for (var pair : prefs.getAll().entrySet())
            if (pair.getKey().startsWith(prefix) && !KeySignal.legacy(pair.getKey())
                    && Integer.valueOf(target).equals(pair.getValue())) return true;
        return false;
    }

    static Action defaultAction(int code) {
        return switch (Keys.canonical(code)) {
            case KEYCODE_DPAD_UP -> Action.PREVIOUS;
            case KEYCODE_DPAD_DOWN -> Action.NEXT;
            default -> Action.PASS;
        };
    }
    static String key(String app,int code,int slot) {
        return "key/"+app+"/"+Keys.canonical(code)+(slot==0 ? "" : "/"+slot);
    }
    boolean inherits(String app,int code,int slot) {
        return !GLOBAL.equals(app) && enabled(GLOBAL) && !prefs.contains(key(app,code,slot))
                && prefs.contains(key(GLOBAL,code,slot));
    }
    Binding get(String app,int code,int slot) {
        String from = inherits(app,code,slot) ? GLOBAL : app;
        String value = prefs.getString(key(from,code,slot),null);
        if (value == null) return Binding.PASS;
        try { return Binding.parse(value); }
        catch (IllegalArgumentException ignored) { return Binding.PASS; }
    }
    Binding[] bindings(String app,int code) {
        return new Binding[]{get(app,code,0), get(app,code,1), get(app,code,2)};
    }
    boolean configured(String app,int code) {
        for (int i=0;i<3;i++) if (get(app,code,i).action!=Action.PASS) return true;
        return false;
    }
    void assign(String app,int code,int slot,Binding value) {
        String k = key(app,code,slot);
        prefs.edit().putString(k,value==null ? null : value.encode()).apply();
    }
    private SharedPreferences.Editor clearKeys(String app) {
        SharedPreferences.Editor e = prefs.edit();
        for (String k : prefs.getAll().keySet()) if (k.startsWith("key/"+app+"/")) e.remove(k);
        return e;
    }
    private static void arrows(SharedPreferences.Editor e,String app) {
        e.putString(key(app,KEYCODE_DPAD_UP,0),"PREVIOUS").putString(key(app,KEYCODE_DPAD_DOWN,0),"NEXT");
    }
    void preset(String app,int template) {
        SharedPreferences.Editor e = clearKeys(app);
        if (template==0 || template==1) {
            arrows(e,app);
            e.putString(key(app,KEYCODE_DPAD_CENTER,0),template==0 ? "TAP" : "POINTER");
            if (template==0) e.putString(key(app,KEYCODE_DPAD_LEFT,0),"RIGHT")
                    .putString(key(app,KEYCODE_DPAD_RIGHT,0),"LEFT");
            else e.putString(key(app,KEYCODE_DPAD_LEFT,0),"BACK")
                    .putString(key(app,KEYCODE_DPAD_RIGHT,0),"TAP");
        } else if (template==2) {
            e.putString(key(app,KEYCODE_DPAD_UP,0),"VOLUME_UP")
                    .putString(key(app,KEYCODE_DPAD_DOWN,0),"VOLUME_DOWN")
                    .putString(key(app,KEYCODE_DPAD_CENTER,0),"PLAY_PAUSE")
                    .putString(key(app,KEYCODE_DPAD_LEFT,0),"PREV_TRACK")
                    .putString(key(app,KEYCODE_DPAD_RIGHT,0),"NEXT_TRACK");
        } else if (template<0 && !GLOBAL.equals(app)) arrows(e,app);
        e.apply();
    }

    // Named copies hold local overrides. Applying one keeps the destination's app and on/off switch.
    List<String> copies() {
        List<String> names = new ArrayList<>(prefs.getStringSet("copies",Collections.emptySet()));
        Collections.sort(names);
        return names;
    }
    void saveCopy(String app,String name) {
        Set<String> copies = new HashSet<>(copies());
        copies.add(name);
        copyKeys(app,"@"+name).putStringSet("copies",copies).apply();
    }
    void applyCopy(String name,String app) { copyKeys("@"+name,app).apply(); }
    void renameCopy(String oldName,String name) {
        Set<String> copies = new HashSet<>(copies());
        copies.remove(oldName);
        copies.add(name);
        SharedPreferences.Editor e = copyKeys("@"+oldName,"@"+name);
        for (String k : prefs.getAll().keySet()) if (k.startsWith("key/@"+oldName+"/")) e.remove(k);
        e.putStringSet("copies",copies).apply();
    }
    void deleteCopy(String name) {
        Set<String> copies = new HashSet<>(copies());
        copies.remove(name);
        clearKeys("@"+name).putStringSet("copies",copies).apply();
    }
    private SharedPreferences.Editor copyKeys(String from,String to) {
        String prefix="key/"+from+"/";
        SharedPreferences.Editor e=clearKeys(to);
        for (var pair : prefs.getAll().entrySet()) {
            String k=pair.getKey();
            if (k.startsWith(prefix)) e.putString("key/"+to+"/"+k.substring(prefix.length()),(String)pair.getValue());
        }
        return e;
    }
}

package dev.motedeck.remote;

import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.input.InputManager;
import android.os.*;
import android.view.InputDevice;
import android.view.KeyEvent;
import rikka.shizuku.Shizuku;

/** Main-thread lifetime of the opt-in reader. Never bind from the background without a saved opt-in. */
final class RemoteLink implements InputManager.InputDeviceListener {
    private final RemoteService owner;
    private final Profiles profiles;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final InputManager inputs;
    private final Shizuku.UserServiceArgs args;
    private final Shizuku.OnBinderReceivedListener received=this::retry;
    private final Shizuku.OnBinderDeadListener died=this::retry;
    private final Runnable reconnect=this::refresh;
    private Connection session;
    private boolean closed;
    private long bindAfter;
    private String status="未开启";

    RemoteLink(RemoteService owner,Profiles profiles) {
        this.owner=owner;
        this.profiles=profiles;
        inputs=owner.getSystemService(InputManager.class);
        args=new Shizuku.UserServiceArgs(new ComponentName(owner,RemoteReader.class))
                .processNameSuffix("remote_keys").daemon(false).version(BuildConfig.VERSION_CODE);
        inputs.registerInputDeviceListener(this,main);
        Shizuku.addBinderReceivedListener(received);
        Shizuku.addBinderDeadListener(died);
    }

    static boolean authorized() {
        try {
            return Shizuku.pingBinder() && Shizuku.getVersion()>=13 &&
                    Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED && Shizuku.getUid()==2000;
        } catch (RuntimeException unavailable) { return false; }
    }

    private void report(String text) {
        if (status.equals(text)) return;
        status=text;
        StatusService.refresh(owner);
        if (RemoteService.monitor!=null) RemoteService.monitor.statusChanged();
    }

    String status() { return status; }
    boolean ready() { return session!=null && session.ready; }

    int channelState() { return ready()?session.channelState:VoiceChannel.OFF; }

    void updateChannel() {
        if (!ready()) return;
        Connection c=session;
        boolean enabled=profiles.voiceChannel(c.descriptor) && owner.unlocked() && !profiles.paused();
        int token=++c.generation;
        c.channelState=enabled?VoiceChannel.CONNECTING:VoiceChannel.OFF;
        c.clearVoice();
        try {
            c.reader.voiceChannel(enabled?token:0);
        } catch (RemoteException | RuntimeException unavailable) {
            c.channelState=VoiceChannel.FAILED;
        }
        StatusService.refresh(owner);
        if (RemoteService.monitor!=null) RemoteService.monitor.statusChanged();
    }

    boolean handles(InputDevice device) {
        return session!=null && session.ready && device!=null && session.id==device.getId()
                && session.descriptor.equals(device.getDescriptor());
    }

    boolean directCandidate(InputDevice device,KeyEvent event) {
        return handles(device) && (Keys.directCandidate(event) ||
                event.getScanCode()==VoiceSignal.SEARCH && VoiceSignal.scan(session.learned)==VoiceSignal.SEARCH);
    }

    boolean probe(int token) {
        if (session==null || !session.ready || !owner.unlocked() || profiles.paused()) return false;
        try {
            session.reader.probe(token);
            return true;
        } catch (RemoteException | RuntimeException unavailable) {
            fail("检测连接已中断，请重新授权");
            return false;
        }
    }

    private void retry() {
        if (closed || profiles.advanced()==null) return;
        main.removeCallbacks(reconnect);
        main.postDelayed(reconnect,450);
    }
    public void onInputDeviceAdded(int id) {
        InputDevice added=inputs.getInputDevice(id);
        if (session!=null && added!=null && session.descriptor.equals(added.getDescriptor())) suspend();
        retry();
    }
    public void onInputDeviceChanged(int id) {
        if (session!=null && session.id==id) suspend();
        retry();
    }
    public void onInputDeviceRemoved(int id) {
        if (session!=null && id==session.id) suspend();
        retry();
    }

    void reconnect() {
        disconnect();
        refresh();
    }
    void refresh() {
        if (closed) return;
        String selected=profiles.advanced();
        if (selected==null) { disconnect(); report("未开启"); return; }
        if (!owner.unlocked() || profiles.paused()) { suspend(); return; }
        if (!authorized()) { disconnect(); report("请启动 MonetSU 或 Shizuku 并授权"); return; }
        InputDevice found=null;
        for (int id:inputs.getInputDeviceIds()) {
            InputDevice d=inputs.getInputDevice(id);
            if (Keys.external(d) && selected.equals(d.getDescriptor()) && profiles.accepts(d)) {
                if (found!=null) { disconnect(); report("发现同名设备，无法唯一识别"); return; }
                found=d;
            }
        }
        if (found==null) { disconnect(); report("等待指定的遥控器连接"); return; }
        if (session!=null && session.id==found.getId() && selected.equals(session.descriptor)) return;
        disconnect();
        report("正在连接遥控器…");
        // The previous UserService may still be delivering its binder death.
        // Don't let that callback tear down a new session for the same component.
        long remaining=bindAfter-SystemClock.uptimeMillis();
        if (remaining>0) {
            main.removeCallbacks(reconnect);
            main.postDelayed(reconnect,remaining);
            return;
        }
        Connection c=new Connection(found);
        session=c;
        try {
            Shizuku.bindUserService(args,c);
            main.postDelayed(()->{
                if (session==c && !c.ready) fail("连接超时，请重试");
            },9000);
        } catch (RuntimeException denied) { fail("连接失败，请检查增强授权"); }
    }
    private void fail(String message) { disconnect(); report(message); }
    private void disconnect() {
        Connection c=session;
        session=null;
        if (c==null) return;
        if (RemoteService.voiceTest!=null) {
            RemoteService.voiceTest.probing=false;
            RemoteService.voiceTest.candidate=0;
            RemoteService.voiceTest.device=null;
        }
        owner.cancelDirect();
        try {
            if (c.reader!=null) c.reader.stop();
        } catch (RemoteException | RuntimeException ignored) {}
        try { Shizuku.unbindUserService(args,c,true); }
        catch (RuntimeException ignored) {}
        bindAfter=SystemClock.uptimeMillis()+500;
    }
    void suspend() {
        main.removeCallbacks(reconnect);
        disconnect();
        if (profiles.advanced()!=null) report("已暂停");
    }

    void close() {
        closed=true;
        inputs.unregisterInputDeviceListener(this);
        Shizuku.removeBinderReceivedListener(received);
        Shizuku.removeBinderDeadListener(died);
        main.removeCallbacksAndMessages(null);
        disconnect();
    }

    private final class Connection implements ServiceConnection {
        final int id;
        final String descriptor;
        final int learned;
        boolean ready;
        int generation, channelState;
        private final VoiceEdges voiceEdges=new VoiceEdges();
        IRemoteReader reader;
        Connection(InputDevice device) {
            id=device.getId();
            descriptor=device.getDescriptor();
            learned=profiles.voiceSignal(descriptor);
        }

        private void clearVoice() {
            voiceEdges.reset();
            owner.cancelDirect();
        }

        private InputDevice selected() {
            if (session!=this || !ready || !owner.unlocked() || profiles.paused()) return null;
            InputDevice device=inputs.getInputDevice(id);
            return handles(device) && profiles.accepts(device) && descriptor.equals(profiles.advanced())?device:null;
        }

        private void voiceKey(InputDevice device,boolean down,boolean bluetooth) {
            if (voiceEdges.accept(bluetooth,down,SystemClock.uptimeMillis()))
                owner.direct(device,KeyEvent.KEYCODE_VOICE_ASSIST,down,bluetooth);
        }

        final IRemoteListener listener=new IRemoteListener.Stub() {
            public void state(int value) {
                main.post(()->{
                    if (session!=Connection.this) return;
                    if (value==RemoteReader.READY) {
                        ready=true;
                        report("已连接，请按专用键测试");
                        if (profiles.voiceChannel(descriptor)) updateChannel();
                    } else fail(value==RemoteReader.NOT_FOUND?"未找到唯一的蓝牙遥控器节点":"读取中断或被系统限制");
                });
            }
            public void cancel() { main.post(()->{ if (session==Connection.this) clearVoice(); }); }
            public void voice(int token,int event) {
                main.post(()->{
                    if (generation!=token || !profiles.voiceChannel(descriptor)) return;
                    InputDevice device=selected();
                    if (device==null) return;
                    if (event==VoiceChannel.DOWN || event==VoiceChannel.UP) {
                        if (channelState==VoiceChannel.READY)
                            voiceKey(device,event==VoiceChannel.DOWN,true);
                    } else if (event==VoiceChannel.CANCEL) {
                        if (voiceEdges.bluetoothHeld()) clearVoice();
                    } else {
                        if (channelState==VoiceChannel.READY && event!=VoiceChannel.READY) clearVoice();
                        channelState=event;
                        StatusService.refresh(owner);
                        if (RemoteService.monitor!=null) RemoteService.monitor.statusChanged();
                    }
                });
            }
            public void candidate(int token,int signal) {
                if (signal!=-1 && !VoiceSignal.valid(signal)) return;
                main.post(()->{
                    RemoteService.VoiceTest test=RemoteService.voiceTest;
                    if (session!=Connection.this || test==null || token!=test.token || !test.probing ||
                            !test.active() || test.hit!=null || test.candidate!=0 || !owner.unlocked() || profiles.paused()) return;
                    InputDevice device=inputs.getInputDevice(id);
                    if (!handles(device) || !profiles.accepts(device) || !descriptor.equals(profiles.advanced())) return;
                    test.device=device;
                    test.candidate=signal;
                    if (RemoteService.monitor!=null) RemoteService.monitor.statusChanged();
                });
            }
            public void key(int code,boolean down) {
                if (!Keys.dedicated(code)) return;
                main.post(()->{
                    InputDevice device=selected();
                    if (device==null) return;
                    if (code==KeyEvent.KEYCODE_VOICE_ASSIST) voiceKey(device,down,false);
                    else owner.direct(device,code,down,false);
                });
            }
        };

        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            if (session!=this) return;
            try {
                reader=IRemoteReader.Stub.asInterface(binder);
                reader.monitor(descriptor,listener,learned);
            } catch (RemoteException | RuntimeException unavailable) { fail("无法读取专用键，请重试"); }
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            if (session==this) fail("授权服务已断开");
        }
    }
}

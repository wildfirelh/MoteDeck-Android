package dev.motedeck.remote;

import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.input.InputManager;
import android.os.*;
import android.view.InputDevice;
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
        status=text;
        if (RemoteService.monitor!=null) RemoteService.monitor.statusChanged();
    }

    String status() { return status; }

    boolean handles(InputDevice device) {
        return session!=null && session.ready && device!=null && session.id==device.getId()
                && session.descriptor.equals(device.getDescriptor());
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
        if (!authorized()) { disconnect(); report("请启动 Shizuku 并授权"); return; }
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
        Connection c=new Connection(found);
        session=c;
        try {
            Shizuku.bindUserService(args,c);
            main.postDelayed(()->{
                if (session==c && !c.ready) fail("连接超时，请重试");
            },9000);
        } catch (RuntimeException denied) { fail("连接失败，请检查 Shizuku 授权"); }
    }
    private void fail(String message) { disconnect(); report(message); }
    private void disconnect() {
        Connection c=session;
        session=null;
        if (c==null) return;
        owner.cancelDirect();
        try {
            if (c.reader!=null) c.reader.stop();
        } catch (RemoteException | RuntimeException ignored) {}
        try { Shizuku.unbindUserService(args,c,true); }
        catch (RuntimeException ignored) {}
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
        boolean ready;
        IRemoteReader reader;
        Connection(InputDevice device) { id=device.getId(); descriptor=device.getDescriptor(); }

        final IRemoteListener listener=new IRemoteListener.Stub() {
            public void state(int value) {
                main.post(()->{
                    if (session!=Connection.this) return;
                    if (value==RemoteReader.READY) {
                        ready=true;
                        report("已连接，请按专用键测试");
                    } else fail(value==RemoteReader.NOT_FOUND?"未找到唯一的蓝牙遥控器节点":"读取中断或被系统限制");
                });
            }
            public void cancel() { main.post(()->{ if (session==Connection.this) owner.cancelDirect(); }); }
            public void key(int code,boolean down) {
                if (!Keys.dedicated(code)) return;
                main.post(()->{
                    if (session!=Connection.this || !ready) return;
                    InputDevice device=inputs.getInputDevice(id);
                    if (handles(device) && profiles.accepts(device) && descriptor.equals(profiles.advanced()))
                        owner.direct(device,code,down);
                });
            }
        };

        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            if (session!=this) return;
            try {
                reader=IRemoteReader.Stub.asInterface(binder);
                reader.monitor(descriptor,listener);
            } catch (RemoteException | RuntimeException unavailable) { fail("无法读取专用键，请重试"); }
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            if (session==this) fail("Shizuku 已断开");
        }
    }
}

package dev.motedeck.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import java.util.UUID;
import java.util.function.IntConsumer;

import static dev.motedeck.remote.VoiceChannel.*;

/**
 * Runs in the user's ADB-mode UserService. Accepts only the previously verified EventHub
 * address. Registers for ATVV control, never for audio. No scan, pairing or mic commands.
 */
@SuppressLint("MissingPermission") // The UserService checks its own grants before opening.
final class BluetoothVoice extends BluetoothGattCallback implements AutoCloseable {
    private static final UUID SERVICE=UUID.fromString("ab5e0001-5a21-4f05-bc7d-af01f617b664");
    private static final UUID CONTROL=UUID.fromString("ab5e0004-5a21-4f05-bc7d-af01f617b664");
    private static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private final HandlerThread worker=new HandlerThread("RemoteVoiceControl");
    private final Handler handler;
    private final IntConsumer event;
    private final AtvvControl decoder;
    private volatile boolean closed;
    private BluetoothGatt client;
    private BluetoothGattCharacteristic control;
    private BluetoothGattDescriptor subscription;
    private int stage=OFF;
    private final Runnable timeout=()->finish(TIMEOUT);

    BluetoothVoice(IntConsumer event) {
        this.event=event;
        worker.start();
        handler=new Handler(worker.getLooper());
        decoder=new AtvvControl(new KeyRouter.Clock() {
            public long now() { return SystemClock.uptimeMillis(); }
            public void post(Runnable task,long delay) { handler.postDelayed(task,delay); }
        },down->emit(down?DOWN:UP),()->emit(CANCEL));
    }

    void start(Context context,String address) {
        handler.post(()->guard(()->open(context,address)));
    }

    private void emit(int value) {
        if (!closed) event.accept(value);
    }

    private void stage(int value) {
        stage=value;
        emit(value);
    }

    private void guard(Runnable task) {
        if (closed) return;
        try { task.run(); }
        catch (SecurityException denied) { finish(DENIED); }
        catch (RuntimeException unavailable) { finish(stage==SUBSCRIBING?REJECTED:FAILED); }
    }

    @SuppressWarnings("deprecation")
    private void open(Context context,String address) {
        if (context==null) { finish(NO_CONTEXT); return; }
        if (Process.myUid()!=2000 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_PRIVILEGED)
                !=PackageManager.PERMISSION_GRANTED || context.checkSelfPermission(Build.VERSION.SDK_INT>=31
                ?Manifest.permission.BLUETOOTH_CONNECT:Manifest.permission.BLUETOOTH)!=PackageManager.PERMISSION_GRANTED) {
            finish(DENIED);
            return;
        }
        // The app's package context is only a class-loading context in a UserService.
        // Use the adapter of the calling process with its own system attribution.
        BluetoothAdapter adapter=adapter();
        if (adapter==null) { finish(NO_CONTEXT); return; }
        if (!adapter.isEnabled()) { finish(BLUETOOTH_OFF); return; }
        if (address==null || !BluetoothAdapter.checkBluetoothAddress(address)) { finish(NO_ADDRESS); return; }
        BluetoothDevice remote=adapter.getRemoteDevice(address);
        if (remote.getBondState()!=BluetoothDevice.BOND_BONDED) { finish(NOT_BONDED); return; }
        stage(CONNECTING);
        handler.postDelayed(timeout,15000);
        client=remote.connectGatt(context,false,this,BluetoothDevice.TRANSPORT_LE,
                BluetoothDevice.PHY_LE_1M_MASK,handler);
        if (client==null) finish(FAILED);
    }

    @SuppressWarnings("deprecation")
    private static BluetoothAdapter adapter() {
        BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
        if (adapter!=null || Build.VERSION.SDK_INT<33) return adapter;
        // app_process may lack the per-process Bluetooth module initialization
        // normally done in ActivityThread.initializeMainlineModules(). Only use
        // the framework's initializer when available, never change API policy.
        try {
            Class<?> manager=Class.forName("android.os.BluetoothServiceManager");
            Class.forName("android.bluetooth.BluetoothFrameworkInitializer")
                    .getMethod("setBluetoothServiceManager",manager).invoke(null,manager.getConstructor().newInstance());
            return BluetoothAdapter.getDefaultAdapter();
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    @Override public void onConnectionStateChange(BluetoothGatt gatt,int status,int state) {
        guard(()->{
            if (gatt!=client) return;
            if (status!=BluetoothGatt.GATT_SUCCESS || state==BluetoothProfile.STATE_DISCONNECTED) {
                finish(stage==READY?LOST:FAILED);
            } else if (stage==CONNECTING && state==BluetoothProfile.STATE_CONNECTED) {
                stage(DISCOVERING);
                if (!gatt.discoverServices()) finish(FAILED);
            }
        });
    }

    @Override public void onServicesDiscovered(BluetoothGatt gatt,int status) {
        guard(()->{
            if (gatt!=client || stage!=DISCOVERING) return;
            if (status!=BluetoothGatt.GATT_SUCCESS) { finish(FAILED); return; }
            BluetoothGattService service=null;
            for (BluetoothGattService s:gatt.getServices()) {
                if (!SERVICE.equals(s.getUuid())) continue;
                if (service!=null) { finish(NO_CONTROL); return; }
                service=s;
            }
            if (service==null) { finish(NO_SERVICE); return; }
            for (BluetoothGattCharacteristic c:service.getCharacteristics()) {
                if (!CONTROL.equals(c.getUuid())) continue;
                if (control!=null) { finish(NO_CONTROL); return; }
                control=c;
            }
            if (control==null) { finish(NO_CONTROL); return; }
            int properties=control.getProperties();
            boolean notify=(properties & BluetoothGattCharacteristic.PROPERTY_NOTIFY)!=0;
            boolean indicate=(properties & BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0;
            subscription=control.getDescriptor(CCCD);
            if ((!notify && !indicate) || subscription==null) { finish(NO_CONTROL); return; }
            stage(SUBSCRIBING);
            if (!gatt.setCharacteristicNotification(control,true) || !subscribe(gatt,notify)) finish(REJECTED);
        });
    }

    @SuppressWarnings("deprecation")
    private boolean subscribe(BluetoothGatt gatt,boolean notify) {
        byte[] mode=notify?BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE:
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        if (Build.VERSION.SDK_INT>=33) return gatt.writeDescriptor(subscription,mode)==BluetoothStatusCodes.SUCCESS;
        return subscription.setValue(mode) && gatt.writeDescriptor(subscription);
    }

    @Override public void onDescriptorWrite(BluetoothGatt gatt,BluetoothGattDescriptor descriptor,int status) {
        guard(()->{
            if (gatt!=client || stage!=SUBSCRIBING || descriptor!=subscription) return;
            if (status!=BluetoothGatt.GATT_SUCCESS) { finish(REJECTED); return; }
            handler.removeCallbacks(timeout);
            stage(READY);
        });
    }

    @Override public void onCharacteristicChanged(BluetoothGatt gatt,BluetoothGattCharacteristic c,byte[] value) {
        if (closed || gatt!=client || stage!=READY || c!=control || value==null || value.length>4) return;
        decoder.accept(value);
    }

    @SuppressWarnings("deprecation")
    @Override public void onCharacteristicChanged(BluetoothGatt gatt,BluetoothGattCharacteristic c) {
        if (c==control) onCharacteristicChanged(gatt,c,c.getValue());
    }

    private void finish(int reason) {
        if (reason!=OFF) emit(reason);
        closed=true;
        decoder.reset();
        handler.removeCallbacksAndMessages(null);
        if (client!=null) {
            // Release our own registration. Do not disconnect the phone's HID connection.
            try { if (control!=null) client.setCharacteristicNotification(control,false); }
            catch (RuntimeException ignored) {}
            try { client.close(); } catch (RuntimeException ignored) {}
            client=null;
        }
        worker.quitSafely();
    }

    @Override public void close() {
        closed=true;
        handler.post(()->finish(OFF));
    }
}

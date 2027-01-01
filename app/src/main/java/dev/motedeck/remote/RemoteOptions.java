package dev.motedeck.remote;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import rikka.shizuku.Shizuku;
import static dev.motedeck.remote.Icons.Shape.*;

/** Permission requests only run after a local confirmation naming the selected remote. */
final class RemoteOptions {
    private static final int REQUEST=3157;
    private final Ui ui;
    private final Profiles profiles;
    private final Runnable refresh;
    private InputDevice pending;
    private final Shizuku.OnRequestPermissionResultListener permissions=this::permission;

    RemoteOptions(Ui ui,Profiles profiles,Runnable refresh) {
        this.ui=ui;
        this.profiles=profiles;
        this.refresh=refresh;
        Shizuku.addRequestPermissionResultListener(permissions);
    }
    void close() { Shizuku.removeRequestPermissionResultListener(permissions); }

    void panel(LinearLayout body, InputDevice device,Runnable resetTest) {
        String selected=profiles.advanced();
        RemoteLink link=RemoteService.link;
        boolean active=selected!=null;
        String status=active?profiles.prefs.getString("remoteLabel","遥控器")+" · "+
                (link==null?"请开启无障碍服务":link.status()):"尝试分开 YouTube 和 Netflix，检测黑色语音键";
        LinearLayout card=ui.card();
        ui.full(card,ui.item(REMOTE,"专用键增强", "MonetSU / Shizuku · "+status,()->menu(device)));
        if (active) {
            ui.divider(card,61);
            boolean enabled=profiles.voiceChannel(selected);
            int state=link==null?VoiceChannel.OFF:link.channelState();
            String subtitle=enabled && state==VoiceChannel.OFF?"等待专用键增强连接":VoiceChannel.label(state);
            ui.full(card,ui.item(BLUETOOTH,"黑键蓝牙通道"+(enabled?"":" · 试用"),subtitle,
                    ()->channel(selected,resetTest)));
        }
        ui.full(body,card);
    }

    private void channel(String descriptor,Runnable resetTest) {
        if (!descriptor.equals(profiles.advanced())) return;
        if (profiles.voiceChannel(descriptor)) {
            ui.dialog("黑键蓝牙通道").setMessage("控制通道连接后，直接按黑色语音键即可检测。部分固件只发送单击，无法判断长按。关闭后仍保留普通按键和视频键增强。")
                    .setNegativeButton("取消",null)
                    .setNeutralButton("关闭通道",(d,i)->setChannel(descriptor,false,resetTest))
                    .setPositiveButton("重新连接",(d,i)->setChannel(descriptor,true,resetTest)).show();
            return;
        }
        if (RemoteService.link==null || !RemoteService.link.ready()) {
            ui.toast("请先连接专用键增强，按一下方向键唤醒遥控器");
            return;
        }
        String name=profiles.prefs.getString("remoteLabel","遥控器");
        ui.dialog("连接「"+name+"」的黑键？")
                .setMessage("使用已授权的 MonetSU 或 Shizuku，通过蓝牙接收这台遥控器的 ATVV 控制通知。只识别按键，不订阅音频，也不发送开麦指令。\n\n启用后，增强连接时会自动重连，可能增加耗电。锁屏或暂停映射时断开。系统或遥控器可能不支持。\n\n等显示「控制通道已连接」，再按黑色语音键。")
                .setNegativeButton("取消",null)
                .setPositiveButton("开启并连接",(d,i)->setChannel(descriptor,true,resetTest)).show();
    }

    private void setChannel(String descriptor,boolean enabled,Runnable resetTest) {
        if (!descriptor.equals(profiles.advanced())) return;
        resetTest.run();
        profiles.voiceChannel(descriptor,enabled);
        if (RemoteService.link!=null) RemoteService.link.updateChannel();
        refresh.run();
    }

    private void menu(InputDevice device) {
        if (profiles.advanced()==null) { enable(device); return; }
        String descriptor=profiles.advanced();
        String[] actions=profiles.voiceSignal(descriptor)!=0
                ? new String[]{"重新连接或授权","改用刚检测到的遥控器","关闭专用键增强","打开 MonetSU / Shizuku","清除增强识别的语音键"}
                : new String[]{"重新连接或授权","改用刚检测到的遥控器","关闭专用键增强","打开 MonetSU / Shizuku"};
        ui.dialog("专用键增强").setItems(actions,(d,i)->{
            if (i==0) {
                for (int id:InputDevice.getDeviceIds()) {
                    InputDevice target=InputDevice.getDevice(id);
                    if (target!=null && target.getDescriptor().equals(profiles.advanced())) {
                        enable(target);
                        return;
                    }
                }
                ui.toast("请先重新连接指定的蓝牙遥控器");
            } else if (i==1) enable(device);
            else if (i==2) {
                profiles.advanced(null);
                refresh.run();
                ui.toast("已停用，可在授权工具中撤销权限");
            } else if (i==3) guide();
            else ui.dialog("清除这台遥控器的增强语音键？").setMessage("保留按键动作和标准语音键识别。")
                    .setNegativeButton("取消",null).setPositiveButton("清除",(dialog,which)->{
                        profiles.voiceSignal(descriptor,0);
                        if (RemoteService.link!=null) RemoteService.link.reconnect();
                        refresh.run();
                    }).show();
        }).setNegativeButton("取消",null).show();
    }

    private void guide() {
        ui.dialog("MonetSU / Shizuku").setMessage("1. 任选一个工具，用无线调试启动 ADB 模式。MonetSU 使用兼容 Shizuku 的授权接口，手机重启后请检查服务是否运行。\n\n2. 在「按键检测」按一下遥控器方向键，再点「专用键增强」授权。\n\n3. 显示已连接后，分别按两颗视频键，再点「测试黑色语音键」。")
                .setNegativeButton("关闭",null)
                .setNeutralButton("打开 Shizuku",(d,i)->openManager("moe.shizuku.privileged.api","Shizuku"))
                .setPositiveButton("打开 MonetSU",(d,i)->openManager("com.monetcarlos.monetsu","MonetSU")).show();
    }

    private void openManager(String pkg,String name) {
        try {
            Intent start=ui.getPackageManager().getLaunchIntentForPackage(pkg);
            if (start!=null) { ui.startActivity(start); return; }
            if (name.equals("Shizuku")) {
                ui.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://shizuku.rikka.app/zh-hans/guide/setup/")));
                return;
            }
        } catch (ActivityNotFoundException | SecurityException ignored) {}
        ui.toast("未找到 "+name+"，请检查安装或从桌面打开");
    }

    private void enable(InputDevice device) {
        if (!RemoteService.connected) { ui.toast("请先在设置中开启 MoteDeck 无障碍服务"); return; }
        if (profiles.paused()) { ui.toast("请先在按键映射页恢复映射"); return; }
        if (!Shizuku.pingBinder()) { guide(); return; }
        if (!Keys.external(device) || !profiles.accepts(device)) {
            ui.toast("请先按一下设备范围内的遥控器方向键");
            return;
        }
        String name=device.getName();
        ui.dialog("为「"+name+"」开启增强？").setMessage("请确认这是你的 Chromecast 蓝牙遥控器。MonetSU 或 Shizuku 会授予此应用 ADB 级权限，权限范围较大。\n\n此功能在本机读取输入设备信息和这台遥控器的按键流，仅转发两颗视频键和语音键的匹配信号。主动测试语音键时，8 秒内还可传回一个候选编号，手动确认后只在本机保存。暂停映射、锁屏或关闭增强会停止读取。系统仍可能接管语音键。")
                .setNegativeButton("取消",null).setNeutralButton("设置说明",(d,i)->guide())
                .setPositiveButton("继续",(d,i)->authorize(device)).show();
    }

    private void authorize(InputDevice device) {
        try {
            if (!Shizuku.pingBinder() || Shizuku.getVersion()<13) { guide(); return; }
            if (RemoteLink.authorized()) { activate(device); return; }
            if (Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED) {
                ui.toast("请用无线调试启动 MonetSU 或 Shizuku 的 ADB 模式");
                return;
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                ui.toast("请到 MonetSU 或 Shizuku 中允许 MoteDeck");
                return;
            }
            pending=device;
            Shizuku.requestPermission(REQUEST);
        } catch (RuntimeException unavailable) { pending=null; guide(); }
    }
    private void permission(int request,int result) {
        if (request!=REQUEST || pending==null) return;
        InputDevice device=pending;
        pending=null;
        if (result==PackageManager.PERMISSION_GRANTED && RemoteLink.authorized()) activate(device);
        else ui.toast("未获得无线调试授权，普通按键仍可用");
    }
    private void activate(InputDevice device) {
        profiles.advanced(device);
        if (RemoteService.link!=null) RemoteService.link.reconnect();
        refresh.run();
    }

    void alternative(Runnable done) {
        String app=profiles.selected();
        int center=KeyEvent.KEYCODE_DPAD_CENTER;
        ui.dialog("改用长按确认键").setItems(new String[]{"语音转文字（手机麦克风）","系统助手","试用手机语音转文字"},(d,i)-> {
            if (i==2) { ui.startActivity(new Intent(ui,VoiceActivity.class)); return; }
            Action next=i==0?Action.VOICE:Action.ASSISTANT;
            Action old=profiles.get(app,center,2).action;
            String msg="「"+profiles.label(app)+"」中长按确认键将执行「"+next.title+"」。";
            if (old!=Action.PASS) msg+="原长按动作「"+old.title+"」将被替换。";
            if (profiles.get(app,center,0).action==Action.PASS)
                msg+="当前单击未设置，开启长按后单击会被接管。";
            if (next==Action.VOICE) msg+="语音使用手机麦克风和系统服务，可能联网。";
            else msg+="需要手机已配置可调用的助手。";
            ui.dialog("保存到当前应用？").setMessage(msg).setNegativeButton("取消",null)
                .setPositiveButton("保存",(dlg,w)->{
                    profiles.assign(app,center,2,new Binding(next));
                    done.run();
                }).show();
        }).setNegativeButton("取消",null).show();
    }
}

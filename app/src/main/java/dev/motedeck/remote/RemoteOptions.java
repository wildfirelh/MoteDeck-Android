package dev.motedeck.remote;

import android.content.Intent;
import android.content.pm.PackageManager;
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

    void panel(LinearLayout body, InputDevice device) {
        String selected=profiles.advanced();
        RemoteLink link=RemoteService.link;
        boolean active=selected!=null;
        String status=active?profiles.prefs.getString("remoteLabel","遥控器")+" · "+
                (link==null?"请开启无障碍服务":link.status()):"尝试分开 YouTube 和 Netflix，检测黑色语音键";
        LinearLayout card=ui.card();
        ui.full(card,ui.item(REMOTE,active?"专用键增强已开启":"专用键增强 · Shizuku",status,()->menu(device)));
        ui.full(body,card);
    }

    private void menu(InputDevice device) {
        if (profiles.advanced()==null) { enable(device); return; }
        String[] actions={"重新连接或授权","改用刚检测到的遥控器","关闭专用键增强","查看设置说明"};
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
                ui.toast("已停用，系统授权可在 Shizuku 中撤销");
            } else guide();
        }).setNegativeButton("取消",null).show();
    }

    private void guide() {
        ui.dialog("设置 Shizuku").setMessage("1. 安装 Shizuku 13 或更高版本，按官方指南用无线调试配对并启动。手机重启后需重新启动 Shizuku。\n\n2. 回到按键检测，按一下遥控器方向键，再点「专用键增强」并授权。\n\n3. 等待连接后逐个按 YouTube、Netflix 和黑色语音键。只有显示「Shizuku 已识别」才表示收到了对应信号。")
                .setNegativeButton("关闭",null).setNeutralButton("官方指南",(d,i)->{
                    try {
                        ui.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://shizuku.rikka.app/zh-hans/guide/setup/")));
                    } catch (android.content.ActivityNotFoundException e) { ui.toast("请访问 shizuku.rikka.app"); }
                }).setPositiveButton("打开 Shizuku",(d,i)->{
                    Intent start=ui.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                    if (start!=null) ui.startActivity(start);
                    else ui.toast("未找到 Shizuku，请先从官网安装");
                }).show();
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
        ui.dialog("为「"+name+"」开启增强？").setMessage("请确认这是你的 Chromecast 蓝牙遥控器。Shizuku 会授予此应用 ADB 级权限，权限范围较大。\n\n此功能在本机读取输入设备信息和这台遥控器的按键流，仅转发两颗视频键和语音键的匹配信号，不记录或上传。暂停映射、锁屏或关闭增强会停止读取。系统仍可能接管语音键。")
                .setNegativeButton("取消",null).setNeutralButton("设置说明",(d,i)->guide())
                .setPositiveButton("继续",(d,i)->authorize(device)).show();
    }

    private void authorize(InputDevice device) {
        try {
            if (!Shizuku.pingBinder() || Shizuku.getVersion()<13) { guide(); return; }
            if (RemoteLink.authorized()) { activate(device); return; }
            if (Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED) {
                ui.toast("请用无线调试或 ADB 启动 Shizuku");
                return;
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                ui.toast("请到 Shizuku 的应用管理中允许 MoteDeck");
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

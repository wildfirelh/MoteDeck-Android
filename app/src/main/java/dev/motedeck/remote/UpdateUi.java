package dev.motedeck.remote;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.*;
import java.text.DateFormat;
import java.util.Date;
import static dev.motedeck.remote.Ui.*;
import static dev.motedeck.remote.Icons.Shape.*;

final class UpdateUi {
    private static final int INSTALL_PERMISSION=830;
    private final Ui ui;
    private final UpdateClient client;
    private final Runnable refresh;
    private UpdateManifest installing;
    private boolean busy;

    UpdateUi(Ui ui,Runnable refresh) {
        this.ui=ui;
        this.refresh=refresh;
        client=new UpdateClient(ui);
    }
    private boolean visible() {
        return !ui.isDestroyed() && !ui.isFinishing() && RemoteService.monitor==ui;
    }
    void start() {
        UpdateJob.schedule(ui,client.auto());
        if (client.auto()) check(false);
    }

    private void toggle(LinearLayout panel,String title,String subtitle,String key,boolean enabled) {
        LinearLayout row=ui.item(CHECK,title,subtitle,null);
        Switch control=new Switch(ui);
        control.setContentDescription(title);
        control.setChecked(enabled);
        control.setOnCheckedChangeListener((button,on)->{
            client.settings.edit().putBoolean(key,on).apply();
            if (key.equals("auto")) UpdateJob.schedule(ui,on);
            refresh.run();
        });
        row.addView(control);
        ui.click(row,control::toggle);
        ui.full(panel,row);
    }

    void settings(LinearLayout body) {
        ui.heading(body,"版本更新");
        LinearLayout card=ui.card();
        long checked=client.settings.getLong("checked",0);
        String status=checked==0 ? "本机 "+BuildConfig.VERSION_NAME : BuildConfig.VERSION_NAME+"  ·  上次检查 "+DateFormat.getDateTimeInstance(
                DateFormat.SHORT,DateFormat.SHORT).format(new Date(checked));
        ui.full(card,ui.item(RESET,"检查更新",status,()->check(true)));
        ui.divider(card,60);
        ui.full(card,ui.item(LINK,"更新来源",ReleaseSources.LABELS[client.source()],this::choose));
        ui.divider(card,60);
        toggle(card,"自动检查","每天检查一次，打开应用时提示","auto",client.auto());
        ui.divider(card,60);
        toggle(card,"自动下载安装包","仅在非计费 Wi-Fi 下下载，安装前确认","preload",client.preload());
        ui.full(body,card);
        ui.description(body,"自动模式只访问第三方镜像，失败时换源。手机会验证清单签名、文件摘要、包名、版本和安装签名。");
    }

    private void choose() {
        ui.dialog("更新来源").setSingleChoiceItems(ReleaseSources.LABELS,client.source(),(d,index)->{
            client.settings.edit().putInt("mode",index).remove("checked").apply();
            d.dismiss();
            refresh.run();
        }).setNegativeButton("取消",null).show();
    }

    private AlertDialog progress(String text) {
        LinearLayout panel=ui.row();
        ui.pad(panel,22,22);
        ui.add(panel,new ProgressBar(ui),28,28);
        ui.gap(panel,13);
        ui.flex(panel,ui.text(text,15,INK,false));
        return new AlertDialog.Builder(ui).setView(panel).setNegativeButton("转到后台",null).show();
    }
    private boolean finish(AlertDialog progress) {
        busy=false;
        if (progress!=null && !progress.isShowing()) return false;
        if (progress!=null && !ui.isDestroyed()) progress.dismiss();
        if (!visible()) return false;
        if (progress!=null) refresh.run();
        return true;
    }

    private void check(boolean manual) {
        if (busy) { if (manual) ui.toast("正在检查更新，请稍候"); return; }
        busy=true;
        AlertDialog progress=manual ? progress("正在检查签名更新清单…") : null;
        UpdateClient.WORK.execute(()->{
            try {
                UpdateManifest manifest=client.check(manual);
                ui.runOnUiThread(()->{
                    if (!finish(progress)) return;
                    if (manifest.newer || manual) details(manifest);
                });
            } catch (Exception failed) {
                UpdateManifest cached=client.cached();
                ui.runOnUiThread(()->{
                    if (!finish(progress)) return;
                    if (cached!=null && cached.newer && client.ready(cached)) details(cached);
                    else if (manual) fail("未获得有效的签名清单，请检查网络或更换更新来源。");
                });
            }
        });
    }

    private void details(UpdateManifest manifest) {
        String title=(manifest.newer?"发现新版本 ":"已是最新版本 ")+manifest.version;
        String status=client.ready(manifest)?"已下载并校验  ·  "+client.settings.getString("apkSource",""):"大小 "+(manifest.size+1023)/1024+" KB";
        AlertDialog.Builder dialog=ui.dialog(title).setMessage(manifest.notes+"\n\n清单来自 "+manifest.via+"\n"+status)
                .setNegativeButton(manifest.newer?"稍后":"关闭",null);
        if (manifest.newer) dialog.setPositiveButton(client.ready(manifest)?"安装更新":"下载并安装",
                (d,i)->download(manifest));
        else dialog.setPositiveButton("校验本版安装包",(d,i)->download(manifest));
        dialog.show();
    }
    private void fail(String message) {
        ui.dialog("更新未完成").setMessage(message).setNegativeButton("关闭",null)
                .setPositiveButton("选择来源",(d,i)->choose()).show();
    }
    private void download(UpdateManifest manifest) {
        if (busy) return;
        busy=true;
        AlertDialog progress=progress("正在下载并校验安装包…");
        UpdateClient.WORK.execute(()->{
            try {
                String via=client.download(manifest,true);
                ui.runOnUiThread(()->{
                    if (!finish(progress)) return;
                    if (manifest.newer) install(manifest);
                    else ui.dialog("安装包校验通过").setMessage("版本 "+manifest.version+"  ·  "+via+
                            "\nSHA-256\n"+manifest.sha256).setPositiveButton("完成",null).show();
                });
            } catch (Exception failed) {
                ui.runOnUiThread(()->{
                    if (finish(progress)) fail("安装包无法下载或未通过验证。未执行安装。");
                });
            }
        });
    }

    private void install(UpdateManifest manifest) {
        if (!ui.getPackageManager().canRequestPackageInstalls()) {
            ui.dialog("允许安装更新").setMessage("更新已校验。如需安装，请在系统设置中允许 MoteDeck 安装应用。返回后仍需在系统安装器中确认。")
                    .setPositiveButton("系统设置",(d,i)->{
                        installing=manifest;
                        try {
                            ui.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:"+ui.getPackageName())),INSTALL_PERMISSION);
                        } catch (ActivityNotFoundException | SecurityException failed) {
                            ui.toast("请在系统设置中检查安装应用权限");
                        }
                    }).setNegativeButton("取消",null).show();
            return;
        }
        try {
            Uri uri=UpdateProvider.uri(ui);
            Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,UpdateProvider.MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("MoteDeck",uri));
            ui.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            ui.toast("无法打开系统安装器");
        }
    }

    void result(int request) {
        if (request!=INSTALL_PERMISSION || installing==null) return;
        UpdateManifest update=installing;
        installing=null;
        if (ui.getPackageManager().canRequestPackageInstalls()) ui.getWindow().getDecorView().post(()->download(update));
        else ui.toast("未授权安装，原版本未更改");
    }
}

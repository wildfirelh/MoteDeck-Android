package dev.motedeck.remote;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Switch;

import static dev.motedeck.remote.Icons.Shape.*;

final class StatusOptions {
    private static final int NOTIFICATIONS = 2201;
    private final Ui ui;
    private final Runnable render;

    StatusOptions(Ui ui, Runnable render) {
        this.ui = ui;
        this.render = render;
    }

    void panel(LinearLayout body) {
        ui.heading(body, "后台运行");
        LinearLayout card = ui.card();
        boolean enabled = StatusService.enabled(ui);
        boolean visible = StatusService.visible(ui);
        String status = !enabled ? "在通知栏查看状态、暂停或恢复映射"
                : !visible ? "通知已被系统关闭" : StatusService.running() ? "前台服务运行中" : "前台服务未运行";
        LinearLayout row = ui.item(REMOTE, "常驻通知", status, null);
        Switch toggle = new Switch(ui);
        toggle.setContentDescription("常驻通知");
        toggle.setChecked(enabled);
        toggle.setOnClickListener(v -> {
            toggle.setChecked(enabled);
            if (enabled) save(false);
            else confirm();
        });
        row.addView(toggle);
        ui.click(row, toggle::performClick);
        ui.full(card, row);
        if (enabled && !StatusService.running()) {
            ui.divider(card, 61);
            if (!visible) ui.full(card, ui.item(SETTINGS, "打开通知设置", null, this::notifications));
            else ui.full(card, ui.item(RESET, "重试启动", null, () -> StatusService.restore(ui)));
        }
        ui.divider(card, 61);
        ui.full(card, ui.item(PLUS, "添加快捷开关", "下拉快捷设置，轻点暂停或恢复，长按设置", this::addTile));
        ui.full(body, card);

        LinearLayout tip = ui.row();
        ui.pad(tip, 3, 9);
        ui.flex(tip, ui.text("红米、一加若常断开，可允许自启动并放宽电池限制。", 13, Ui.MUTED, false));
        ui.gap(tip, 10);
        tip.addView(ui.text("应用详情", 13, Ui.ACCENT, true));
        ui.icon(tip, RIGHT, Ui.ACCENT, 16);
        ui.click(tip, this::details);
        ui.full(body, tip);
    }

    private void confirm() {
        ui.dialog("开启常驻通知？")
                .setMessage("MoteDeck 会启动前台服务，在通知栏显示映射状态和控制按钮。手机重启或应用更新后会尝试恢复。"
                        + "\n\n系统仍可能结束后台进程。开启常驻不会自动启动 MonetSU 或 Shizuku，也不会开启无障碍服务。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开启", (d, i) -> {
                    if (Build.VERSION.SDK_INT >= 33 && ui.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                        ui.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS);
                    } else enableIfVisible();
                }).show();
    }

    void permission(int request, int[] grants) {
        if (request != NOTIFICATIONS || ui.isFinishing() || ui.isDestroyed() || grants.length == 0) return;
        if (grants[0] == PackageManager.PERMISSION_GRANTED) enableIfVisible();
        else blocked();
    }

    private void enableIfVisible() {
        if (StatusService.visible(ui)) save(true);
        else blocked();
    }

    private void save(boolean enabled) {
        StatusService.setEnabled(ui, enabled);
        render.run();
    }

    private void blocked() {
        ui.dialog("常驻通知尚未开启")
                .setMessage("请在系统设置中允许 MoteDeck 发送通知，确认「遥控器常驻状态」已开启，再回来打开常驻通知。普通按键映射仍可使用。")
                .setNegativeButton("暂不设置", null)
                .setPositiveButton("通知设置", (d, i) -> notifications()).show();
    }

    private void notifications() {
        NotificationManager manager = ui.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(StatusService.CHANNEL);
        boolean blocked = manager.areNotificationsEnabled() && channel != null
                && channel.getImportance() == NotificationManager.IMPORTANCE_NONE;
        Intent settings = new Intent(blocked ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                : Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ui.getPackageName());
        if (blocked) settings.putExtra(Settings.EXTRA_CHANNEL_ID, StatusService.CHANNEL);
        try { ui.startActivity(settings); }
        catch (ActivityNotFoundException | SecurityException unavailable) { details(); }
    }

    private void details() {
        try {
            ui.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", ui.getPackageName(), null)));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            ui.toast("请在系统设置的应用管理中找到 MoteDeck");
        }
    }

    private void addTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            StatusBarManager bar = ui.getSystemService(StatusBarManager.class);
            if (bar != null) {
                try {
                    bar.requestAddTileService(new ComponentName(ui, RemoteTile.class), "MoteDeck",
                            Icon.createWithResource(ui, R.drawable.ic_remote_status), ui.getMainExecutor(), result -> {
                                if (ui.isFinishing() || ui.isDestroyed()) return;
                                switch (result) {
                                    case StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> ui.toast("已添加 MoteDeck 快捷开关");
                                    case StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> ui.toast("快捷设置中已有 MoteDeck");
                                    case StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> ui.toast("也可在快捷设置中点「编辑」手动添加");
                                    default -> manualTile();
                                }
                            });
                    return;
                } catch (SecurityException | IllegalStateException unavailable) {
                    // Some system panels only support manual placement.
                }
            }
        }
        manualTile();
    }

    private void manualTile() {
        ui.dialog("手动添加快捷开关")
                .setMessage("下拉并展开快捷设置或控制中心，点「编辑」或铅笔图标。找到 MoteDeck，将它拖到常用区域并保存。")
                .setPositiveButton("知道了", null).show();
    }
}

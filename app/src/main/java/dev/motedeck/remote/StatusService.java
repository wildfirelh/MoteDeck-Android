package dev.motedeck.remote;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** An opt-in status display. Android binds the accessibility service independently. */
public final class StatusService extends Service {
    static final String CHANNEL = "remote_status";
    private static final int NOTIFICATION = 220;
    private static StatusService current;
    private String lastTitle, lastText;

    static boolean enabled(Context context) {
        return context.getSharedPreferences("status", MODE_PRIVATE).getBoolean("enabled", false);
    }

    static boolean running() { return current != null; }

    static boolean visible(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return false;
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("status", MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply();
        restore(context);
    }

    /** Call only from visible UI or an eligible boot/update broadcast. Never retry in a loop. */
    static void restore(Context context) {
        if (!enabled(context) || !visible(context)) {
            if (current != null) current.finish();
            return;
        }
        if (current != null) {
            refresh(context);
            return;
        }
        try {
            context.startForegroundService(new Intent(context, StatusService.class));
        } catch (SecurityException | IllegalStateException refused) {
            // Background starts can be denied. Keep the preference for the next visible launch.
        }
    }

    /** State changes update existing surfaces. They never start a service in the background. */
    static void refresh(Context context) {
        RemoteTile.requestUpdate(context);
        if (current != null) current.show(false);
    }

    static void pause(Context context, boolean paused) {
        new Profiles(context).pause(paused);
        refresh(context);
        notifyUi();
    }

    static Intent settings(Context context) {
        return new Intent(context, MainActivity.class).setAction(MainActivity.ACTION_STATUS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    static PendingIntent openSettings(Context context) {
        return PendingIntent.getActivity(context, NOTIFICATION, settings(context), PendingIntent.FLAG_IMMUTABLE);
    }

    private static void notifyUi() {
        if (RemoteService.monitor != null) RemoteService.monitor.statusChanged();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return show(true) ? START_STICKY : START_NOT_STICKY;
    }

    private boolean show(boolean starting) {
        if (!enabled(this) || !visible(this)) {
            finish();
            return false;
        }
        Profiles profiles = new Profiles(this);
        boolean paused = profiles.paused();
        String title = paused ? "MoteDeck · 映射已暂停" : RemoteService.connected
                ? "MoteDeck · 按键映射中" : "MoteDeck · 等待无障碍服务";
        String text = RemoteService.connected ? "无障碍已连接" : "无障碍未连接";
        if (profiles.advanced() != null && RemoteService.link != null) {
            text += " · 专用键增强" + (paused ? "已暂停" : RemoteService.link.ready() ?
                    "已连接" : " · " + RemoteService.link.status());
            if (!paused && RemoteService.link.ready() && profiles.voiceChannel(profiles.advanced())) {
                int state=RemoteService.link.channelState();
                text += state==VoiceChannel.READY?" · 黑键已连接":
                        VoiceChannel.pending(state)?" · 黑键连接中":" · 黑键未连接";
            }
        } else {
            text += " · 点按查看设置";
        }
        if (!starting && title.equals(lastTitle) && text.equals(lastText)) return true;

        try {
            if (starting) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL, "遥控器常驻状态", NotificationManager.IMPORTANCE_LOW);
                channel.setSound(null, null);
                channel.enableVibration(false);
                channel.setShowBadge(false);
                getSystemService(NotificationManager.class).createNotificationChannel(channel);
            }
            Notification notification = notification(title, text, paused);
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION, notification);
            }
        } catch (SecurityException | IllegalStateException | IllegalArgumentException refused) {
            finish();
            return false;
        }
        lastTitle = title;
        lastText = text;
        if (current != this) {
            current = this;
            notifyUi();
        }
        return true;
    }

    private Notification notification(String title, String text, boolean paused) {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_remote_status)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(openSettings(this))
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(true)
                .addAction(action(paused ? StatusBoot.RESUME : StatusBoot.PAUSE, paused ? "恢复映射" : "暂停映射"))
                .addAction(action(StatusBoot.STOP, "关闭常驻"));
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private Notification.Action action(String command, String title) {
        Intent intent = new Intent(this, StatusBoot.class).setAction(command);
        PendingIntent send = PendingIntent.getBroadcast(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        Notification.Action.Builder action = new Notification.Action.Builder(null, title, send);
        if (Build.VERSION.SDK_INT >= 31) action.setAuthenticationRequired(true);
        return action.build();
    }

    private void finish() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        clearRunning();
    }

    private void clearRunning() {
        if (current == this) {
            current = null;
            notifyUi();
        }
    }

    @Override public void onDestroy() {
        clearRunning();
        super.onDestroy();
    }
}

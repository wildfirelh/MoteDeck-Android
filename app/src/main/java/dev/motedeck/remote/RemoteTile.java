package dev.motedeck.remote;

import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** The active-mode tile reflects mapping state without owning either service. */
public final class RemoteTile extends TileService {
    private static String requestedState;

    private static String state(Context context) {
        if (!RemoteService.connected) return "打开设置";
        return new Profiles(context).paused() ? "映射已暂停" : "按键映射中";
    }

    static void requestUpdate(Context context) {
        String state = state(context);
        if (state.equals(requestedState)) return;
        try {
            requestListeningState(context, new ComponentName(context, RemoteTile.class));
            requestedState = state;
        } catch (SecurityException | IllegalStateException unavailable) {
            // System UI may not accept a request while the current user is changing.
        }
    }

    @Override public void onStartListening() {
        super.onStartListening();
        publishState();
    }

    private void publishState() {
        Tile tile = getQsTile();
        if (tile == null) return;
        String status = state(this);
        boolean active = RemoteService.connected && !new Profiles(this).paused();
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("MoteDeck");
        tile.setContentDescription("MoteDeck · " + status);
        if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(status);
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::toggle);
        else toggle();
    }

    private void toggle() {
        if (RemoteService.connected) {
            StatusService.pause(this, !new Profiles(this).paused());
            // Active tiles may already be listening when clicked, so another
            // requestListeningState() need not trigger onStartListening().
            publishState();
        } else if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(StatusService.openSettings(this));
        } else {
            openLegacySettings();
        }
    }

    // The PendingIntent overload only exists from Android 14 onwards.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void openLegacySettings() {
        startActivityAndCollapse(StatusService.settings(this));
    }
}

package dev.motedeck.remote;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Non-exported receiver for system lifecycle broadcasts and explicit notification actions. */
public final class StatusBoot extends BroadcastReceiver {
    static final String PAUSE = "dev.motedeck.remote.status.PAUSE";
    static final String RESUME = "dev.motedeck.remote.status.RESUME";
    static final String STOP = "dev.motedeck.remote.status.STOP";

    @Override public void onReceive(Context context, Intent intent) {
        if (!StatusService.enabled(context)) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            StatusService.restore(context);
            return;
        }
        if (context.getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
        if (STOP.equals(action)) StatusService.setEnabled(context, false);
        else if (PAUSE.equals(action) || RESUME.equals(action)) StatusService.pause(context, PAUSE.equals(action));
    }
}

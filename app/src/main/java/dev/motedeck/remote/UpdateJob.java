package dev.motedeck.remote;

import android.app.job.*;
import android.content.ComponentName;
import android.content.Context;

public final class UpdateJob extends JobService {
    private static final int ID=27462;
    private volatile JobParameters active;

    static void schedule(Context context,boolean enabled) {
        JobScheduler scheduler=context.getSystemService(JobScheduler.class);
        if (!enabled) { scheduler.cancel(ID); return; }
        if (scheduler.getPendingJob(ID)==null) {
            scheduler.schedule(new JobInfo.Builder(ID,new ComponentName(context,UpdateJob.class))
                    .setPeriodic(UpdateClient.DAY).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        active=params;
        UpdateClient.WORK.execute(()->{
            UpdateClient client=new UpdateClient(this);
            try {
                if (active==params && client.auto()) client.check(false);
            } catch (Exception ignored) {
                // Background failures are silent. The next foreground check can retry.
            } finally {
                if (active==params) { active=null; jobFinished(params,false); }
            }
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { active=null; return true; }
}

package br.com.gdantas.watch;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Only while a print has actually been observed. Wear OS may defer the work. */
public final class AlertJob extends JobService {
    static final int ID = 314;
    private JobParameters running;

    static void sync(Context c) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (!PrintAlerts.enabled(c) || !PrintAlerts.tracking(c)) {
            scheduler.cancel(ID);
        } else if (scheduler.getPendingJob(ID) == null) {
            scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(c, AlertJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60 * 1000L).build());
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!PrintAlerts.enabled(this) || !PrintAlerts.tracking(this)) {
            sync(this);
            return false;
        }
        running = params;
        Monitor.refresh(this, false);
        // The single worker posts the refresh result before this completion barrier.
        Monitor.worker.execute(() -> Monitor.main.post(() -> {
            if (running != params) return;
            running = null;
            jobFinished(params, false);
        }));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        running = null;
        return false;
    }
}

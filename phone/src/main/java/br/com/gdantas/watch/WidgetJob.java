package br.com.gdantas.watch;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class WidgetJob extends JobService {
    static final int ID=315;
    private JobParameters running;
    @Override public boolean onStartJob(JobParameters job){
        if(!Session.exists(this)){PhoneMonitor.schedule(this);return false;}
        running=job;
        PhoneMonitor.refresh(this,false);
        Poller poller=PhoneMonitor.poller;
        poller.worker.execute(()->poller.main.post(()->{
            if(running==job){
                running=null;
                jobFinished(job,false);
            }
        }));
        return true;
    }
    @Override public boolean onStopJob(JobParameters job){running=null;return false;}
}

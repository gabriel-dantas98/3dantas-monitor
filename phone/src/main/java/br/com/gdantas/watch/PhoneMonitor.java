package br.com.gdantas.watch;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;

final class PhoneMonitor {
    static final Poller poller=new Poller(PhoneMonitor::publish);
    private static Reading[] rows=PrinterFeed.empty();
    static boolean loading;
    static String message="";
    static Runnable changed;
    static Reading[] get(Context c){return rows;}
    static void reset(Context c){
        poller.reset();
        rows=PrinterFeed.empty();
        publish(c,rows,false,"",false);
        schedule(c);
    }
    static void schedule(Context c){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(scheduler==null)return;
        if(!Session.exists(c) || (!LauncherRows.pinned(c) && AppWidgetManager.getInstance(c).getAppWidgetIds(
                new ComponentName(c,PhoneWidget.class)).length==0)){
            scheduler.cancel(WidgetJob.ID);
        }else if(scheduler.getPendingJob(WidgetJob.ID)==null){
            scheduler.schedule(new JobInfo.Builder(WidgetJob.ID,new ComponentName(c,WidgetJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15*60*1000L).build());
        }
    }
    private static void publish(Context c,Reading[] values,boolean busy,String notice,boolean stop){
        loading=busy;message=notice;
        if(values!=null)rows=values;
        if(stop)c.getSystemService(JobScheduler.class).cancel(WidgetJob.ID);
        PhoneWidget.update(c);
        if(values!=null || !busy)LauncherRows.update(c,rows,busy);
        if(changed!=null)changed.run();
    }
    static void refresh(Context c,boolean manual){
        if(changed!=null)schedule(c);
        poller.refresh(c,manual || changed!=null);
    }
}

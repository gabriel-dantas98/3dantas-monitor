package br.com.gdantas.watch;

import android.content.Context;
import android.os.Handler;
import androidx.wear.tiles.TileService;
import java.util.concurrent.ExecutorService;

final class Monitor {
    private static final Poller poller = new Poller(Monitor::publish);
    static final ExecutorService worker=poller.worker;
    static final Handler main=poller.main;
    private static volatile Reading[] rows;
    static volatile boolean loading;
    static volatile String message="";
    static Runnable changed;

    static Reading[] get(Context c){
        long now=System.currentTimeMillis();
        if(!Session.exists(c))return new Reading[]{Reading.demo(0,now),Reading.demo(1,now)};
        Reading[] current=rows;
        return current==null?PrinterFeed.empty():current;
    }
    static void reset(Context c){
        poller.reset();
        PrintAlerts.reset(c);
        AlertJob.sync(c);
        rows=null;
        loading=false;
        message="";
        update(c);
    }
    static void update(Context c){
        TileService.getUpdater(c).requestUpdate(PrinterTile.class);
        if(changed!=null)changed.run();
    }
    private static void publish(Context c,Reading[] values,boolean busy,String notice,boolean stop){
        loading=busy;
        message=notice;
        if(values!=null){
            rows=values;
            PrintAlerts.observe(c,values);
            AlertJob.sync(c);
        } else if(stop){
            PrintAlerts.reset(c);
            AlertJob.sync(c);
        }
        update(c);
    }
    static void refresh(Context c,boolean manual){poller.refresh(c,manual || changed!=null);}
}

package br.com.gdantas.watch;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One serial executor per app process. UI calls and result delivery use the main thread. */
final class Poller {
    interface Target {
        void publish(Context c,Reading[] result,boolean loading,String error,boolean blocked);
    }
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler main=new Handler(Looper.getMainLooper());
    private final Target target;
    private PrinterFeed feed=new PrinterFeed();
    private boolean busy,blocked;
    private long next;
    private Reading[] latest;

    Poller(Target target){this.target=target;}
    void reset(){
        feed.close();
        feed=new PrinterFeed();
        busy=blocked=false;next=0;latest=null;
    }
    void refresh(Context source,boolean foreground){
        Context c=source.getApplicationContext();
        long now=SystemClock.elapsedRealtime();
        if(busy || blocked || !Session.exists(c) || now<next)return;
        busy=true;next=now+60000;
        PrinterFeed run=feed;
        target.publish(c,null,true,"",false);
        worker.execute(()->{
            boolean stop=false;
            String notice="";
            try{
                String token=Session.read(c);
                run.read(token,foreground,rows->main.post(()->{
                    if(run!=feed || !busy)return;
                    latest=rows==null?PrinterFeed.empty():rows;
                    target.publish(c,latest,true,rows==null?c.getString(R.string.feed_models):"",false);
                }));
            }catch(CloudClient.Failure e){
                stop=e.status==401 || e.status==403 || e.status==429;
                notice=CloudMessages.text(c,e);
            }catch(IOException e){
                notice=c.getString(R.string.feed_error);
            }catch(Exception e){
                stop=true;
                notice=c.getString(R.string.feed_session);
            }
            final boolean halt=stop;
            final String error=notice;
            main.post(()->{
                if(run!=feed)return;
                busy=false;blocked=halt;
                String message=error;
                if(message.isEmpty() && PrinterFeed.partial(latest)){
                    boolean missingTime=false;
                    for(Reading row:latest)if("printing".equals(row.state) && row.minutes==null)missingTime=true;
                    message=c.getString(missingTime?R.string.feed_partial:R.string.feed_progress);
                }
                if(message.isEmpty() && latest!=null && latest.length==0)
                    message=c.getString(R.string.feed_models);
                if(halt)feed.close();
                target.publish(c,null,false,message,blocked);
            });
        });
    }
}

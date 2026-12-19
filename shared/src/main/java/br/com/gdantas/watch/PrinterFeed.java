package br.com.gdantas.watch;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

/** A single session. Keep only observations in memory. No print-control topics. */
final class PrinterFeed {
    private final Reports.Cache cache=new Reports.Cache();
    private volatile boolean closed;
    private long nextFresh;

    void close(){closed=true;cache.clear();}

    static Reading[] empty(){
        return new Reading[0];
    }

    static boolean partial(Reading[] rows){
        if(rows==null)return false;
        for(Reading r:rows)if("printing".equals(r.state) && (r.progress==null || r.minutes==null))return true;
        return false;
    }

    static Reading[] combine(CloudClient.Printer[] found,Map<String,Reports.Sample> reports,
                             Map<String,CloudClient.Current> jobs,long now){
        Reading[] result=new Reading[found.length];
        Map<String,Integer> sequence=new HashMap<>();
        for(int i=0;i<found.length;i++){
            CloudClient.Printer p=found[i];
            String model=Reading.modelOf(p.model,p.name);
            if(model.isEmpty() || model.length()>20 || !model.matches("[a-zA-Z0-9 ._+-]+"))
                model="pt".equals(Locale.getDefault().getLanguage())?"Impressora":"Printer";
            int ordinal=sequence.merge(model,1,Integer::sum);
            String label=ordinal==1?model:model+" #"+ordinal;
            Reports.Sample sample=reports.get(p.serial);
            if(sample==null)sample=new Reports.Sample();
            CloudClient.Current job=jobs.get(p.serial);
            String state="unknown".equals(sample.state)?p.state:sample.state;
            if(job!=null && ("printing".equals(state)||"paused".equals(state))
                && (sample.taskId==null||job.task.isEmpty()||job.task.equals(sample.taskId))
                && !Reports.expired(job.at,now)){
                // A real-time report wins over an old cloud snapshot. Never move a previous
                // job's percentage into a fresh job when progress has already restarted.
                boolean conflict=sample.progress!=null && job.progress!=null &&
                        (sample.progressAt>=job.at ? sample.progress<job.progress : sample.progress>job.progress);
                if(!conflict && job.progress!=null && (sample.progress==null || sample.progressAt<job.at)){
                    sample.progress=job.progress;sample.progressAt=job.at;
                }
                if(!conflict && job.minutes!=null && (sample.minutesLeft==null || sample.minutesAt<job.at)){
                    sample.minutesLeft=job.minutes;
                    sample.minutesAt=job.at;
                }
            }
            result[i]=new Reading(model,label,p.serial,p.state,sample,now);
        }
        return result;
    }

    void read(String token,boolean foreground,Consumer<Reading[]> emit) throws IOException {
        CloudClient.Printer[] found=ordered(CloudClient.listPrinters(token));
        Map<String,String> states=new HashMap<>();
        Set<String> active=new HashSet<>();
        List<String> ids=new ArrayList<>();
        for(CloudClient.Printer p:found){
            states.put(p.serial,p.state);
            if(!"offline".equals(p.state))ids.add(p.serial);
            if("printing".equals(p.state)||"paused".equals(p.state))active.add(p.serial);
        }
        if(closed)return;
        cache.sync(states);
        if(states.isEmpty()){emit.accept(null);return;}
        Reading[] initial=combine(found,cache.snapshot(),Collections.emptyMap(),System.currentTimeMillis());
        emit.accept(initial);
        if(ids.isEmpty()||closed)return;
        Map<String,CloudClient.Current> latest=Collections.emptyMap();
        if(!active.isEmpty()){
            try{
                // One fresh read instead of the normal request, only on an incomplete foreground view.
                long now=System.currentTimeMillis();
                boolean fresh=foreground && partial(initial) && now>=nextFresh;
                if(fresh)nextFresh=now+300000;
                latest=CloudClient.current(token,active,fresh);
                if(!latest.isEmpty())emit.accept(combine(found,cache.snapshot(),latest,System.currentTimeMillis()));
            }catch(CloudClient.Failure e){
                if(e.status==401 || e.status==403 || e.status==429)throw e;
                // Optional details endpoint unavailable. Keep the verified binding and try MQTT.
            }
        }
        if(closed)return;
        final Map<String,CloudClient.Current> jobs=latest;
        Consumer<Map<String,Reports.Sample>> publish=reports->{
            if(!closed)emit.accept(combine(found,reports,jobs,System.currentTimeMillis()));
        };
        String user=CloudClient.mqttUsername(token);
        if(closed)return;
        publish.accept(Reports.listen(user,token,ids,cache,foreground?publish:null));
    }
    static CloudClient.Printer[] ordered(List<CloudClient.Printer> bindings){
        Map<String,CloudClient.Printer> unique=new TreeMap<>();
        for(CloudClient.Printer p:bindings)unique.put(p.serial,p);
        List<CloudClient.Printer> printers=new ArrayList<>(unique.values());
        printers.sort(Comparator.comparingInt((CloudClient.Printer p)->{
            int priority=Reading.identify(p.model,p.name);
            return priority<0?2:priority;
        }).thenComparing(p->p.model).thenComparing(p->p.serial));
        return printers.toArray(new CloudClient.Printer[0]);
    }
}

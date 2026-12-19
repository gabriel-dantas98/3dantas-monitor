package br.com.gdantas.watch;

import java.util.Locale;
import java.util.Calendar;
import java.text.SimpleDateFormat;
import java.util.Date;

final class Reading {
    final String name, state, model, key;
    final Integer progress, minutes;
    final String[] colors;
    final int active;
    final long at;
    private final long estimateAt;

    Reading(int i, String status, Reports.Sample sample, long at) {
        this(i==0?"A2L":"A1 mini",i==0?"A2L":"A1 mini","demo"+i,status,sample,at);
    }
    Reading(String model,String name,String key,String status,Reports.Sample sample,long at){
        this.name=name;
        this.model=model;
        this.key=key;
        if (sample == null) sample = new Reports.Sample();
        String reported = sample.state;
        if (sample.stateAt > 0 && Reports.expired(sample.stateAt, at)) reported = "unknown";
        if ("unknown".equals(reported)) reported = status;

        Integer percent = valid(sample.progress, sample.progressAt, at, 100);
        Integer left = valid(sample.minutesLeft, sample.minutesAt, at, 43200);
        if ("unknown".equals(reported) && left != null && left > 0 && (percent == null || percent < 100))
            reported = "printing";
        state = reported;
        boolean running = state.equals("printing") || state.equals("paused");
        minutes = running ? left : null;
        progress = running || state.equals("unknown") ? percent : null;
        estimateAt = sample.minutesAt > 0 ? sample.minutesAt : at;
        boolean showTrays = sample.colorsAt == 0 || !Reports.expired(sample.colorsAt, at);
        colors = showTrays ? sample.colors : new String[0];
        active = showTrays ? sample.activeSlot : -1;

        // The dial has a single freshness indicator. Never date an older metric as new.
        long oldest = at;
        if (!sample.state.equals("unknown") && sample.stateAt > 0 && !Reports.expired(sample.stateAt, at))
            oldest = Math.min(oldest, sample.stateAt);
        if (progress != null && sample.progressAt > 0) oldest = Math.min(oldest, sample.progressAt);
        if (minutes != null) oldest = Math.min(oldest, estimateAt);
        if (colors.length > 0 && sample.colorsAt > 0) oldest = Math.min(oldest, sample.colorsAt);
        this.at = oldest;
    }
    private static Integer valid(Integer n, long measuredAt, long now, int max) {
        if (n == null || n < 0 || n > max || (measuredAt != 0 && Reports.expired(measuredAt, now)))
            return null;
        return n;
    }
    static int identify(String model, String name) {
        String kind=modelOf(model,name);
        return "A2L".equals(kind)?0:"A1 mini".equals(kind)?1:-1;
    }
    static String modelOf(String product,String alias){
        String model=knownModel(product);
        if(model!=null)return model;
        if(product==null || product.trim().isEmpty() || product.equalsIgnoreCase("unknown")){
            model=knownModel(alias);
            return model==null?"":model;
        }
        return product.trim().replaceFirst("(?i)^Bambu Lab +","");
    }
    // IDs from Bambu Studio's Resources/printers/*.json. Do not guess by serial prefix.
    static String knownModel(String field){
        if(field==null)return null;
        String code=field.trim().toUpperCase(Locale.ROOT).replaceFirst("^BAMBU\\s*LAB\\s*","")
                .replaceAll("[ ._-]","");
        switch(code){
            case "N1": case "A1MINI": return "A1 mini";
            case "N2S": case "A1": return "A1";
            case "N9": case "A2L": return "A2L";
            case "C11": case "P1P": return "P1P";
            case "C12": case "P1S": return "P1S";
            case "N7": case "P2S": return "P2S";
            case "BLP001": case "X1C": case "X1CARBON": return "X1 Carbon";
            case "BLP002": case "X1": return "X1";
            case "C13": case "X1E": return "X1E";
            case "N6": case "X2D": return "X2D";
            case "O1D": case "H2D": return "H2D";
            case "O1E": case "H2DPRO": return "H2D Pro";
            case "O1S": case "H2S": return "H2S";
            case "O1C": case "O1C2": case "H2C": return "H2C";
            default: return null;
        }
    }
    String finishTime(long now, Locale locale, boolean hour24) {
        if(old(now) || !"printing".equals(state) || minutes==null)return "";
        long end=estimateAt+minutes*60000L;
        if(end<=now)return "";
        Calendar day=Calendar.getInstance(locale);
        day.setTimeInMillis(now);
        day.set(Calendar.HOUR_OF_DAY,0);
        day.set(Calendar.MINUTE,0);
        day.set(Calendar.SECOND,0);
        day.set(Calendar.MILLISECOND,0);
        day.add(Calendar.DATE,1);
        String time=clock(end,locale,hour24);
        if(end<day.getTimeInMillis())return time;
        day.add(Calendar.DATE,1);
        boolean pt="pt".equals(locale.getLanguage());
        if(end<day.getTimeInMillis())return (pt?"amanhã ":"tomorrow ")+time;
        return new SimpleDateFormat(pt?"dd/MM":"MMM d",locale).format(new Date(end))+" "+time;
    }
    boolean old(long now) { return Reports.expired(at, now); }
    String label(long now, Locale locale) {
        boolean pt = "pt".equals(locale.getLanguage());
        if (old(now)) return pt ? "Atualizar" : "Refresh";
        switch (state) {
            case "printing":
                if(minutes!=null && estimateAt+minutes*60000L<=now) return pt ? "Finalizando" : "Finishing";
                return pt ? "Em curso" : "Printing";
            case "paused": return pt ? "Pausa" : "Paused";
            case "offline": return "Offline";
            case "idle": return pt ? "Livre" : "Idle";
            case "failed": return pt ? "Falha" : "Failed";
            case "finished": return pt ? "Pronta" : "Done";
            default: return pt ? "Sem dados" : "No data";
        }
    }
    String sub(long now, Locale locale, boolean hour24) {
        boolean pt = "pt".equals(locale.getLanguage());
        if (!old(now) && state.equals("printing")) {
            String finish=finishTime(now,locale,hour24);
            if(!finish.isEmpty())return (pt?"Fim ":"Ends ")+finish;
            if(minutes==null)return pt?"Sem previsão":"No ETA";
        }
        if (at > 0) return (pt ? "Às " : "At ")+clock(at, locale, hour24);
        return pt ? "Toque para abrir" : "Tap to open";
    }
    static String clock(long t, Locale locale, boolean hour24) {
        return new SimpleDateFormat(hour24 ? "HH:mm" : "h:mm a", locale).format(new Date(t));
    }
    static Reading demo(int index, long at) {
        Reports.Sample s = new Reports.Sample();
        s.minutesLeft = index == 0 ? 42 : 78;
        s.progress = index == 0 ? 68 : 32;
        s.colors = index == 0 ? new String[]{"#494c54","#efb13e","#48b978","#e65453"}
            : new String[]{"#d5d9df","#6b4aa3","#3599ed","#38383e"};
        s.activeSlot = index+1;
        return new Reading(index,"printing",s,at);
    }
}

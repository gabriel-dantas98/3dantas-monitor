package br.com.gdantas.watch;

import java.util.Calendar;
import java.util.Locale;

public class ReadingTest {
    public static void main(String[] args) {
        Locale pt=Locale.forLanguageTag("pt-BR"), en=Locale.US;
        Calendar calendar=Calendar.getInstance(Locale.ROOT);
        calendar.clear();
        calendar.set(2026, Calendar.DECEMBER, 19, 13, 5);
        long time=calendar.getTimeInMillis();

        assert Reading.identify("Bambu Lab A2L","any")==0;
        assert Reading.identify("A1 mini","any")==1;
        assert Reading.identify("unknown","A1mini")==1;
        assert Reading.identify("unknown","X1C")==-1;
        assert Reading.clock(time,pt,true).equals("13:05");
        assert Reading.clock(time,en,true).equals("13:05");
        assert Reading.clock(time,en,false).equals("1:05 PM");
        assert Reading.clock(time,pt,false).startsWith("1:05 ");
        Reading demo=Reading.demo(0,time);
        assert demo.label(time,pt).equals("Em curso");
        assert demo.label(time+60000L,en).equals("Printing");
        assert demo.label(time+300000L,pt).equals("Atualizar");
        assert demo.label(time+300000L,en).equals("Refresh");
        assert demo.sub(time,pt,true).equals("Fim 13:47");
        assert demo.sub(time,en,false).equals("Ends 1:47 PM");
        assert demo.sub(time+300000L,pt,true).equals("Às 13:05");
        assert Reading.demo(1,time).label(time,pt).equals("Em curso");
        assert new Reading(0,"idle",null,time).progress==null;
        assert new Reading(0,"finished",null,time).progress==null;
        Reading absent=new Reading(0,"unknown",null,0);
        assert absent.sub(time,pt,true).equals("Toque para abrir");
        assert absent.sub(time,en,false).equals("Tap to open");
        String[][] states={
            {"printing","Em curso","Printing"}, {"paused","Pausa","Paused"},
            {"offline","Offline","Offline"}, {"idle","Livre","Idle"},
            {"failed","Falha","Failed"}, {"finished","Pronta","Done"},
            {"unknown","Sem dados","No data"}
        };
        for (String[] row:states) {
            Reading reading=new Reading(0,row[0],null,time);
            assert reading.label(time,pt).equals(row[1]);
            assert reading.label(time,en).equals(row[2]);
        }
        Reports.Sample s=new Reports.Sample();
        s.state="paused"; s.progress=58; s.minutesLeft=97;
        Reading r=new Reading(1,"printing",s,time);
        assert r.label(time,pt).equals("Pausa");
        assert r.sub(time,en,false).equals("At 1:05 PM");
        assert !r.sub(time,pt,true).contains("Fim");
        assert !r.label(time,pt).contains("%");
        s.state="printing"; s.minutesLeft=0;
        Reading ending=new Reading(1,"idle",s,time);
        assert ending.label(time,pt).equals("Finalizando");
        assert ending.label(time,en).equals("Finishing");
        Reading noMetrics=new Reading(0,"printing",null,time);
        assert noMetrics.sub(time,pt,true).equals("Sem previsão");
        assert noMetrics.sub(time,en,true).equals("No ETA");
        Reports.Sample partial=new Reports.Sample();
        partial.progress=0;
        Reading noEta=new Reading(0,"printing",partial,time);
        assert noEta.sub(time,pt,true).equals("Sem previsão");
        assert noEta.sub(time,en,true).equals("No ETA");
        assert noEta.progress==0;
        partial.progress=null;
        partial.minutesLeft=20;
        partial.minutesAt=time-120000L;
        Reading noProgress=new Reading(0,"unknown",partial,time);
        assert noProgress.state.equals("printing") && noProgress.progress==null;
        assert noProgress.label(time,pt).equals("Em curso");
        assert noProgress.sub(time,en,false).equals("Ends 1:23 PM");
        assert noProgress.sub(time+60000L,pt,true).equals("Fim 13:23");
        Reports.Sample overnight=new Reports.Sample();
        overnight.minutesLeft=720;
        Reading tomorrow=new Reading(0,"printing",overnight,time);
        assert tomorrow.sub(time,pt,true).equals("Fim amanhã 01:05");
        assert tomorrow.sub(time,en,false).equals("Ends tomorrow 1:05 AM");
        overnight.minutesLeft=2880;
        assert new Reading(0,"printing",overnight,time).sub(time,pt,true).equals("Fim 21/12 13:05");
        partial.progress=30;
        partial.progressAt=time-180000L;
        Reading cached=new Reading(0,"printing",partial,time);
        assert cached.at==time-180000L;
        assert cached.label(time,en).equals("Printing");
        assert cached.sub(time,en,false).equals("Ends 1:23 PM");
        assert cached.old(time+120000L);
        Reading newer=new Reading(0,"printing",partial,time+120000L);
        assert newer.progress==null && newer.minutes==20;
        assert newer.label(time+120000L,en).equals("Printing");
        assert new Reading(0,"offline",partial,time).minutes==null;
        partial.minutesLeft=0;
        partial.progress=100;
        assert new Reading(0,"unknown",partial,time).state.equals("unknown");
        System.out.println("Reading OK · PT/EN, 12/24 h, campos ausentes, ETA e validade independente");
    }
}

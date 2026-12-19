package br.com.gdantas.watch;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.text.format.DateFormat;
import java.util.Locale;

/** A 360-unit dial. The Tile splits it at the equator into two accessible targets. */
final class Face extends View {
    private static final int FG=0xfff4f4f4, SECONDARY=0xffbbc0c3, GREEN=0xff13d271,
        BLUE=0xff85ccff, TRACK=0xff434749, BACK=0xff121415;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private int page;
    private final java.util.Map<String,Bitmap> icons=new java.util.HashMap<>();
    Face page(int index){page=index;return this;}
    private final int selected;
    public Face(Context c) { this(c,-1); }
    @Override public boolean performClick() { return super.performClick(); }
    Face(Context c, int selected) {
        super(c);
        this.selected = selected;
    }
    private void text(Canvas canvas,String s,float x,float y,float size,float max,int color,Paint.Align align) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTextAlign(align);
        p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        p.setTextSize(size);
        if (p.measureText(s)>max) p.setTextSize(size*max/p.measureText(s));
        canvas.drawText(s,x,y,p);
    }
    private void icon(Canvas c,String model,int x,int y,int size) {
        p.setColor(Color.WHITE);
        c.drawBitmap(icons.computeIfAbsent(model,m->PrinterIcons.bitmap(getContext(),m)),null,new Rect(x,y,x+size,y+size),p);
    }
    private int ink(Reading r,long now) {
        if (r.old(now)||r.state.equals("unknown")||r.state.equals("offline")) return SECONDARY;
        if (r.state.equals("paused")) return 0xffffbb44;
        if (r.state.equals("failed")) return 0xffff7676;
        return GREEN;
    }
    private void colors(Canvas c,Reading r,int x,int y,int gap,int radius) {
        int start = r.active < 0 ? 0 : (r.active/4)*4;
        int count = Math.min(4,r.colors.length-start);
        for (int i=0;i<count;i++) {
            int cx=x+(i*2-count+1)*gap/2;
            if (i+start==r.active) {
                p.setColor(FG);
                c.drawCircle(cx,y,radius+3,p);
                p.setColor(BACK);
                c.drawCircle(cx,y,radius+2,p);
            }
            p.setColor(Color.parseColor(r.colors[start+i]));
            c.drawCircle(cx,y,radius,p);
        }
    }
    void paint(Canvas c,Reading[] rows,long now,boolean demo) {
        Context context = getContext();
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        boolean hour24 = DateFormat.is24HourFormat(context);
        c.drawColor(BACK);
        int pages=Math.max(1,(rows.length+1)/2);
        int start=2*Math.floorMod(page,pages);
        if (rows.length==0) {
            text(c,context.getString(Monitor.loading?R.string.panel_loading:R.string.panel_open),180,178,23,266,FG,Paint.Align.CENTER);
            text(c,context.getString(R.string.panel_options),180,246,20,215,BLUE,Paint.Align.CENTER);
            return;
        }
        if (selected>=0 && selected<rows.length) {
            Reading r=rows[selected];
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(12);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(TRACK);
            c.drawArc(17,17,343,343,137,266,false,p);
            if (!r.old(now) && r.progress!=null) {
                p.setColor(ink(r,now));
                c.drawArc(17,17,343,343,137,2.66f*r.progress,false,p);
            }
            p.setStyle(Paint.Style.FILL);
            icon(c,r.model,134,34,92);
            text(c,r.name,180,153,23,185,FG,Paint.Align.CENTER);
            text(c,r.label(now,locale),180,201,42,255,FG,Paint.Align.CENTER);
            text(c,r.sub(now,locale,hour24),180,231,21,230,BLUE,Paint.Align.CENTER);
            if (!r.old(now)) colors(c,r,180,260,25,9);
            text(c,context.getString(demo ? R.string.panel_demo : R.string.panel_back),180,311,17,181,SECONDARY,Paint.Align.CENTER);
            return;
        }
        String next=(start/2+1)+" / "+pages+"  ›";
        boolean app=context instanceof WatchActivity;
        text(c,pages>1 && app?next:Reading.clock(now,locale,hour24),180,48,23,130,pages>1 && app?BLUE:SECONDARY,Paint.Align.CENTER);
        boolean single=rows.length-start==1;
        for(int i=0;i<2 && start+i<rows.length;i++) {
            Reading r=rows[start+i];
            int y=single?160:104+i*112;
            icon(c,r.model,40,y-30,75);
            text(c,r.name,123,y,22,85,FG,Paint.Align.LEFT);
            text(c,r.label(now,locale),311,y,22,100,ink(r,now)==GREEN?FG:ink(r,now),Paint.Align.RIGHT);
            text(c,r.sub(now,locale,hour24),123,y+29,17,r.at>0?112:180,BLUE,Paint.Align.LEFT);
            if(!r.old(now)) colors(c,r,282,y+23,15,5);
            p.setColor(TRACK);
            if(!r.old(now)&&r.progress!=null)c.drawRoundRect(123,y+42,311,y+47,3,3,p);
            if(!r.old(now)&&r.progress!=null) {
                float end=123+1.88f*r.progress;
                p.setColor(ink(r,now));
                c.drawRoundRect(123,y+42,end,y+47,3,3,p);
                p.setColor(FG);
                c.drawCircle(end,y+44.5f,5,p);
                p.setColor(ink(r,now));
                c.drawCircle(end,y+44.5f,3.5f,p);
            }
        }
        p.setColor(TRACK);
        p.setStrokeWidth(1);
        if(!single)c.drawLine(36,180,324,180,p);
        if (context instanceof WatchActivity) {
            text(c,context.getString(demo ? R.string.panel_sign_in : R.string.panel_options),
                    180,311,19,180,BLUE,Paint.Align.CENTER);
        } else {
            String footer;
            if(pages>1)footer=next;
            else if (demo) footer=context.getString(R.string.panel_demo);
            else if (Monitor.loading) footer=context.getString(R.string.panel_loading);
            else if (!Monitor.message.isEmpty()) footer=context.getString(R.string.panel_notice);
            else if (rows[0].at==0 && (single||rows[1].at==0)) footer=context.getString(R.string.panel_open);
            else footer=context.getString(R.string.panel_read,
                    Reading.clock(single?rows[0].at:Math.max(rows[0].at,rows[1].at),locale,hour24));
            text(c,footer,180,311,pages>1?22:17,180,pages>1?BLUE:SECONDARY,Paint.Align.CENTER);
        }
    }
    @Override protected void onDraw(Canvas c) {
        float scale = Math.min(getWidth(),getHeight())/360f;
        c.save();
        c.translate((getWidth()-360*scale)/2,(getHeight()-360*scale)/2);
        c.scale(scale,scale);
        paint(c,Monitor.get(getContext()),System.currentTimeMillis(),!Session.exists(getContext()));
        c.restore();
    }
}

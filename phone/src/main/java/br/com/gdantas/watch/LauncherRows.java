package br.com.gdantas.watch;

import android.content.Context;
import android.content.ComponentName;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import java.util.ArrayList;
import java.util.List;

/** Android launcher shortcuts. Only publish when the user pinned the 3dantas panel. */
final class LauncherRows {
    private static final String PREFIX="printer-slot-";
    private LauncherRows(){}
    static boolean pinned(Context c){
        try{
            ShortcutManager manager=c.getSystemService(ShortcutManager.class);
            if(manager!=null)for(ShortcutInfo s:manager.getPinnedShortcuts())
                if("printers".equals(s.getId()))return true;
        }catch(SecurityException | IllegalStateException ignored){}
        return false;
    }
    static String label(Reading r,long now){
        // No serial, nickname, task title or account fields are shared with the launcher.
        String model=Reading.knownModel(r.model)==null?"3D":r.name;
        String value="—";
        if(!r.old(now)){
            switch(r.state){
                case "finished": value="✓";break;
                case "paused": value="Ⅱ";break;
                case "failed": value="!";break;
                case "printing": value=r.progress==null?"…":r.progress+"%";break;
            }
        }
        return model+" · "+value;
    }
    static void update(Context c,Reading[] rows,boolean busy){
        try{
            ShortcutManager manager=c.getSystemService(ShortcutManager.class);
            if(manager==null)return;
            boolean opted=Session.exists(c) && pinned(c);
            List<ShortcutInfo> current=manager.getDynamicShortcuts();
            List<String> previous=new ArrayList<>();
            for(ShortcutInfo item:current)if(item.getId().startsWith(PREFIX))previous.add(item.getId());
            if(!opted || rows.length==0){
                if(!previous.isEmpty() && (!opted || !busy))manager.removeDynamicShortcuts(previous);
                return;
            }
            if(manager.isRateLimitingActive())return;
            int count=Math.min(Math.min(2,rows.length),manager.getMaxShortcutCountPerActivity());
            long now=System.currentTimeMillis();
            List<ShortcutInfo> next=new ArrayList<>();
            boolean changed=previous.size()!=count;
            for(int i=0;i<count;i++){
                String id=PREFIX+i;
                Reading row=rows[i];
                String title=label(row,now);
                ShortcutInfo old=null;
                for(ShortcutInfo info:current)if(id.equals(info.getId()))old=info;
                // Don't wipe a recent reading during the first partial binding snapshot.
                if(old!=null && busy && title.endsWith("…") && old.getShortLabel().toString().startsWith(
                        title.substring(0,title.length()-1)) && old.getShortLabel().toString().endsWith("%"))
                    title=old.getShortLabel().toString();
                if(old==null || !title.contentEquals(old.getShortLabel()))changed=true;
                next.add(new ShortcutInfo.Builder(c,id)
                    .setActivity(new ComponentName(c,MainActivity.class))
                    .setShortLabel(title).setRank(i)
                    .setIcon(Icon.createWithBitmap(PrinterIcons.bitmap(c,row.model)))
                    .setIntent(PhoneWidget.open(c)).build());
            }
            if(changed && count>0)manager.setDynamicShortcuts(next);
        }catch(IllegalArgumentException | SecurityException | IllegalStateException ignored){
            // A launcher may disappear, reject shortcuts or throttle background updates.
        }
    }
}

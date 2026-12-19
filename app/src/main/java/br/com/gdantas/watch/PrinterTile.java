package br.com.gdantas.watch;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.text.format.DateFormat;
import java.util.Locale;
import androidx.wear.tiles.*;
import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.ResourceBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import static androidx.wear.protolayout.DimensionBuilders.dp;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.nio.ByteBuffer;

public final class PrinterTile extends TileService {
    private static String key(int i) { return "printer"+i; }

    static int page(String id,int count){
        int pages=Math.max(1,(count+1)/2);
        if(id!=null && id.matches("page[0-9]{1,6}"))return Integer.parseInt(id.substring(4))%pages;
        return 0;
    }
    private static int[] cuts(int count,int page){
        boolean single=count-2*page<2;
        if(count<=2)return single?new int[]{0,360}:new int[]{0,180,360};
        return single?new int[]{0,272,360}:new int[]{0,180,272,360};
    }

    @Override protected ListenableFuture<TileBuilders.Tile> onTileRequest(RequestBuilders.TileRequest request) {
        float size=request.getDeviceConfiguration().getScreenWidthDp();
        if(size<=0)size=192;
        long now=System.currentTimeMillis();
        Reading[] rows=Monitor.get(this);
        int page=page(request.getCurrentState()==null?null:request.getCurrentState().getLastClickableId(),rows.length);
        int[] cuts=cuts(rows.length,page);
        Locale locale=getResources().getConfiguration().getLocales().get(0);
        boolean hour24=DateFormat.is24HourFormat(this);
        boolean demo=!Session.exists(this);
        LayoutElementBuilders.Column.Builder column=new LayoutElementBuilders.Column.Builder();
        for(int i=0;i<cuts.length-1;i++){
            int index=page*2+i;
            String description;
            ModifiersBuilders.Clickable.Builder click=new ModifiersBuilders.Clickable.Builder();
            if(rows.length>2 && i==cuts.length-2){
                description=getString(R.string.next_printers);
                click.setId("page"+((page+1)%((rows.length+1)/2)))
                        .setOnClick(new ActionBuilders.LoadAction.Builder().build());
            }else{
                description=getString(R.string.panel_open);
                if(index<rows.length){
                    Reading row=rows[index];
                    description=getString(R.string.panel_row,row.name,row.label(now,locale),row.sub(now,locale,hour24));
                    if(demo)description=getString(R.string.panel_demo_row,description);
                }
                ActionBuilders.AndroidActivity activity=new ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(getPackageName()).setClassName(WatchActivity.class.getName())
                    .addKeyToExtraMapping("printer",new ActionBuilders.AndroidIntExtra.Builder().setValue(index).build()).build();
                click.setId(key(i)).setOnClick(new ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build());
            }
            ModifiersBuilders.Modifiers mods=new ModifiersBuilders.Modifiers.Builder()
                .setClickable(click.build()).setSemantics(new ModifiersBuilders.Semantics.Builder()
                    .setContentDescription(description).build()).build();
            column.addContent(new LayoutElementBuilders.Image.Builder().setModifiers(mods)
                .setWidth(dp(size)).setHeight(dp(size*(cuts[i+1]-cuts[i])/360f)).setResourceId(key(i)).build());
        }
        return Futures.immediateFuture(new TileBuilders.Tile.Builder()
            .setResourcesVersion("page"+page+"-"+now)
            .setFreshnessIntervalMillis(60000)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(column.build())).build());
    }

    @Override protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(
            RequestBuilders.ResourcesRequest request) {
        ResourceBuilders.Resources.Builder out=new ResourceBuilders.Resources.Builder().setVersion(request.getVersion());
        Reading[] rows=Monitor.get(this);
        int page=page(request.getVersion().split("-",2)[0],rows.length);
        int[] cuts=cuts(rows.length,page);
        Bitmap face=Bitmap.createBitmap(360,360,Bitmap.Config.RGB_565);
        new Face(this,-1).page(page).paint(new Canvas(face),rows,System.currentTimeMillis(),!Session.exists(this));
        for(int i=0;i<cuts.length-1;i++){
            int height=cuts[i+1]-cuts[i];
            Bitmap half=Bitmap.createBitmap(face,0,cuts[i],360,height);
            ByteBuffer raw=ByteBuffer.allocate(half.getByteCount());
            half.copyPixelsToBuffer(raw);
            out.addIdToImageMapping(key(i),new ResourceBuilders.ImageResource.Builder()
                .setInlineResource(new ResourceBuilders.InlineImageResource.Builder()
                    .setData(raw.array()).setFormat(ResourceBuilders.IMAGE_FORMAT_RGB_565)
                    .setWidthPx(360).setHeightPx(height).build()).build());
            half.recycle();
        }
        face.recycle();
        return Futures.immediateFuture(out.build());
    }

    @Override protected void onTileEnterEvent(EventBuilders.TileEnterEvent event) {
        Monitor.main.post(() -> Monitor.refresh(this,false));
    }
}

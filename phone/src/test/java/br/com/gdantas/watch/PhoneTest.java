package br.com.gdantas.watch;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.graphics.*;
import android.content.Context;
import org.json.JSONObject;
import java.util.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.URL;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="pt-rBR-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneTest {
    ActivityController<MainActivity> ctl;
    MainActivity a;
    PhoneLink.Listener listener;
    int requests, sent;
    @Before public void start(){
        ctl=Robolectric.buildActivity(MainActivity.class);
        a=ctl.get();
        a.account=new CloudClient(this::fake);
        a.worker=Runnable::run;
        a.factory=(ctx,sink)->{
            listener=sink;
            return new MainActivity.Link(){
                public void close(){}
                public void send(String token){assertEquals("fixture-token",token);sent++;}
            };
        };
        ctl.setup();
        listener.onState(PhoneLink.State.WAITING);
        waitUI();
    }
    private HttpsURLConnection fake(URL url){
        requests++;
        return new HttpsURLConnection(url){
            public void connect(){}
            public void disconnect(){}
            public boolean usingProxy(){return false;}
            public String getCipherSuite(){return null;}
            public Certificate[] getLocalCertificates(){return null;}
            public Certificate[] getServerCertificates(){return null;}
            public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
            public int getResponseCode(){return 200;}
            public InputStream getInputStream(){
                String response=url.getPath().endsWith("/login")?"{\"accessToken\":\"fixture-token\"}":"";
                return new ByteArrayInputStream(response.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        };
    }
    private void waitUI(){shadowOf(Looper.getMainLooper()).idleFor(600,TimeUnit.MILLISECONDS);}
    private EditText field(){return a.findViewById(R.id.input);}
    private void tap(int id){assertTrue(a.findViewById(id).performClick());waitUI();}
    private void title(int expected){assertEquals(a.getString(expected),((TextView)a.findViewById(R.id.title)).getText().toString());}
    private void capture(String name)throws Exception{
        waitUI();
        capture(name,a.findViewById(android.R.id.content),780,1688);
    }
    private void capture(String name,View root,int w,int h)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        canvas.drawColor(0xff101414);
        root.draw(canvas);
        File dir=new File("build/phone-preview");
        assertTrue(dir.isDirectory()||dir.mkdirs());
        try(OutputStream out=new FileOutputStream(new File(dir,name+".png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }
    }
    @Test public void sendOnlyByExplicitTapAndFinishOnlyAfterAck()throws Exception{
        title(R.string.title_email);
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        listener.onState(PhoneLink.State.READY);
        capture("phone");
        field().setText("test@example.invalid");
        tap(R.id.primary);
        title(R.string.title_code);
        assertEquals(1,requests);
        field().setText("001234");
        tap(R.id.primary);
        title(R.string.title_confirm);
        capture("confirm");
        assertEquals(0,sent);
        assertEquals(2,requests);
        tap(R.id.primary);
        assertEquals(1,sent);
        assertNotEquals(a.getString(R.string.title_done),((TextView)a.findViewById(R.id.title)).getText().toString());
        listener.onState(PhoneLink.State.DONE);
        waitUI();
        title(R.string.title_done);
    }
    @Test public void staleSessionCannotBeSent(){
        listener.onState(PhoneLink.State.READY);
        field().setText("test@example.invalid");
        tap(R.id.secondary);
        field().setText("001234");
        tap(R.id.primary);
        title(R.string.title_confirm);
        shadowOf(Looper.getMainLooper()).idleFor(121,TimeUnit.SECONDS);
        title(R.string.title_email);
        assertEquals(0,sent);
    }
    @Test public void existingCodeWithNoWatchNeverSendsSession(){
        field().setText("test@example.invalid");
        tap(R.id.secondary);
        title(R.string.title_code);
        assertEquals(0,requests);
        field().setText("001234");
        tap(R.id.primary);
        assertEquals(1,requests);
        assertFalse(a.findViewById(R.id.primary).isEnabled());
        assertEquals(0,sent);
    }
    static class Local implements MainActivity.LocalSession{
        String saved;
        public boolean exists(Context c){return saved!=null;}
        public String read(Context c){return saved;}
        public void save(Context c,String token){saved=token;}
        public void clear(Context c){saved=null;}
    }

    private CloudClient.Printer device(String id,String model,String status)throws Exception{
        return new CloudClient.Printer(new JSONObject().put("dev_id",id)
            .put("dev_model_name",model).put("name","Private").put("print_status",status));
    }
    private Reading[] fleet(long now)throws Exception{
        CloudClient.Printer[] printers=PrinterFeed.ordered(Arrays.asList(
            device("05","Z9","IDLE"),device("04","C12","RUNNING"),device("03","C12","RUNNING"),
            device("01","N9","RUNNING"),device("02","N1","SUCCESS"),device("01","N9","RUNNING")));
        Reports.Sample first=new Reports.Sample();
        first.colors=new String[]{"#5f6688","#e9bc43","#d8e4e8","#89cca3"};
        first.activeSlot=1;
        Reports.Sample third=new Reports.Sample();
        third.progress=0;
        Map<String,Reports.Sample> reports=new HashMap<>();
        reports.put("01",first);
        reports.put("03",third);
        CloudClient.Current job=new CloudClient.Current(new JSONObject().put("progress",8)
                .put("mc_remaining_time",525),now);
        return PrinterFeed.combine(printers,reports,Collections.singletonMap("01",job),now);
    }
    @Test public void privateDashboardByExplicitChoiceAndLogout()throws Exception{
        Local local=new Local();
        a.local=local;
        field().setText("test@example.invalid");
        tap(R.id.primary);
        field().setText("001234");
        tap(R.id.primary);
        assertNull(local.saved);
        tap(R.id.use_phone);
        assertEquals("fixture-token",local.saved);
        assertEquals(0,sent);
        title(R.string.title_dashboard);
        Reading[] rows=fleet(System.currentTimeMillis());
        assertEquals(5,rows.length);
        assertEquals("P1S",rows[2].name);
        assertEquals("P1S #2",rows[3].name);
        assertEquals(R.drawable.printer_default,PrinterIcons.resource(rows[4].model));
        a.renderDashboard(rows);
        LinearLayout list=a.findViewById(R.id.printer_list);
        assertEquals(5,list.getChildCount());
        assertEquals("A2L",((TextView)list.getChildAt(0).findViewById(R.id.printer_name)).getText());
        assertEquals(8,((ProgressBar)list.getChildAt(0).findViewById(R.id.printer_progress)).getProgress());
        assertEquals(View.GONE,list.getChildAt(3).findViewById(R.id.meter).getVisibility());
        capture("fleet");
        a.renderDashboard(Arrays.copyOf(rows,2));
        capture("dashboard");
        long instant=java.time.LocalDateTime.of(2026,1,1,10,15)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        Reports.Sample preview=new Reports.Sample();
        preview.progress=68;
        preview.minutesLeft=42;
        preview.colors=rows[0].colors;
        preview.activeSlot=1;
        PrinterCard.show(list.getChildAt(0),new Reading(0,"printing",preview,instant),instant);
        PrinterCard.show(list.getChildAt(1),new Reading(1,"finished",null,instant),instant);
        capture("monitor");
        tap(R.id.sign_out);
        assertNull(local.saved);
        assertEquals(0,list.getChildCount());
        title(R.string.title_email);
    }
    @Test public void pairingHasItsOwnScreenTimerAndExplicitSend()throws Exception{
        a.local=new Local();
        field().setText("test@example.invalid");
        tap(R.id.secondary);
        field().setText("001234");
        tap(R.id.primary);
        tap(R.id.use_phone);
        a.bluetoothOff=()->true;
        tap(R.id.send_watch);
        title(R.string.bluetooth_title);
        assertEquals(View.GONE,a.findViewById(R.id.dashboard).getVisibility());
        assertEquals(a.getString(R.string.bluetooth_open),((Button)a.findViewById(R.id.send_watch)).getText());
        capture("bluetooth");
        a.bluetoothOff=()->false;
        listener.onState(PhoneLink.State.WAITING);
        waitUI();
        assertFalse(a.findViewById(R.id.send_watch).isEnabled());
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0);
        capture("search");
        String before=((TextView)a.findViewById(R.id.pair_clock)).getText().toString();
        shadowOf(Looper.getMainLooper()).idleFor(5,TimeUnit.SECONDS);
        assertNotEquals(before,((TextView)a.findViewById(R.id.pair_clock)).getText().toString());
        listener.onState(PhoneLink.State.EXPIRED);
        waitUI();
        title(R.string.pair_expired);
        capture("expired");
        tap(R.id.send_watch);
        listener.onState(PhoneLink.State.READY);
        waitUI();
        title(R.string.request_title);
        capture("request");
        assertEquals(0,sent);
        tap(R.id.send_watch);
        assertEquals(1,sent);
        listener.onState(PhoneLink.State.DONE);
        waitUI();
        title(R.string.title_done);
        capture("ack");
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)==0);
        tap(R.id.send_watch);
        title(R.string.title_dashboard);
        assertEquals(1,sent);
    }
    @Test public void savedPhoneSessionReopensWithoutEmailOrWatch() {
        Local local=new Local();
        a.local=local;
        field().setText("test@example.invalid");
        tap(R.id.secondary);
        field().setText("001234");
        tap(R.id.primary);
        tap(R.id.use_phone);
        title(R.string.title_dashboard);
        ctl.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idleFor(121,TimeUnit.SECONDS);
        ctl=Robolectric.buildActivity(MainActivity.class);
        a=ctl.get();
        a.local=local;
        a.account=new CloudClient(this::fake);
        a.factory=(ctx,sink)->{throw new AssertionError("Watch not required");};
        ctl.setup();
        waitUI();
        title(R.string.title_dashboard);
        assertEquals("fixture-token",local.saved);
        assertEquals(1,requests);
        assertEquals(0,sent);
    }
    @Test public void neverCarryAnOldEtaOverRestartOrDifferentTask()throws Exception{
        long now=System.currentTimeMillis();
        CloudClient.Printer[] devices={device("one","N1","RUNNING")};
        CloudClient.Current job=new CloudClient.Current(new JSONObject().put("progress",90)
                .put("mc_remaining_time",9).put("task_id","previous"),now-1000);
        Reports.Sample sample=new Reports.Sample();
        sample.progress=2;
        sample.progressAt=now;
        Map<String,Reports.Sample> samples=Collections.singletonMap("one",sample);
        Map<String,CloudClient.Current> jobs=Collections.singletonMap("one",job);
        Reading row=PrinterFeed.combine(devices,samples,jobs,now)[0];
        assertEquals(2,row.progress.intValue());
        assertNull(row.minutes);
        sample.progress=null;
        sample.taskId="next";
        row=PrinterFeed.combine(devices,samples,jobs,now)[0];
        assertNull(row.progress);
        assertNull(row.minutes);
        assertTrue(PrinterFeed.partial(new Reading[]{row}));
    }
    @Test public void launcherFeaturesSelectWidgetShortcutOrManual(){
        android.appwidget.AppWidgetManager widgets=android.appwidget.AppWidgetManager.getInstance(a);
        android.content.pm.ShortcutManager shortcuts=a.getSystemService(android.content.pm.ShortcutManager.class);
        shadowOf(widgets).setRequestPinAppWidgetSupported(true);
        shadowOf(shortcuts).setIsRequestPinShortcutSupported(true);
        assertEquals(R.string.phone_add_widget,PhoneWidget.actionLabel(a));
        PhoneWidget.pin(a);
        assertTrue(shortcuts.getPinnedShortcuts().isEmpty());
        shadowOf(widgets).setRequestPinAppWidgetSupported(false);
        assertEquals(R.string.phone_add_shortcut,PhoneWidget.actionLabel(a));
        PhoneWidget.pin(a);
        assertEquals("printers",shortcuts.getPinnedShortcuts().get(0).getId());
        shadowOf(shortcuts).setIsRequestPinShortcutSupported(false);
        assertEquals(R.string.phone_add_manual,PhoneWidget.actionLabel(a));
        PhoneWidget.pin(a);
        assertEquals(a.getString(R.string.widget_pin_help),org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }
    @Test public void compactRowsOnlyForPinnedDashboard()throws Exception{
        long now=System.currentTimeMillis();
        Reading[] rows=fleet(now);
        android.content.pm.ShortcutManager shortcuts=a.getSystemService(android.content.pm.ShortcutManager.class);
        shadowOf(shortcuts).setIsRequestPinShortcutSupported(true);
        shadowOf(android.appwidget.AppWidgetManager.getInstance(a)).setRequestPinAppWidgetSupported(false);
        shadowOf(shortcuts).setMaxShortcutCountPerActivity(4);
        android.content.SharedPreferences prefs=a.getSharedPreferences("watch",Context.MODE_PRIVATE);
        prefs.edit().putString("ciphertext","fixture").apply();
        LauncherRows.update(a,rows,false);
        assertTrue(shortcuts.getDynamicShortcuts().isEmpty());
        PhoneWidget.pin(a);
        LauncherRows.update(a,rows,false);
        assertEquals(2,shortcuts.getDynamicShortcuts().size());
        assertEquals("A2L · 8%",LauncherRows.label(rows[0],now));
        assertEquals("A1 mini · ✓",LauncherRows.label(rows[1],now));
        assertEquals("P1S · 0%",LauncherRows.label(rows[2],now));
        assertEquals("P1S #2 · …",LauncherRows.label(rows[3],now));
        assertEquals("3D · —",LauncherRows.label(rows[4],now));
        assertEquals("A2L · —",LauncherRows.label(rows[0],now+300000));
        prefs.edit().clear().apply();
        LauncherRows.update(a,rows,false);
        assertTrue(shortcuts.getDynamicShortcuts().isEmpty());
    }
    @Test public void androidWidgetShowsEndEvenBeforePercentage()throws Exception{
        long now=System.currentTimeMillis();
        Reports.Sample sample=new Reports.Sample();
        sample.minutesLeft=497;
        Reading first=new Reading(0,"printing",sample,now);
        View panel=widget(new Reading[]{first},now,0);
        assertEquals(View.GONE,panel.findViewById(R.id.widget_a2l_bar).getVisibility());
        assertTrue(((TextView)panel.findViewById(R.id.widget_a2l_time)).getText().toString().startsWith("Fim "));
        capture("partial",panel,500,220);
    }
    private View widget(Reading[] rows,long now,int page){
        return PhoneWidget.views(a,rows,false,false,now,page,123).apply(a,new FrameLayout(a));
    }
    @Test public void widgetPaginatesUnknownDuplicateAndZero()throws Exception{
        long now=System.currentTimeMillis();
        Reading[] rows=fleet(now);
        View panel=widget(rows,now,0);
        assertEquals(View.VISIBLE,panel.findViewById(R.id.widget_next).getVisibility());
        assertEquals(8,((ProgressBar)panel.findViewById(R.id.widget_a2l_bar)).getProgress());
        capture("widget",panel,680,300);
        panel=widget(rows,now,1);
        assertEquals("P1S #2",((TextView)panel.findViewById(R.id.widget_mini_name)).getText());
        assertEquals(View.VISIBLE,panel.findViewById(R.id.widget_a2l_bar).getVisibility());
        assertEquals(View.GONE,panel.findViewById(R.id.widget_mini_bar).getVisibility());
        panel=widget(rows,now,2);
        assertEquals(View.GONE,panel.findViewById(R.id.widget_mini_row).getVisibility());
        assertEquals("Z9",((TextView)panel.findViewById(R.id.widget_a2l_name)).getText());
        panel=widget(rows,now+300000,0);
        assertEquals(View.GONE,panel.findViewById(R.id.widget_a2l_bar).getVisibility());
        panel=widget(null,now,0);
        assertEquals(a.getString(R.string.widget_sign_in),((TextView)panel.findViewById(R.id.widget_read)).getText());
    }
}

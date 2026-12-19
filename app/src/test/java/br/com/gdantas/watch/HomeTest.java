package br.com.gdantas.watch;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.job.JobScheduler;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.URL;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.HttpsURLConnection;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.simulator.Simulator;

/** Real Android views with in-memory HTTPS replies, no real sign-in or paired phone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "pt-rBR-w180dp-h180dp-round-watch-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeTest {
    private WatchActivity activity;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile String reply = "";

    private HttpsURLConnection fake(URL url) {
        requests.incrementAndGet();
        return new HttpsURLConnection(url) {
            public void connect() {}
            public void disconnect() {}
            public boolean usingProxy() {return false;}
            public String getCipherSuite() {return null;}
            public Certificate[] getLocalCertificates(){return null;}
            public Certificate[] getServerCertificates(){return null;}
            public OutputStream getOutputStream(){return new ByteArrayOutputStream();}
            public int getResponseCode(){return url.getPath().endsWith("/login") ? 401 : 200;}
            public InputStream getInputStream(){return new ByteArrayInputStream(reply.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        };
    }

    @Before public void setup(){
        activity = Robolectric.setupActivity(WatchActivity.class);
        activity.account = new CloudClient(this::fake);
        assertTrue(activity.getResources().getConfiguration().isScreenRound());
    }

    private View find(View root, String label) {
        if(label == null && root instanceof EditText) return root;
        if(root instanceof TextView && ((TextView)root).getText().toString().equals(label))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View result=find(group.getChildAt(i),label);
                if(result!=null)return result;
            }
        }
        return null;
    }
    private View view(String name){
        View v=find(activity.findViewById(android.R.id.content),name);
        assertNotNull(name,v);
        return v;
    }
    private void tap(String label){assertTrue(view(label).performClick());}
    private EditText input(){return (EditText)view(null);}
    private void settle() throws Exception {
        Monitor.worker.submit(()->{}).get(3,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idleFor(500,TimeUnit.MILLISECONDS);
    }
    private void capture(String key)throws Exception{
        settle();
        View root=activity.findViewById(android.R.id.content);
        int size=activity.getResources().getDisplayMetrics().widthPixels;
        int spec=View.MeasureSpec.makeMeasureSpec(size,View.MeasureSpec.EXACTLY);
        root.measure(spec,spec);
        root.layout(0,0,size,size);
        Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        Path circle = new Path();
        circle.addCircle(size/2f,size/2f,size/2f,Path.Direction.CW);
        canvas.clipPath(circle);
        root.draw(canvas);
        save(key,b);
    }
    private void save(String key,Bitmap b)throws IOException{
        File dir=new File("build/watch-preview");
        assertTrue(dir.isDirectory()||dir.mkdirs());
        try(OutputStream out=new FileOutputStream(new File(dir,key+".png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }
    }
    private Bitmap dial(Reading[] rows,int page,long now){
        Bitmap b=Bitmap.createBitmap(360,360,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        Path circle=new Path();
        circle.addCircle(180,180,180,Path.Direction.CW);
        canvas.clipPath(circle);
        new Face(activity).page(page).paint(canvas,rows,now,false);
        return b;
    }
    @Test public void pagedDialWithPrintingTwinsAndUnknownModel()throws IOException{
        long now=java.time.LocalDateTime.of(2026,1,1,10,15)
                .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        Reports.Sample s=new Reports.Sample();
        s.progress=8;
        s.minutesLeft=525;
        Reading[] rows={
            new Reading(0,"printing",s,now),
            new Reading(1,"finished",null,now),
            new Reading("P1S","P1S","test2","idle",null,now),
            new Reading("P1S","P1S #2","test3","paused",null,now),
            new Reading("Z9","Z9","test4","offline",null,now)
        };
        java.util.Locale locale=activity.getResources().getConfiguration().getLocales().get(0);
        assertEquals("Em curso",rows[0].label(now,locale));
        assertTrue(rows[0].sub(now,locale,true).startsWith("Fim "));
        assertEquals("Pronta",rows[1].label(now,locale));
        assertNull(rows[1].progress);
        s.progress=68;
        s.minutesLeft=42;
        s.colors=new String[]{"#5f6688","#e9bc43","#d8e4e8","#89cca3"};
        s.activeSlot=1;
        Reading[] demo={new Reading(0,"printing",s,now),rows[1]};
        save("monitor",dial(demo,0,now));
        for(boolean round:new boolean[]{false,true}){
            Bitmap preview=Bitmap.createBitmap(540,540,Bitmap.Config.ARGB_8888);
            Canvas surface=new Canvas(preview);
            if(round){
                Path outline=new Path();
                outline.addCircle(270,270,270,Path.Direction.CW);
                surface.clipPath(outline);
            }
            // Face.paint draws in a 360-unit coordinate system.
            surface.scale(preview.getWidth()/360f,preview.getHeight()/360f);
            new Face(activity).paint(surface,demo,now,false);
            assertEquals("The first print bar must cross the center",0xff13d271,preview.getPixel(270,222));
            save(round?"tile-round":"tile",preview);
        }
        String[] names={"printing","twins","fallback"};
        for(int page=0;page<names.length;page++){
            int index=PrinterTile.page("page"+page,rows.length);
            assertEquals(page,index);
            Bitmap screen=dial(rows,index,now);
            save(names[page],screen);
            // The dial body must match just this pair (or the final single printer).
            Reading[] pair=java.util.Arrays.copyOfRange(rows,page*2,Math.min(rows.length,page*2+2));
            Bitmap isolated=dial(pair,0,now);
            assertTrue(names[page],Bitmap.createBitmap(screen,0,64,360,208)
                    .sameAs(Bitmap.createBitmap(isolated,0,64,360,208)));
            if(page==0){
                assertNotEquals(screen.getPixel(130,148),screen.getPixel(200,148));
                assertEquals(screen.getPixel(130,260),screen.getPixel(120,260));
            }
        }
        assertEquals(0,requests.get());
    }
    @Test public void tilePagesWrapAndIgnoreInvalidIds(){
        assertEquals(0,PrinterTile.page(null,0));
        assertEquals(0,PrinterTile.page("page1",2));
        assertEquals(1,PrinterTile.page("page1",3));
        assertEquals(0,PrinterTile.page("page3",5));
        assertEquals(0,PrinterTile.page("printer3",5));
        assertEquals(0,PrinterTile.page("page-1",5));
        assertEquals(0,PrinterTile.page("page99999999999",5));
    }
    private void checkIcon(String model,int expected){
        assertEquals(model,expected,PrinterIcons.resource(model));
        Bitmap icon=PrinterIcons.bitmap(activity,model);
        assertEquals(150,icon.getWidth());
        assertEquals(150,icon.getHeight());
        assertFalse(model,icon.sameAs(Bitmap.createBitmap(150,150,Bitmap.Config.ARGB_8888)));
    }
    @Test public void catalog()throws Exception{
        String[] codes={"N1","N2S","N9","C11","C12","N7","BL-P001","BL-P002","C13","N6",
                        "O1D","O1E","O1S","O1C","O1C2","Z9"};
        Bitmap b=Bitmap.createBitmap(960,908,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        canvas.drawColor(0xff101414);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextAlign(Paint.Align.CENTER);
        for(int i=0;i<codes.length;i++){
            int x=120+(i%4)*240,y=12+(i/4)*224;
            String model=Reading.modelOf(codes[i],"Alias");
            if(i<15)assertNotEquals(R.drawable.printer_default,PrinterIcons.resource(model));
            canvas.drawBitmap(PrinterIcons.bitmap(activity,model),x-75,y,p);
            p.setColor(Color.WHITE);p.setTextSize(24);
            canvas.drawText(i<15?model:"Genérica",x,y+176,p);
            p.setColor(0xff83cda8);p.setTextSize(17);
            canvas.drawText(codes[i],x,y+199,p);
        }
        File dir=new File("build/watch-preview");
        assertTrue(dir.isDirectory()||dir.mkdirs());
        try(OutputStream out=new FileOutputStream(new File(dir,"catalog.png"))){
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }
    }
    @Test public void supportedPrinterIconsAndFallbackRender(){
        checkIcon("A2L",R.drawable.a2l);
        checkIcon("A1 mini",R.drawable.mini);
        checkIcon("A1",R.drawable.printer_a1);
        checkIcon("P1P",R.drawable.printer_p1p);
        checkIcon("P1S",R.drawable.printer_p1s);
        checkIcon("P2S",R.drawable.printer_p2s);
        for(String model:new String[]{"X1","X1C","X1 Carbon","X1E"})checkIcon(model,R.drawable.printer_x1);
        checkIcon("H2D",R.drawable.printer_h2d);
        checkIcon("H2S",R.drawable.printer_h2s);
        checkIcon("H2C",R.drawable.printer_h2c);
        checkIcon("N9",R.drawable.a2l);
        checkIcon("N1",R.drawable.mini);
        checkIcon("N6",R.drawable.printer_x2d);
        checkIcon("O1E",R.drawable.printer_h2d);
        checkIcon("Z9",R.drawable.printer_default);
        checkIcon(null,R.drawable.printer_default);
    }
    @Test public void homeFirstAndDemoByChoice()throws Exception{
        capture("home");
        view("Entrar com Bambu");
        tap("Ver demonstração");
        capture("demo");
        FrameLayout panel=(FrameLayout)((ViewGroup)activity.findViewById(android.R.id.content)).getChildAt(0);
        assertTrue(panel.getChildAt(0) instanceof Face);
        assertTrue(panel.getChildAt(0).getContentDescription().toString().contains("Demonstração"));
        activity.onBackPressed();
        view("Entrar com Bambu");
        assertEquals(0,requests.get());
    }
    @Test public void pairedMethodShowsReadyAndClosesOnBack()throws Exception{
        LinkTest.Wire watch=new LinkTest.Wire("watch"), phone=new LinkTest.Wire("phone");
        watch.peer=phone;
        phone.peer=watch;
        PhoneLink source=PhoneLink.phone(phone,new LinkTest.Listener());
        activity.transport=watch;
        tap("Entrar com Bambu");
        capture("methods");
        tap("Entrar pelo celular");
        LinkTest.idle();
        view(activity.getString(R.string.phone_ready));
        capture("paired");
        activity.onBackPressed();
        assertTrue(watch.closed);
        view("Usar o relógio");
        source.close();
    }
    @Test public void deliveredEmailEmptyReply()throws Exception{
        tap("Entrar com Bambu");
        tap("Usar o relógio");
        capture("email");
        int[] point=new int[2];
        View existing=view("Já tenho o código");
        existing.getLocationOnScreen(point);
        assertTrue(point[1]+existing.getHeight()/2 < activity.getResources().getDisplayMetrics().heightPixels);
        input().setText("test@example.invalid");
        tap("Enviar código");
        settle();
        view("Código do e-mail");
        capture("code");
        assertEquals(1,requests.get());
        input().setText("001234");
        tap("Entrar");
        settle();
        view(activity.getString(R.string.cloud_unauthorized));
        assertEquals(2,requests.get());
        assertEquals("",input().getText().toString());
        assertFalse(Session.exists(activity));
    }
    @Test public void malformedAckCanEnterCodeWithoutResending()throws Exception{
        reply="<html>not a receipt</html>";
        tap("Entrar com Bambu");
        tap("Usar o relógio");
        input().setText("test@example.invalid");
        tap("Enviar código");
        settle();
        view(activity.getString(R.string.cloud_unconfirmed,activity.getString(R.string.existing_code)));
        tap("Já tenho o código");
        view("Código do e-mail");
        assertEquals(1,requests.get());
    }
    @Test @Config(qualifiers="en-rUS-w198dp-h198dp-round-watch-xhdpi")
    public void englishHomeAndLocalValidation()throws Exception{
        capture("home-en");
        tap("Sign in with Bambu");
        tap("Use watch");
        tap("I have a code");
        view("Check your email address.");
        input().setText("test@example.invalid");
        tap("I have a code");
        view("Email code");
        assertEquals(0,requests.get());
    }
    @Test public void jobsAndVibrationOnlyForTrackedPrints() throws Exception {
        Context c=activity;
        String[] permissions=c.getPackageManager().getPackageInfo(c.getPackageName(),
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
        assertTrue(java.util.Arrays.asList(permissions).contains(android.Manifest.permission.ACCESS_NETWORK_STATE));
        assertTrue(java.util.Arrays.asList(permissions).contains(android.Manifest.permission.VIBRATE));
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        long time=System.currentTimeMillis();
        Reading[] printing={new Reading(0,"printing",null,time)};
        PrintAlerts.observe(c,printing);
        AlertJob.sync(c);
        assertNull(scheduler.getPendingJob(AlertJob.ID));
        c.getSharedPreferences("watch",Context.MODE_PRIVATE).edit().putString("ciphertext","fixture").apply();
        PrintAlerts.observe(c,printing);
        AlertJob.sync(c);
        assertNotNull(scheduler.getPendingJob(AlertJob.ID));
        Vibrator vibrator=c.getSystemService(Vibrator.class);
        assertFalse(shadowOf(vibrator).isVibrating());
        PrintAlerts.observe(c,new Reading[]{new Reading(0,"finished",null,time)});
        AlertJob.sync(c);
        assertTrue(shadowOf(vibrator).isVibrating());
        assertNull(scheduler.getPendingJob(AlertJob.ID));
        vibrator.cancel();
        PrintAlerts.observe(c,new Reading[]{new Reading(0,"finished",null,time)});
        assertFalse(shadowOf(vibrator).isVibrating());
        c.getSharedPreferences("watch",Context.MODE_PRIVATE).edit().clear().apply();
    }
    @Test public void alertsDisabledAndReEnabled(){
        Context c=activity;
        c.getSharedPreferences("watch",Context.MODE_PRIVATE).edit().putString("ciphertext","fixture").apply();
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        PrintAlerts.observe(c,new Reading[]{new Reading(0,"printing",null,System.currentTimeMillis())});
        PrintAlerts.setEnabled(c,false);
        AlertJob.sync(c);
        assertNull(jobs.getPendingJob(AlertJob.ID));
        PrintAlerts.observe(c,new Reading[]{new Reading(0,"paused",null,System.currentTimeMillis())});
        assertFalse(shadowOf(c.getSystemService(Vibrator.class)).isVibrating());
        PrintAlerts.setEnabled(c,true);
        AlertJob.sync(c);
        assertNotNull(jobs.getPendingJob(AlertJob.ID));
        PrintAlerts.reset(c);
        AlertJob.sync(c);
        assertNull(jobs.getPendingJob(AlertJob.ID));
        c.getSharedPreferences("watch",Context.MODE_PRIVATE).edit().clear().apply();
    }
    @Test public void phoneLocaleRespectsWatchOverride(){
        android.app.LocaleManager manager=activity.getSystemService(android.app.LocaleManager.class);
        activity.adoptLanguage("en");
        assertEquals("en",manager.getApplicationLocales().get(0).getLanguage());
        activity.adoptLanguage("pt");
        assertEquals("en",manager.getApplicationLocales().get(0).getLanguage());
    }
    @Test public void interactivePreview()throws Exception{
        Assume.assumeTrue(Boolean.getBoolean("watch.preview"));
        new Simulator().start();
    }
}

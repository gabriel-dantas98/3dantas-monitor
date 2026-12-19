package br.com.gdantas.watch;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.animation.ValueAnimator;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.IOException;

public final class WatchActivity extends Activity {
    private static final int HOME=4, METHODS=5, PHONE=6;
    private int page;
    private PhoneLink link;
    PhoneLink.Transport transport;
    private int screen = -1; // -1 summary, 0/1 detail, 2 menu, 3 sign in
    private int returnTo=HOME;
    CloudClient account=CloudClient.LIVE;
    private final Runnable listener = this::render;
    private final Runnable tick = new Runnable() {
        public void run() {
            if (screen < 2) {
                render();
                Monitor.refresh(WatchActivity.this,false);
            }
            Monitor.main.postDelayed(this,60000);
        }
    };
    private int dp(int n){return Math.round(n * getResources().getDisplayMetrics().density);}
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        int i = getIntent().getIntExtra("printer",-1);
        if(Session.exists(this)){
            if(i>=0 && i<Monitor.get(this).length){page=i/2;screen=i%2;}
            else screen=-1;
        }else screen=HOME;
        render();
    }
    @Override protected void onResume() {
        super.onResume();
        Monitor.changed = listener;
        tick.run();
    }
    @Override protected void onPause() {
        Monitor.main.removeCallbacks(tick);
        if (Monitor.changed==listener) Monitor.changed=null;
        super.onPause();
    }
    @Override protected void onStop(){
        if(screen==PHONE)go(Session.exists(this)?-1:METHODS);
        super.onStop();
    }
    @Override public void onBackPressed(){
        if(screen==HOME || (screen==-1 && Session.exists(this))) super.onBackPressed();
        else go(screen==3 ? returnTo : screen==PHONE ? METHODS : screen==METHODS || screen==-1 ? HOME : -1);
    }
    private void go(int page){
        if(screen==PHONE){
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if(link!=null){link.close();link=null;}
        }
        screen=page;
        render();
        if(page<2)enter(((ViewGroup)findViewById(android.R.id.content)).getChildAt(0),0,0);
    }
    private void render() {
        if(screen==3)return;
        if(screen==HOME){home();return;}
        if(screen==METHODS){methods();return;}
        if(screen==PHONE)return;
        if(screen==2){menu();return;}
        Reading[] rows=Monitor.get(this);
        int pages=Math.max(1,(rows.length+1)/2);
        if(page>=pages)page=0;
        int start=2*page;
        if(screen>=0 && start+screen>=rows.length)screen=-1;
        Face face=new Face(this,screen<0?-1:start+screen).page(page);
        long now=System.currentTimeMillis();
        String desc=Session.exists(this)?"":getString(R.string.demo_label)+". ";
        for(int i=start;i<Math.min(start+2,rows.length);i++) if(screen<0||screen==i-start)
            desc+=rows[i].name+", "+rows[i].label(now,getResources().getConfiguration().getLocales().get(0))+". ";
        face.setContentDescription(desc+getString(screen<0?R.string.options_hint:R.string.back_hint));
        face.setOnClickListener(v->go(screen<0?2:-1));
        face.setOnTouchListener(new View.OnTouchListener() {
            float start;
            @Override public boolean onTouch(View view,MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){start=e.getY();return true;}
                if(e.getAction()==MotionEvent.ACTION_UP) {
                    float y=e.getY()/view.getHeight();
                    if(screen<0 && pages>1 && (y<.19 || Math.abs(start-e.getY())>dp(32))){
                        int step=e.getY()-start>dp(32)?-1:1;
                        page=Math.floorMod(page+step,pages);go(-1);
                    }else if(screen<0 && rows.length>0 && Math.abs(start-e.getY())<dp(16) && y<.78)
                        go(rows.length-2*page==1 || y<.5?0:1);
                    else view.performClick();
                }
                return true;
            }
        });
        FrameLayout frame=new FrameLayout(this);
        frame.addView(face);
        setContentView(frame);
    }
    private void enter(View v,int delay,int dx){
        if(!ValueAnimator.areAnimatorsEnabled())return;
        v.setAlpha(0f);
        v.setTranslationX(dp(dx));
        v.setTranslationY(dx==0?dp(5):0);
        v.animate().alpha(1f).translationX(0).translationY(0).setStartDelay(delay)
            .setDuration(195).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    private void home(){
        LinearLayout box=column();
        box.setPadding(dp(19),dp(15),dp(19),dp(12));
        ((ScrollView)box.getParent()).setVerticalScrollBarEnabled(false);
        LinearLayout printers=new LinearLayout(this);
        printers.setGravity(Gravity.CENTER);
        box.addView(printers,-1,dp(39));
        for(int i=0;i<2;i++){
            ImageView printer=new ImageView(this);
            printer.setImageResource(i==0?R.drawable.a2l:R.drawable.mini);
            printers.addView(printer,dp(40),dp(39));
            enter(printer,i*45,i==0?-7:7);
        }
        TextView brand=text(box,getString(R.string.brand));
        brand.setPadding(0,0,0,dp(6));
        brand.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        brand.setTextSize(18);
        Button sign=button(box,getString(R.string.signin),()->go(METHODS));
        pill(sign,true);
        Button demo=button(box,getString(R.string.demo),()->go(-1));
        pill(demo,false);
        enter(sign,65,0);
        enter(demo,105,0);
    }
    private void methods(){
        LinearLayout box=column();
        box.setPadding(dp(18),dp(29),dp(18),dp(20));
        text(box,getString(R.string.global_account)).setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        pill(button(box,getString(R.string.by_phone),this::viaPhone),true);
        pill(button(box,getString(R.string.by_watch),()->login(null)),false);
    }
    void adoptLanguage(String language){
        if(android.os.Build.VERSION.SDK_INT<33 || language==null)return;
        android.app.LocaleManager manager=getSystemService(android.app.LocaleManager.class);
        if(manager==null || !manager.getApplicationLocales().isEmpty())return;
        if(language.equals(getResources().getConfiguration().getLocales().get(0).getLanguage()))return;
        manager.setApplicationLocales(android.os.LocaleList.forLanguageTags(language.equals("pt")?"pt-BR":"en"));
    }
    private void viaPhone(){
        screen=PHONE;
        LinearLayout box=column();
        box.setPadding(dp(23),dp(22),dp(23),dp(32));
        TextView status=text(box,getString(R.string.phone_wait));
        Button leave=button(box,getString(R.string.cancel),()->go(Session.exists(this)?-1:METHODS));
        pill(leave,false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PhoneLink.Listener callbacks=new PhoneLink.Listener(){
            private String phoneLanguage;
            @Override public void onState(PhoneLink.State state){
                if(screen!=PHONE || !status.isAttachedToWindow())return;
                int message=R.string.phone_wait;
                switch(state){
                    case READY: message=R.string.phone_ready;break;
                    case SAVING: case SENDING: message=R.string.pending;break;
                    case DONE:
                        if(Session.exists(WatchActivity.this)){
                            go(-1);Monitor.refresh(WatchActivity.this,false);
                            adoptLanguage(phoneLanguage);
                        }else go(METHODS);
                        return;
                    case EXPIRED: case ERROR: case AMBIGUOUS:
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        if(Session.exists(WatchActivity.this)){
                            go(-1);Monitor.refresh(WatchActivity.this,false);return;
                        }
                        leave.setText(R.string.back);
                        message=state==PhoneLink.State.EXPIRED?R.string.phone_timeout:
                            state==PhoneLink.State.AMBIGUOUS?R.string.phone_many:R.string.phone_error;
                        break;
                    default: break;
                }
                status.setText(message);
            }
            @Override public void onToken(String token,String language){
                if(screen!=PHONE || link==null || isFinishing() || isDestroyed())return;
                phoneLanguage=language;
                try{
                    Session.save(WatchActivity.this,token);
                }catch(Exception error){
                    Session.clear(WatchActivity.this);
                    link.saved(false);
                    status.setText(R.string.session_error);
                    return;
                }
                Monitor.reset(WatchActivity.this);
                link.saved(true);
            }
        };
        link=transport==null?PhoneLink.watch(this,callbacks):PhoneLink.watch(transport,callbacks);
    }
    private void pill(Button button,boolean primary){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(primary?0xff13d271:0xff121415);
        bg.setCornerRadius(dp(32));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44ffffff),bg,null));
        button.setTextColor(primary?0xff071b11:0xff85ccff);
        button.setTextSize(primary?13:12);
        button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        button.setMinHeight(dp(42));
        button.setMinimumHeight(dp(42));
        button.setPadding(dp(4),dp(4),dp(4),dp(4));
    }
    private LinearLayout column(){
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xff121415);
        LinearLayout content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(24),dp(33),dp(24),dp(40));
        scroll.addView(content);
        setContentView(scroll);
        if(screen!=HOME)enter(content,0,0);
        return content;
    }
    private TextView text(LinearLayout box,String s){
        TextView t=new TextView(this);
        t.setText(s); t.setGravity(Gravity.CENTER);
        t.setTextColor(Color.WHITE); t.setTextSize(14);
        t.setPadding(0,dp(4),0,dp(6));
        box.addView(t,-1,-2);
        return t;
    }
    private Button button(LinearLayout box,String s,Runnable cmd){
        Button b=new Button(this);
        b.setText(s);b.setTextSize(14);b.setAllCaps(false);
        b.setOnClickListener(v->cmd.run());
        box.addView(b,-1,-2);
        return b;
    }
    private void menu(){
        LinearLayout box=column();
        if(Session.exists(this)){
            text(box, Monitor.loading?getString(R.string.loading):Monitor.message.isEmpty()?
                getString(R.string.sync):Monitor.message);
            button(box,getString(R.string.refresh),()->{go(-1);Monitor.refresh(this,true);});
            button(box,getString(PrintAlerts.enabled(this)?R.string.alerts_on:R.string.alerts_off),()->{
                PrintAlerts.setEnabled(this,!PrintAlerts.enabled(this));
                AlertJob.sync(this);menu();
            });
            text(box,getString(R.string.alerts_hint));
            button(box,getString(R.string.logout),()->{
                Session.clear(this);
                Monitor.reset(this);
                go(HOME);
            });
        } else {
            text(box,getString(R.string.demo_label));
            button(box,getString(R.string.signin),()->go(METHODS));
            text(box,getString(R.string.tile_help));
        }
        button(box,getString(R.string.back),()->go(-1));
    }
    private void login(String email){
        if(screen!=3)returnTo=screen;
        screen=3;
        boolean verify=email!=null;
        LinearLayout box=column();
        box.setPadding(dp(24),dp(16),dp(24),dp(35));
        TextView heading=text(box,getString(verify?R.string.email_code:R.string.global_account));
        heading.setPadding(0,dp(2),0,0);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        EditText input=new EditText(this);
        input.setInputType(verify?InputType.TYPE_CLASS_NUMBER:
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        if (verify) {
            input.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        }
        input.setSingleLine(true);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setHint(verify?R.string.code_hint:R.string.email_hint);
        input.setTextSize(14);
        input.setMinHeight(dp(42));
        input.setGravity(Gravity.CENTER);
        box.addView(input,-1,-2);
        TextView notice=text(box,"");
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        notice.setVisibility(View.GONE);
        Button submit=new Button(this);
        submit.setAllCaps(false);
        submit.setText(verify?R.string.verify:R.string.send);
        pill(submit,true);
        Button existing = verify?null:new Button(this);
        submit.setOnClickListener(v->{
            String value=input.getText().toString().trim();
            if(verify) input.setText("");
            input.setEnabled(false);
            if(existing!=null)existing.setEnabled(false);
            submit.setEnabled(false);
            notice.setVisibility(View.VISIBLE);
            notice.setText(R.string.pending);
            Monitor.worker.execute(()->{
                try {
                    if(!verify) account.requestCode(value);
                    String token=verify?account.login(email,value):null;
                    Monitor.main.post(()->{
                        if(isDestroyed()||isFinishing()||screen!=3||!submit.isAttachedToWindow())return;
                        if(!verify){login(value);return;}
                        try{
                            Session.save(this,token);
                            Monitor.reset(this);go(-1);Monitor.refresh(this,false);
                        }catch(Exception e){
                            Session.clear(this);notice.setText(R.string.session_error);
                            input.setEnabled(true);submit.setEnabled(true);
                        }
                    });
                } catch(Exception e){
                    String error=e instanceof CloudClient.Failure ? CloudMessages.text(this,(CloudClient.Failure)e) :
                        getString(e instanceof IOException && verify && !value.matches("[0-9]{6}") ?
                        R.string.code_error : R.string.network_error);
                    Monitor.main.post(()->{
                        if(!submit.isAttachedToWindow())return;
                        notice.setText(error);
                        input.setEnabled(true);
                        if(existing!=null)existing.setEnabled(true);
                        submit.setEnabled(true);
                    });
                }
            });
        });
        box.addView(submit,-1,-2);
        if(existing!=null){
            existing.setText(R.string.existing_code);
            pill(existing,false);
            existing.setAllCaps(false);
            existing.setOnClickListener(v->{
                try{
                    login(CloudClient.email(input.getText().toString()));
                }catch(IOException e){
                    notice.setVisibility(View.VISIBLE);
                    notice.setText(R.string.invalid_email);
                }
            });
            box.addView(existing,-1,-2);
            TextView info=text(box,getString(R.string.account_info));
            info.setPadding(0,dp(18),0,dp(6));
        }
        Button cancel=button(box,getString(R.string.cancel),()->go(returnTo));
        pill(cancel,false);
    }
}

package br.com.gdantas.watch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Watch transfer and local encrypted sign-in are independent, explicit choices. */
public final class MainActivity extends Activity {
    interface LocalSession {
        boolean exists(Context c);
        String read(Context c) throws Exception;
        void save(Context c, String token) throws Exception;
        void clear(Context c);
    }
    LocalSession local = new LocalSession() {
        public boolean exists(Context c) { return Session.exists(c); }
        public String read(Context c) throws Exception { return Session.read(c); }
        public void save(Context c, String token) throws Exception { Session.save(c, token); }
        public void clear(Context c) { Session.clear(c); }
    };
    interface Link {
        void send(String token);
        void close();
    }
    interface LinkFactory {
        Link open(Context context, PhoneLink.Listener listener);
    }
    LinkFactory factory = (context, listener) -> {
        PhoneLink phone = PhoneLink.phone(context, listener);
        return new Link() {
            @Override public void send(String token) {
                phone.send(token,context.getResources().getConfiguration().getLocales().get(0).getLanguage());
            }
            @Override public void close() { phone.close(); }
        };
    };
    CloudClient account = CloudClient.LIVE;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    Executor worker = pool;

    private enum Page { EMAIL, CODE, CONFIRM, DONE, DASHBOARD, PAIR }
    private Page page = Page.EMAIL;
    private PhoneLink.State state = PhoneLink.State.WAITING;
    private Link link;
    private int generation;
    private boolean busy;
    private String email, token;
    private long deadline, searchDeadline;
    private boolean visible;
    private final Runnable pairTick = this::updatePair;
    java.util.function.BooleanSupplier bluetoothOff = () -> {
        try {
            android.bluetooth.BluetoothManager manager = getSystemService(android.bluetooth.BluetoothManager.class);
            android.bluetooth.BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            return adapter != null && !adapter.isEnabled();
        } catch (SecurityException unavailable) { return false; }
    };
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::discardExpired;

    private TextView title, intro, label, notice, status, step;
    private Button primary, secondary, retry, usePhone, refresh, sendWatch, signOut;
    private final Runnable changed = this::renderDashboard;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (page != Page.DASHBOARD) return;
            renderDashboard();
            PhoneMonitor.refresh(MainActivity.this, false);
            main.postDelayed(this, 30000);
        }
    };
    private EditText input;
    private ScrollView scroll;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setDecorFitsSystemWindows(false);
        setContentView(R.layout.phone);
        scroll = findViewById(R.id.scroll);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        View content = findViewById(R.id.content);
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float scale = getResources().getDisplayMetrics().density;
            int pad = Math.max(Math.round(24 * scale), (r - l - Math.round(460 * scale)) / 2);
            if (v.getPaddingLeft() != pad) v.setPadding(pad, v.getPaddingTop(), pad, v.getPaddingBottom());
        });
        input = findViewById(R.id.input);
        title = findViewById(R.id.title);
        intro = findViewById(R.id.intro);
        label = findViewById(R.id.label);
        notice = findViewById(R.id.notice);
        status = findViewById(R.id.link_status);
        step = findViewById(R.id.step);
        primary = findViewById(R.id.primary);
        secondary = findViewById(R.id.secondary);
        retry = findViewById(R.id.retry);
        usePhone = findViewById(R.id.use_phone);
        refresh = findViewById(R.id.refresh);
        sendWatch = findViewById(R.id.send_watch);
        signOut = findViewById(R.id.sign_out);
        usePhone.setOnClickListener(v -> saveLocal());
        refresh.setOnClickListener(v -> PhoneMonitor.refresh(this, true));
        Button pin = findViewById(R.id.add_widget);
        pin.setText(PhoneWidget.actionLabel(this));
        pin.setOnClickListener(v -> PhoneWidget.pin(this));
        sendWatch.setOnClickListener(v -> {
            if (page == Page.DASHBOARD) {
                boolean ready = state == PhoneLink.State.READY && link != null;
                show(Page.PAIR);
                if (!ready) connect();
            } else if (page == Page.PAIR) {
                if (state == PhoneLink.State.DONE) leavePair();
                else if (state != PhoneLink.State.READY && bluetoothOff.getAsBoolean()) {
                    try {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                    } catch (android.content.ActivityNotFoundException unavailable) { onState(PhoneLink.State.ERROR); }
                } else sendSaved();
            }
        });
        findViewById(R.id.leave_pair).setOnClickListener(v -> leavePair());
        signOut.setOnClickListener(v -> signOut());
        primary.setOnClickListener(v -> submit());
        secondary.setOnClickListener(v -> alternate());
        retry.setOnClickListener(v -> connect());
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            if (primary.isEnabled()) submit();
            return true;
        });
        if (local.exists(this)) show(Page.DASHBOARD);
        else {
            show(Page.EMAIL);
            connect();
        }
    }

    private void leavePair() {
        if (busy || state == PhoneLink.State.SENDING || state == PhoneLink.State.SAVING) return;
        disconnect();
        show(Page.DASHBOARD);
        PhoneMonitor.refresh(this, false);
    }

    @Override public void onBackPressed() {
        if (page == Page.PAIR) leavePair();
        else super.onBackPressed();
    }

    private void updatePair() {
        main.removeCallbacks(pairTick);
        TextView clock = findViewById(R.id.pair_clock);
        boolean pair = page == Page.PAIR;
        boolean active = pair && !disconnected() && state != PhoneLink.State.DONE
                && searchDeadline > SystemClock.elapsedRealtime();
        clock.setVisibility(pair ? View.VISIBLE : View.GONE);
        getWindow().setFlags(active && visible ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!pair) return;
        boolean waiting = state == PhoneLink.State.WAITING;
        boolean off = (waiting || disconnected()) && bluetoothOff.getAsBoolean();
        boolean sent = state == PhoneLink.State.DONE;
        boolean ready = state == PhoneLink.State.READY;
        boolean sending = state == PhoneLink.State.SENDING || state == PhoneLink.State.SAVING;
        title.setText(off ? R.string.bluetooth_title : sent ? R.string.title_done :
                ready ? R.string.request_title : sending ? R.string.pair_sending :
                state == PhoneLink.State.EXPIRED ? R.string.pair_expired :
                disconnected() ? R.string.pair_error : R.string.phone_pair);
        if (off || waiting) {
            String hint = getString(off ? R.string.bluetooth_hint : R.string.waiting);
            if (!hint.contentEquals(status.getText())) status.setText(hint);
        }
        status.setMinHeight(Math.round(132 * getResources().getDisplayMetrics().density));
        if (active) {
            int left = (int)Math.max(0, (searchDeadline - SystemClock.elapsedRealtime() + 999) / 1000);
            clock.setText(getString(R.string.pair_timer, left/60, left%60));
            if (visible) main.postDelayed(pairTick, 1000);
        } else clock.setText(sent ? R.string.pair_done : R.string.pair_error);
        sendWatch.setText(sent ? R.string.back_panel : off ? R.string.bluetooth_open :
                ready ? R.string.send_session : sending ? R.string.pair_sending :
                waiting ? R.string.pair_wait : R.string.retry);
        sendWatch.setEnabled(!busy && !sending && (!waiting || off));
        sendWatch.setAlpha(sendWatch.isEnabled() ? 1f : .48f);
        findViewById(R.id.leave_pair).setVisibility(sent ? View.GONE : View.VISIBLE);
        findViewById(R.id.leave_pair).setEnabled(!busy && !sending);
    }

    private void connect() {
        searchDeadline = SystemClock.elapsedRealtime() + PhoneLink.WINDOW_MS;
        int id = ++generation;
        if (link != null) link.close();
        link = null;
        onState(PhoneLink.State.WAITING);
        try {
            link = factory.open(this, next -> {
                if (generation == id && !isFinishing() && !isDestroyed()) onState(next);
            });
        } catch (RuntimeException ignored) {
            onState(PhoneLink.State.ERROR);
        }
        controls();
    }

    private void onState(PhoneLink.State next) {
        state = next;
        int message;
        switch (next) {
            case READY: message = R.string.ready; break;
            case SENDING: message = R.string.sending; break;
            case SAVING: message = R.string.saving; break;
            case DONE:
                message = R.string.done;
                forgetToken();
                if (page != Page.DASHBOARD && page != Page.PAIR) show(Page.DONE);
                break;
            case EXPIRED: message = R.string.expired; break;
            case AMBIGUOUS: message = R.string.ambiguous; break;
            case ERROR: message = R.string.connection_error; break;
            default: message = R.string.waiting;
        }
        status.setText(message);
        status.setTextColor(disconnected() ? 0xFFFFC487 :
                next == PhoneLink.State.WAITING ? 0xFF9FCABD : 0xFF4BE395);
        controls();
    }

    private boolean disconnected() {
        return state == PhoneLink.State.ERROR || state == PhoneLink.State.EXPIRED
                || state == PhoneLink.State.AMBIGUOUS;
    }

    private void controls() {
        boolean sending = state == PhoneLink.State.SENDING || state == PhoneLink.State.SAVING;
        boolean dashboard = page == Page.DASHBOARD;
        boolean pairing = page == Page.CONFIRM || page == Page.DONE
                || page == Page.PAIR;
        status.setVisibility(pairing ? View.VISIBLE : View.GONE);
        retry.setVisibility(disconnected() && page == Page.CONFIRM ? View.VISIBLE : View.GONE);
        usePhone.setEnabled(!busy && !sending && token != null);
        signOut.setEnabled(!busy && !sending);
        sendWatch.setEnabled(!busy && !sending && (link == null || state != PhoneLink.State.WAITING));
        sendWatch.setText(state == PhoneLink.State.READY ? R.string.send_session
                : disconnected() ? R.string.retry : R.string.phone_pair);
        retry.setEnabled(!busy);
        input.setEnabled(!busy);
        secondary.setEnabled(!busy && !sending);
        boolean canSend = token != null && state == PhoneLink.State.READY && link != null;
        primary.setEnabled(!busy && (page != Page.CONFIRM || canSend));
        primary.setAlpha(primary.isEnabled() ? 1f : .43f);
        if (dashboard) {
            sendWatch.setText(state == PhoneLink.State.READY ? R.string.request_title : R.string.phone_pair);
            sendWatch.setEnabled(!busy && !sending);
        }
        updatePair();
    }

    private void show(Page next) {
        if(page!=next && android.animation.ValueAnimator.areAnimatorsEnabled()){
            View content=findViewById(R.id.content);
            content.setTranslationY(8 * getResources().getDisplayMetrics().density);
            content.setAlpha(.6f);
            content.animate().translationY(0).alpha(1f).setDuration(180).start();
        }
        page = next;
        boolean dashboard = next == Page.DASHBOARD;
        boolean pair = next == Page.PAIR;
        findViewById(R.id.leave_pair).setVisibility(pair ? View.VISIBLE : View.GONE);
        status.setMinHeight(0);
        sendWatch.setAlpha(1f);
        sendWatch.setBackgroundResource(pair ? R.drawable.primary : 0);
        sendWatch.setTextColor(pair ? 0xff071b11 : 0xff8ccfff);
        boolean done = next == Page.DONE;
        boolean code = next == Page.CODE;
        boolean editing = next == Page.EMAIL || code;
        input.setText("");
        notice.setVisibility(View.GONE);
        label.setVisibility(editing ? View.VISIBLE : View.GONE);
        input.setVisibility(editing ? View.VISIBLE : View.GONE);
        int dashboardVisibility = dashboard ? View.VISIBLE : View.GONE;
        findViewById(R.id.dashboard).setVisibility(dashboardVisibility);
        sendWatch.setVisibility(pair ? View.VISIBLE : dashboardVisibility);
        signOut.setVisibility(dashboardVisibility);
        findViewById(R.id.watch_icon).setVisibility(dashboard ? View.GONE : View.VISIBLE);
        findViewById(R.id.privacy).setVisibility(done || dashboard || pair ? View.GONE : View.VISIBLE);
        primary.setVisibility(dashboard || pair ? View.GONE : View.VISIBLE);
        usePhone.setVisibility(next == Page.CONFIRM ? View.VISIBLE : View.GONE);
        secondary.setVisibility(done || dashboard || pair ? View.GONE : View.VISIBLE);
        step.setVisibility(done || dashboard || pair ? View.GONE : View.VISIBLE);
        if (!done && !dashboard && !pair) step.setText(getString(R.string.step, next.ordinal() + 1));
        intro.setVisibility(dashboard || pair ? View.GONE : View.VISIBLE);
        main.removeCallbacks(tick);
        if (pair) {
            title.setText(R.string.phone_pair);
        } else if (dashboard) {
            title.setText(R.string.title_dashboard);
            renderDashboard();
            if (PhoneMonitor.changed == changed) main.postDelayed(tick, 30000);
        } else if (editing) {
            input.setInputType(code ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            input.setTransformationMethod(code ? PasswordTransformationMethod.getInstance() : null);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(code ? 6 : 254)});
            input.setHint(code ? R.string.code_hint : R.string.email_hint);
            label.setText(code ? R.string.code_label : R.string.email_label);
            title.setText(code ? R.string.title_code : R.string.title_email);
            intro.setText(code ? R.string.code_intro : R.string.intro);
            primary.setText(code ? R.string.verify : R.string.send_code);
            secondary.setText(code ? R.string.edit_email : R.string.existing_code);
        } else {
            title.setText(done ? R.string.title_done : R.string.title_confirm);
            intro.setText(done ? R.string.done_intro : R.string.send_intro);
            primary.setText(done ? R.string.finish : R.string.send_session);
            secondary.setText(R.string.cancel);
        }
        scroll.scrollTo(0, 0);
        controls();
    }

    private void alternate() {
        if (page == Page.EMAIL) {
            try {
                email = CloudClient.email(input.getText().toString());
                show(Page.CODE);
            } catch (Exception error) {
                report(error);
            }
        } else {
            String previous = email;
            email = null;
            forgetToken();
            show(Page.EMAIL);
            if (previous != null) input.setText(previous);
        }
    }

    private void submit() {
        if (busy || isFinishing()) return;
        if (page == Page.DONE) {
            finish();
            return;
        }
        if (page == Page.CONFIRM) {
            discardExpired();
            if (token == null || state != PhoneLink.State.READY || link == null) return;
            send(token);
            return;
        }
        final boolean verify = page == Page.CODE;
        final String value = input.getText().toString().trim();
        final String address = verify ? email : value;
        if (verify) input.setText("");
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
        busy = true;
        controls();
        notice.setTextColor(0xFFBCC5C0);
        notice.setText(R.string.pending);
        notice.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                if (!verify) account.requestCode(address);
                String credential = verify ? account.login(address, value) : null;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    email = verify ? null : address;
                    if (verify) {
                        token = credential;
                        deadline = SystemClock.elapsedRealtime() + 120000;
                        main.postDelayed(timeout, 120000);
                    }
                    show(verify ? Page.CONFIRM : Page.CODE);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    controls();
                    report(error);
                });
            }
        });
    }

    private void send(String credential) {
        onState(PhoneLink.State.SENDING);
        try {
            link.send(credential);
        } catch (RuntimeException ignored) {
            onState(PhoneLink.State.ERROR);
        }
    }

    private void sendSaved() {
        if (busy || page != Page.PAIR) return;
        notice.setVisibility(View.GONE);
        if (link == null || disconnected() || state == PhoneLink.State.DONE) {
            connect();
            return;
        }
        if (state != PhoneLink.State.READY) return;
        // Bind this tap to this specific pairing attempt, including during Keystore I/O.
        int attempt = generation;
        busy = true;
        controls();
        worker.execute(() -> {
            try {
                String saved = local.read(getApplicationContext());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    if (attempt == generation && state == PhoneLink.State.READY && local.exists(this))
                        send(saved);
                    controls();
                });
            } catch (Exception ignored) {
                runOnUiThread(() -> storageError(R.string.phone_read_error));
            }
        });
    }

    private void saveLocal() {
        discardExpired();
        if (busy || page != Page.CONFIRM || token == null || !usePhone.isEnabled()) return;
        String credential = token;
        forgetToken();
        busy = true;
        controls();
        notice.setTextColor(0xFFBCC5C0);
        notice.setText(R.string.phone_save);
        notice.setVisibility(View.VISIBLE);
        Context c = getApplicationContext();
        worker.execute(() -> {
            try {
                local.save(c, credential);
            } catch (Exception ignored) {
                local.clear(c);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    show(Page.EMAIL);
                    storageError(R.string.phone_save_error);
                });
                return;
            }
            runOnUiThread(() -> {
                PhoneMonitor.reset(c);
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                // Keep a pending, explicit watch request available after saving locally.
                if (state != PhoneLink.State.READY) disconnect();
                show(Page.DASHBOARD);
                PhoneMonitor.refresh(c, false);
            });
        });
    }

    private void storageError(int message) {
        if (isFinishing() || isDestroyed()) return;
        busy = false;
        controls();
        notice.setTextColor(0xFFFFC487);
        notice.setText(message);
        notice.setVisibility(View.VISIBLE);
    }

    private void disconnect() {
        generation++;
        if (link != null) link.close();
        link = null;
        state = PhoneLink.State.WAITING;
    }

    private void signOut() {
        if (busy || page != Page.DASHBOARD || !signOut.isEnabled()) return;
        disconnect();
        forgetToken();
        local.clear(this);
        ((LinearLayout)findViewById(R.id.printer_list)).removeAllViews();
        show(Page.EMAIL);
        PhoneMonitor.reset(this);
        connect();
    }

    private void renderDashboard() {
        if (page != Page.DASHBOARD) return;
        renderDashboard(PhoneMonitor.get(this));
    }

    void renderDashboard(Reading[] rows) {
        long now = System.currentTimeMillis();
        LinearLayout list = findViewById(R.id.printer_list);
        // A model is not an identity. Keep every slot, even if two models match.
        int extra = list.getChildCount() - rows.length;
        if (extra > 0) list.removeViews(rows.length, extra);
        for (int i = 0; i < rows.length; i++) {
            if (i == list.getChildCount()) getLayoutInflater().inflate(R.layout.phone_printer, list, true);
            PrinterCard.show(list.getChildAt(i), rows[i], now);
        }
        boolean loading = PhoneMonitor.loading;
        refresh.setEnabled(!loading);
        refresh.setAlpha(loading ? .6f : 1f);
        refresh.setText(loading ? R.string.phone_updating : R.string.phone_refresh);
        String message = PhoneMonitor.message;
        if (rows.length == 0 && !loading && (message == null || message.isEmpty()))
            message = getString(R.string.phone_no_reading);
        intro.setText(message);
        intro.setVisibility(message == null || message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void report(Exception error) {
        notice.setTextColor(0xFFFFC487);
        notice.setText(error instanceof CloudClient.Failure
                ? CloudMessages.text(this, (CloudClient.Failure) error)
                : getString(R.string.cloud_network));
        notice.setVisibility(View.VISIBLE);
    }

    private void forgetToken() {
        main.removeCallbacks(timeout);
        token = null;
        deadline = 0;
    }

    private void discardExpired() {
        if (token == null || SystemClock.elapsedRealtime() < deadline) return;
        forgetToken();
        show(Page.EMAIL);
        notice.setTextColor(0xFFFFC487);
        notice.setText(R.string.session_expired);
        notice.setVisibility(View.VISIBLE);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        updatePair();
        discardExpired();
        ((Button)findViewById(R.id.add_widget)).setText(PhoneWidget.actionLabel(this));
        PhoneMonitor.changed = changed;
        if (page == Page.DASHBOARD) {
            tick.run();
            PhoneMonitor.refresh(this, false);
        }
    }

    @Override protected void onPause() {
        if (PhoneMonitor.changed == changed) PhoneMonitor.changed = null;
        main.removeCallbacks(tick);
        visible = false;
        main.removeCallbacks(pairTick);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    @Override protected void onDestroy() {
        disconnect();
        forgetToken();
        email = null;
        input.setText("");
        pool.shutdownNow();
        super.onDestroy();
    }
}

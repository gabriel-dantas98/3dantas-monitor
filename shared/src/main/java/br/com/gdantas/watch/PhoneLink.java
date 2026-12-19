package br.com.gdantas.watch;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.NodeClient;
import com.google.android.gms.wearable.Wearable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** One foreground pairing window. All methods and callbacks run on the main thread. */
public final class PhoneLink implements AutoCloseable {
    public enum State { WAITING, READY, SENDING, SAVING, DONE, EXPIRED, ERROR, AMBIGUOUS }
    public interface Listener {
        void onState(State state);
        default void onToken(String token, String language) {}
    }
    public interface Receiver {
        void receive(String source, String path, byte[] payload);
    }
    public interface Transport {
        void start(Receiver receiver, Runnable ready, Runnable error);
        void nearby(Consumer<List<String>> found, Runnable error);
        void send(String node, String path, byte[] payload, Runnable ok, Runnable error);
        void close();
    }

    private static final String PATH = "/3dantas/session/v1/";
    static final long WINDOW_MS = 120000;
    private static final int MAX_TOKEN = 16384;
    // Four UUIDs and a two-letter UI language, each followed by a colon.
    private static final int MAX_PACKET = 4 * 37 + 3 + MAX_TOKEN;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final long deadline = SystemClock.elapsedRealtime() + WINDOW_MS;
    private final boolean watch;
    private final Transport transport;
    private final Listener listener;
    private final String nonce = uuid();
    private State state = State.WAITING;
    private String peer, session, request, receipt, pending;
    private boolean closed;

    public static PhoneLink watch(Context c, Listener listener) {
        return watch(new WearTransport(c.getApplicationContext()), listener);
    }
    public static PhoneLink phone(Context c, Listener listener) {
        return phone(new WearTransport(c.getApplicationContext()), listener);
    }
    public static PhoneLink watch(Transport transport, Listener listener) {
        return new PhoneLink(true, transport, listener);
    }
    public static PhoneLink phone(Transport transport, Listener listener) {
        return new PhoneLink(false, transport, listener);
    }

    private PhoneLink(boolean watch, Transport transport, Listener listener) {
        this.watch = watch;
        this.transport = transport;
        this.listener = listener;
        main.postDelayed(() -> finish(State.EXPIRED), WINDOW_MS);
        main.post(() -> {
            if (!live()) return;
            listener.onState(State.WAITING);
            if (!closed) transport.start(this::receive, () -> main.post(this::discover), this::error);
        });
    }

    private static String uuid() { return UUID.randomUUID().toString(); }
    private static boolean validUuid(String value) {
        return value.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    }
    private static boolean validToken(String value) {
        return value != null && value.length() <= MAX_TOKEN && value.matches("[!-~]+");
    }
    private boolean live() {
        if (!closed && SystemClock.elapsedRealtime() >= deadline) finish(State.EXPIRED);
        return !closed;
    }
    private void error() { if (live()) finish(State.ERROR); }
    private void change(State next) {
        state = next;
        listener.onState(next);
    }
    private void finish(State terminal) {
        if (closed) return;
        close();
        change(terminal);
    }
    @Override public void close() {
        if (closed) return;
        closed = true;
        pending = null;
        main.removeCallbacksAndMessages(null);
        transport.close();
    }

    // Never select the first of multiple nearby devices. Once selected, pin that same peer.
    private void checkPeer(boolean discovery, Runnable action) {
        if (!live()) return;
        transport.nearby(nodes -> {
            if (!live()) return;
            if (nodes.size() > 1) { finish(State.AMBIGUOUS); return; }
            if (nodes.isEmpty()) {
                if (!discovery) error();
                return;
            }
            String node = nodes.get(0);
            if (peer == null) peer = node;
            if (node == null || node.isEmpty() || !node.equals(peer)) { error(); return; }
            action.run();
        }, this::error);
    }

    private void discover() {
        if (!live() || state != State.WAITING) return;
        if (watch) main.postDelayed(this::discover, 4000);
        checkPeer(true, () -> {
            if (watch && state == State.WAITING) sendPacket("hello", nonce, () -> {});
        });
    }

    private void sendPacket(String path, String payload, Runnable ok) {
        if (!live()) return;
        transport.send(peer, PATH + path, payload.getBytes(StandardCharsets.US_ASCII),
                () -> { if (live()) ok.run(); }, this::error);
    }

    private void receive(String source, String path, byte[] payload) {
        if (!live() || source == null || (peer != null && !peer.equals(source))
                || path == null || !path.startsWith(PATH) || payload == null
                || payload.length > MAX_PACKET) return;
        for (byte b : payload) if (b < 33 || b > 126) return;
        String part = path.substring(PATH.length());
        String data = new String(payload, StandardCharsets.US_ASCII);
        checkPeer(false, () -> {
            if (!source.equals(peer)) return;
            if (watch) onWatch(part, data);
            else onPhone(part, data);
        });
    }

    private void onWatch(String part, String data) {
        if (part.equals("ready") && data.startsWith(nonce + ":")
                && validUuid(data.substring(nonce.length() + 1))) {
            if (state == State.WAITING) {
                session = data;
                change(State.READY);
            }
            if (state == State.READY && data.equals(session)) sendPacket("confirm", session, () -> {});
        } else if (state == State.READY && part.equals("request") && data.startsWith(session + ":")
                && validUuid(data.substring(session.length() + 1)) && request == null) {
            request = data;
            sendPacket("accept", request, () -> {});
        } else if (state == State.READY && part.equals("token") && request != null
                && data.startsWith(request + ":")) {
            int start = request.length() + 1;
            int end = data.indexOf(':', start);
            if (end < 0 || !validUuid(data.substring(start, end))) return;
            int separator=data.indexOf(':',end+1);
            if(separator!=end+3)return;
            String language=data.substring(end+1,separator);
            if(!language.equals("pt") && !language.equals("en"))return;
            String token = data.substring(separator + 1);
            if (!validToken(token)) return;
            receipt = data.substring(start, end);
            change(State.SAVING);
            if (live()) listener.onToken(token,language);
        }
    }

    private void onPhone(String part, String data) {
        if (part.equals("hello") && state == State.WAITING && validUuid(data)) {
            session = data + ":" + nonce;
            sendPacket("ready", session, () -> {});
        } else if (part.equals("confirm") && state == State.WAITING && data.equals(session)) {
            change(State.READY);
        } else if (part.equals("accept") && state == State.SENDING && data.equals(request) && pending != null) {
            // The watch answered a fresh, post-consent request. Send the token only once.
            receipt = uuid();
            String packet = request + ":" + receipt + ":" + pending;
            pending = null;
            sendPacket("token", packet, () -> {});
        } else if (part.equals("ack") && state == State.SENDING && receipt != null
                && data.equals(request + ":" + receipt)) {
            finish(State.DONE);
        }
    }

    /** Called only by the explicit send button on the phone. */
    public void send(String token, String language) {
        if (watch || !live() || state != State.READY) return;
        if (!validToken(token)) { error(); return; }
        pending = ("pt".equals(language)?"pt:":"en:")+token;
        request = session + ":" + uuid();
        change(State.SENDING);
        checkPeer(false, () -> sendPacket("request", request, () -> {}));
    }

    /** The watch confirms delivery only after its encrypted local save succeeds. */
    public void saved(boolean success) {
        if (!watch || !live() || state != State.SAVING) return;
        if (!success) { error(); return; }
        change(State.SENDING);
        checkPeer(false, () -> sendPacket("ack", request + ":" + receipt, () -> finish(State.DONE)));
    }

    private static final class WearTransport implements Transport {
        private final MessageClient messages;
        private final NodeClient nodes;
        private MessageClient.OnMessageReceivedListener callback;

        WearTransport(Context c) {
            messages = Wearable.getMessageClient(c);
            nodes = Wearable.getNodeClient(c);
        }

        @Override public void start(Receiver receiver, Runnable ready, Runnable error) {
            MessageClient.OnMessageReceivedListener registered = event ->
                    receiver.receive(event.getSourceNodeId(), event.getPath(), event.getData());
            callback = registered;
            messages.addListener(registered).addOnCompleteListener(task -> {
                if (callback != registered) {
                    if (task.isSuccessful()) messages.removeListener(registered);
                } else if (task.isSuccessful()) ready.run();
                else error.run();
            });
        }
        @Override public void nearby(Consumer<List<String>> found, Runnable error) {
            nodes.getConnectedNodes().addOnCompleteListener(task -> {
                if (callback == null) return;
                if (!task.isSuccessful()) { error.run(); return; }
                List<String> ids = new ArrayList<>();
                for (Node node : task.getResult()) if (node.isNearby()) ids.add(node.getId());
                found.accept(ids);
            });
        }
        @Override public void send(String node, String path, byte[] payload, Runnable ok, Runnable error) {
            messages.sendMessage(node, path, payload).addOnCompleteListener(task -> {
                if (callback == null) return;
                if (task.isSuccessful()) ok.run();
                else error.run();
            });
        }
        @Override public void close() {
            if (callback != null) messages.removeListener(callback);
            callback = null;
        }
    }
}

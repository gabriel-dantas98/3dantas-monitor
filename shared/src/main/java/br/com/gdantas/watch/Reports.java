package br.com.gdantas.watch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Objects;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Passive subscriptions. A cache belongs to one signed-in account and stays in memory. */
public final class Reports {
    private static final String BROKER = "ssl://us.mqtt.bambulab.com:8883";
    static final long TTL = TimeUnit.MINUTES.toMillis(5);
    private Reports() {}

    static boolean expired(long time, long now) {
        return time <= 0 || now < time || now - time >= TTL;
    }

    private static boolean running(String state) {
        return "printing".equals(state) || "paused".equals(state);
    }

    public static final class Sample {
        public String state = "unknown";
        public String taskId;
        public long stateAt, progressAt, minutesAt, colorsAt;
        public Integer progress;
        public Integer minutesLeft;
        public String[] colors = new String[0];
        /** Index into colors after skipping empty trays. */
        public int activeSlot = -1;

        private boolean sameValues(Sample b) {
            return b != null && state.equals(b.state) && Objects.equals(taskId, b.taskId)
                    && Objects.equals(progress, b.progress) && Objects.equals(minutesLeft, b.minutesLeft)
                    && activeSlot == b.activeSlot && Arrays.equals(colors, b.colors);
        }
    }

    private static Integer number(Object raw, int max) {
        if (raw == null || !raw.toString().matches("[0-9]{1,5}")) return null;
        int n = Integer.parseInt(raw.toString());
        return n <= max ? n : null;
    }

    private static String state(String status) {
        switch (status.toUpperCase(Locale.ROOT)) {
            case "IDLE": return "idle";
            case "RUNNING": return "printing";
            case "PAUSED": case "PAUSE": return "paused";
            case "SUCCESS": case "FINISH": return "finished";
            case "FAIL": case "FAILED": return "failed";
            case "OFFLINE": return "offline";
            default: return "unknown";
        }
    }

    private static final class Partial {
        private final Sample row = new Sample();
        private final TreeMap<Integer, String> trays = new TreeMap<>();
        private final long[] trayTimes = new long[16];
        private Integer active;
        private long activeAt, taskAt;

        private void clearJob() {
            row.progress = row.minutesLeft = active = null;
            row.taskId = null;
            row.progressAt = row.minutesAt = activeAt = taskAt = 0;
            trays.clear();
        }

        void expire(long now) {
            if (expired(row.stateAt, now)) row.state = "unknown";
            if (expired(row.progressAt, now)) row.progress = null;
            if (expired(row.minutesAt, now)) row.minutesLeft = null;
            if (expired(activeAt, now)) active = null;
            if (expired(taskAt, now)) row.taskId = null;
            trays.keySet().removeIf(slot -> expired(trayTimes[slot], now));
        }

        void setState(String status, long now) {
            if (!running(status)) clearJob();
            row.state = status;
            row.stateAt = now;
        }

        void merge(JSONObject print, long now) {
            expire(now);
            String id = print.optString("subtask_id", "");
            if (!id.isEmpty() && id.length() <= 128 && !print.isNull("subtask_id")) {
                if (row.taskId != null && !row.taskId.equals(id)) {
                    clearJob();
                    row.state = "unknown";
                }
                row.taskId = id;
                taskAt = now;
            }
            if (print.has("gcode_state")) setState(state(print.optString("gcode_state")), now);
            if (!running(row.state) && !"unknown".equals(row.state)) return;
            if (print.has("mc_percent")) {
                Integer next = number(print.opt("mc_percent"), 100);
                if (next != null) {
                    if (row.progress != null && next < row.progress) {
                        // A progress reset may indicate a new job even without a task ID.
                        row.minutesLeft = active = null;
                    }
                    row.progress = next;
                    row.progressAt = now;
                }
            }
            if (print.has("mc_remaining_time")) {
                Integer minutes = number(print.opt("mc_remaining_time"), 43200);
                if (minutes != null) {
                    row.minutesLeft = minutes;
                    row.minutesAt = now;
                }
            }
            JSONObject ams = print.optJSONObject("ams");
            if (ams != null) mergeTrays(ams, now);
        }

        Sample copy(long now) {
            expire(now);
            if ("unknown".equals(row.state) && row.progress == null && row.minutesLeft == null
                    && trays.isEmpty() && row.taskId == null) return null;
            Sample copy = new Sample();
            copy.state = row.state;
            copy.stateAt = "unknown".equals(row.state) ? 0 : row.stateAt;
            copy.taskId = row.taskId;
            copy.progress = row.progress;
            copy.progressAt = row.progress == null ? 0 : row.progressAt;
            copy.minutesLeft = row.minutesLeft;
            copy.minutesAt = row.minutesLeft == null ? 0 : row.minutesAt;
            copy.colors = trays.values().toArray(new String[0]);
            copy.activeSlot = active != null && trays.containsKey(active) ? trays.headMap(active).size() : -1;
            long oldest = copy.activeSlot < 0 ? now : activeAt;
            for (int slot : trays.keySet()) oldest = Math.min(oldest, trayTimes[slot]);
            copy.colorsAt = trays.isEmpty() ? 0 : oldest;
            return copy;
        }

        private void mergeTrays(JSONObject ams, long now) {
            if (ams.has("tray_now")) {
                active = number(ams.opt("tray_now"), 15);
                activeAt = now;
            }
            JSONArray units = ams.optJSONArray("ams");
            if (units == null) return;
            if (units.length() == 0) trays.clear();
            for (int i = 0; i < units.length(); i++) {
                JSONObject unit = units.optJSONObject(i);
                if (unit == null) continue;
                Integer unitId = number(unit.opt("id"), 3);
                JSONArray slots = unit.optJSONArray("tray");
                if (unitId == null || slots == null) continue;
                for (int j = 0; j < slots.length(); j++) {
                    JSONObject slot = slots.optJSONObject(j);
                    if (slot == null) continue;
                    Integer slotId = number(slot.opt("id"), 3);
                    if (slotId == null) continue;
                    int key = 4 * unitId + slotId;
                    String color = slot.optString("tray_color", "");
                    if (color.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
                        trays.put(key, "#" + color.substring(0, 6));
                        trayTimes[key] = now;
                    } else if (slot.length() == 1 || slot.has("tray_color")) trays.remove(key);
                }
            }
        }
    }

    public static final class Cache {
        private final Map<String, Partial> rows = new HashMap<>();
        private final LongSupplier clock;
        private Window current;

        public Cache() { this(System::currentTimeMillis); }
        Cache(LongSupplier clock) { this.clock = clock; }

        private void detach() {
            if (current != null) current.done.countDown();
            current = null;
        }

        public synchronized void clear() {
            detach();
            rows.clear();
        }

        /** All bound printers, including offline ones, keyed by serial. */
        public synchronized void sync(Map<String, String> states) {
            detach();
            rows.keySet().retainAll(states.keySet());
            long now = clock.getAsLong();
            for (Map.Entry<String, String> printer : states.entrySet()) {
                Partial part = rows.computeIfAbsent(printer.getKey(), key -> new Partial());
                part.expire(now);
                String status = printer.getValue();
                if (status != null && !"unknown".equals(status)) part.setState(status, now);
            }
        }

        public synchronized Map<String, Sample> snapshot() {
            long now = clock.getAsLong();
            Map<String, Sample> result = new HashMap<>();
            for (Map.Entry<String, Partial> entry : rows.entrySet()) {
                Sample sample = entry.getValue().copy(now);
                if (sample != null) result.put(entry.getKey(), sample);
            }
            return result;
        }
    }

    static final class Window implements MqttCallback {
        private final Map<String, String> byTopic = new HashMap<>();
        private final CountDownLatch done = new CountDownLatch(1);
        private final Cache cache;
        private final Consumer<Map<String, Sample>> listener;
        // Progress changing within this connection is stronger evidence than one isolated value.
        private final Map<String, Integer> seen = new HashMap<>();
        private boolean extended;

        Window(List<String> serials) throws IOException { this(serials, new Cache(), null); }

        Window(List<String> serials, Cache cache, Consumer<Map<String, Sample>> listener) throws IOException {
            if (serials == null || serials.isEmpty())
                throw new IOException("Selecione uma impressora.");
            for (String serial : serials) {
                if (serial == null || !serial.matches("[a-zA-Z0-9_-]{1,64}"))
                    throw new IOException("Identificador de impressora inválido.");
                byTopic.put("device/" + serial + "/report", serial);
            }
            this.cache = cache;
            this.listener = listener;
            synchronized (cache) {
                cache.detach();
                cache.current = this;
            }
        }

        @Override public void connectionLost(Throwable cause) { done.countDown(); }
        @Override public void deliveryComplete(IMqttDeliveryToken token) {}

        @Override public void messageArrived(String topic, MqttMessage message) {
            String serial = byTopic.get(topic);
            if (serial == null || message.isRetained()) return;
            byte[] payload = message.getPayload();
            if (payload.length > 256 * 1024) return;
            JSONObject print;
            try {
                print = new JSONObject(new String(payload, StandardCharsets.UTF_8)).optJSONObject("print");
            } catch (JSONException ignored) {
                return;
            }
            if (print == null || !(print.has("gcode_state") || print.has("mc_percent")
                    || print.has("mc_remaining_time") || print.has("ams") || print.has("subtask_id"))) return;
            Map<String, Sample> update;
            synchronized (cache) {
                if (cache.current != this) return;
                long now = cache.clock.getAsLong();
                Partial part = cache.rows.computeIfAbsent(serial, key -> new Partial());
                Sample before = part.copy(now);
                part.merge(print, now);
                if (before != null && !Objects.equals(before.taskId, part.row.taskId)) seen.remove(serial);
                Integer value = number(print.opt("mc_percent"), 100);
                if (part.row.progress == null) seen.remove(serial);
                else if (value != null) {
                    Integer previous = seen.put(serial, value);
                    if (previous != null && value > previous && value < 100 && "unknown".equals(part.row.state))
                        part.setState("printing", now);
                }
                update = cache.snapshot();
                if (extended && !missing(update)) done.countDown();
                Sample after = update.get(serial);
                if (listener == null || (before == null ? after == null : before.sameValues(after))) return;
            }
            listener.accept(update);
        }

        private boolean missing(Map<String, Sample> rows) {
            for (String serial : byTopic.values()) {
                Sample s = rows.get(serial);
                if (s == null) continue;
                boolean active = running(s.state) || ("unknown".equals(s.state) &&
                        (s.minutesLeft != null && s.minutesLeft > 0 ||
                         s.progress != null && s.progress > 0 && s.progress < 100));
                if (active && (s.minutesLeft == null || s.progress == null)) return true;
            }
            return false;
        }

        boolean extendIfNeeded() {
            synchronized (cache) {
                extended = cache.current == this && missing(cache.snapshot());
                return extended;
            }
        }

        Map<String, Sample> finish() {
            synchronized (cache) {
                if (cache.current != this) return new HashMap<>();
                cache.detach();
                return cache.snapshot();
            }
        }
    }

    private static long remaining(long end) {
        return Math.max(1L, TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime()));
    }

    public static Map<String, Sample> listen(String username, String token, List<String> serials)
            throws IOException {
        return listen(username, token, serials, new Cache());
    }

    public static Map<String, Sample> listen(String username, String token, List<String> serials,
                                              Cache cache) throws IOException {
        return listen(username, token, serials, cache, null);
    }

    /** With an observer, wait up to 75 s total for missing fields on an active job. */
    public static Map<String, Sample> listen(String username, String token, List<String> serials,
                                              Cache cache, Consumer<Map<String, Sample>> listener)
            throws IOException {
        if (username == null || username.isEmpty() || token == null || token.isEmpty())
            throw new IOException("Sessão ausente.");
        Window window = new Window(serials, cache, listener);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(13);
        MqttConnectOptions options = new MqttConnectOptions();
        options.setUserName(username);
        options.setPassword(token.toCharArray());
        options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
        options.setHttpsHostnameVerificationEnabled(true);
        options.setCleanSession(true);
        options.setAutomaticReconnect(false);
        options.setConnectionTimeout(4);
        MqttAsyncClient client = null;
        try {
            String id = "3dantasWatch-" + UUID.randomUUID().toString().substring(0, 8);
            client = new MqttAsyncClient(BROKER, id, new MemoryPersistence());
            client.setCallback(window);
            client.connect(options).waitForCompletion(Math.min(6500, remaining(end)));
            String[] topics = window.byTopic.keySet().toArray(new String[0]);
            IMqttToken sub = client.subscribe(topics, new int[topics.length]);
            sub.waitForCompletion(Math.min(3000, remaining(end)));
            for (int qos : sub.getGrantedQos())
                if (qos == 128) throw new IOException("Assinatura recusada.");
            if (!window.done.await(remaining(end), TimeUnit.MILLISECONDS)
                    && listener != null && window.extendIfNeeded()) {
                window.done.await(remaining(end + TimeUnit.SECONDS.toNanos(62)), TimeUnit.MILLISECONDS);
            }
            return window.finish();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Leitura interrompida.");
        } catch (MqttException | RuntimeException e) {
            throw new IOException("Falha ao receber relatórios.");
        } finally {
            window.finish();
            if (client != null) {
                try { client.disconnectForcibly(0, 250, client.isConnected()); }
                catch (MqttException | RuntimeException ignored) {}
                try { client.close(true); }
                catch (MqttException | RuntimeException ignored) {}
            }
            Arrays.fill(options.getPassword(), '\0');
        }
    }
}

package br.com.gdantas.watch;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Global consumer service only. Blocking calls on a worker thread. */
public final class CloudClient {
    private static final String HOST = "https://api.bambulab.com/v1/";
    private static final String APP = "3dantasWatch";
    private static final String SEND_CODE = "user-service/user/sendemail/code";
    private static final int MAX_BYTES = 256 * 1024;

    interface Connections { HttpsURLConnection open(URL url) throws IOException; }
    static final CloudClient LIVE = new CloudClient(url -> (HttpsURLConnection) url.openConnection());
    private final Connections connections;
    CloudClient(Connections connections) { this.connections = connections; }

    /** Fixed resource keys only. Never propagate cloud bodies, request URLs or transport exceptions. */
    public static final class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        public final int status;
        public final String key;

        private Failure(int status, String key) {
            super(key);
            this.key = key;
            this.status = status;
        }
    }

    /** Keep in memory only. Do not render serial or use the account nickname as a UI label. */
    public static final class Printer {
        public final String serial, name, model, state;
        // The binding endpoint has no dependable progress or remaining time.
        public final Integer progress = null, minutesLeft = null;

        Printer(JSONObject device) throws IOException {
            serial = text(device, "dev_id");
            if (!serial.matches("[a-zA-Z0-9_-]{1,64}")) throw invalid();
            name = text(device, "name");
            String product = text(device, "dev_product_name");
            String code = text(device, "dev_model_name");
            model = product.isEmpty() || ("unknown".equalsIgnoreCase(product) && !code.isEmpty())
                    ? code : product;
            state = stateOf(device);
        }
    }

    public void requestCode(String email) throws IOException {
        // An accepted request alone does not confirm the account exists.
        JSONObject result = call(SEND_CODE, body("email", email(email), "type", "codeLogin"), null);
        if (!text(result, "loginType").isEmpty()) {
            throw new Failure(0, "cloud_challenge");
        }
    }

    public String login(String email, String code) throws IOException {
        String digits = code == null ? "" : code.trim();
        if (!digits.matches("[0-9]{6}")) throw new Failure(0, "cloud_code");
        JSONObject response = call("user-service/user/login", body("account", email(email), "code", digits), null);
        String challenge = text(response, "loginType");
        if (!challenge.isEmpty()) {
            throw new Failure(0, "cloud_challenge");
        }
        String token = text(response, "accessToken");
        requireToken(token);
        return token;
    }

    public static List<Printer> listPrinters(String token) throws IOException {
        JSONArray devices = get("iot-service/api/user/bind", token).optJSONArray("devices");
        if (devices == null) throw invalid();
        List<Printer> printers = new ArrayList<>();
        for (int i = 0; i < devices.length(); i++) {
            JSONObject device = devices.optJSONObject(i);
            if (device == null) throw invalid();
            printers.add(new Printer(device));
        }
        return printers;
    }

    public static String mqttUsername(String token) throws IOException {
        requireToken(token);
        // Older sessions carry a routing hint. Authentication remains with the broker.
        String[] fields = token.split("[.]", 4);
        if (fields.length == 3) {
            try {
                byte[] bytes = Base64.getUrlDecoder().decode(fields[1]);
                String user = text(new JSONObject(new String(bytes, StandardCharsets.UTF_8)), "username");
                if (user.matches("u_[0-9]{1,20}")) return user;
            } catch (IllegalArgumentException | JSONException ignored) {
                // Opaque tokens can also contain dots. Use the authenticated profile below.
            }
        }
        Object uid = get("design-user-service/my/preference", token).opt("uid");
        if (!(uid instanceof Integer || uid instanceof Long || uid instanceof String)
                || !uid.toString().matches("[0-9]{1,20}")) {
            throw new Failure(0, "cloud_uid");
        }
        return "u_" + uid;
    }

    /** Current jobs only. Never retain file names, access codes, raw bodies or history. */
    static final class Current {
        final Integer progress, minutes;
        final String task;
        final long at;
        Current(JSONObject d, long now) {
            task = d.isNull("task_id") ? "" : d.optString("task_id","").trim();
            at = now;
            Integer value = null;
            for(String key:new String[]{"mc_percent","print_percent","progress"}){
                value = metric(d.opt(key),100,true);
                if(value!=null)break;
            }
            progress=value;
            minutes=metric(d.opt("mc_remaining_time"),43200,false);
        }
        private static Integer metric(Object raw,int max,boolean percent){
            if(raw==null)return null;
            String s=raw.toString().trim();
            if(percent && s.endsWith("%"))s=s.substring(0,s.length()-1).trim();
            if(!s.matches("[0-9]{1,5}([.]0+)?"))return null;
            int n=(int)Double.parseDouble(s);
            return n<=max?n:null;
        }
    }

    static java.util.Map<String,Current> current(String token,java.util.Set<String> active,boolean fresh) throws IOException {
        java.util.Map<String,Current> result=new java.util.HashMap<>();
        if(active.isEmpty())return result;
        JSONArray jobs=get("iot-service/api/user/print"+(fresh?"?force=true":""),token).optJSONArray("devices");
        if(jobs==null)throw invalid();
        long now=System.currentTimeMillis();
        for(int index=0;index<jobs.length();index++){
            JSONObject job=jobs.optJSONObject(index);
            if(job==null || Boolean.FALSE.equals(job.opt("dev_online")))continue;
            String id=text(job,"dev_id");
            if(!active.contains(id))continue;
            String status=job.optString("task_status","").toUpperCase(Locale.ROOT);
            if(!job.isNull("task_status") && !status.isEmpty()
                    && !status.matches("RUNNING|PRINTING|PAUSE|PAUSED"))continue;
            Current snapshot=new Current(job,now);
            if(snapshot.progress!=null || snapshot.minutes!=null)result.put(id,snapshot);
        }
        return result;
    }

    private static String stateOf(JSONObject device) {
        if (Boolean.FALSE.equals(device.opt("online"))) return "offline";
        switch (text(device, "print_status").toUpperCase(Locale.ROOT)) {
            case "RUNNING": case "PRINTING": return "printing";
            case "PAUSE": case "PAUSED": return "paused";
            case "SUCCESS": case "FINISH": return "finished";
            case "FAILED": case "FAIL": return "failed";
            case "IDLE": return "idle";
            default: return "unknown";
        }
    }

    private static String text(JSONObject data, String key) {
        Object value = data.opt(key);
        return value instanceof String ? ((String) value).trim() : "";
    }

    static String email(String email) throws IOException {
        String value = email == null ? "" : email.trim();
        if (value.length() > 254 || !value.matches("[^@\\s]+@[^@\\s]+[.][^@\\s]+")) {
            throw new Failure(0, "cloud_email");
        }
        return value;
    }

    private static void requireToken(String token) throws IOException {
        if (token == null || token.length() > 16384 || !token.matches("[!-~]+")) {
            throw new Failure(401, "cloud_session");
        }
    }

    private static byte[] body(String key, String value, String key2, String value2) throws IOException {
        try {
            return new JSONObject().put(key, value).put(key2, value2).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException ignored) {
            throw invalid();
        }
    }

    private static JSONObject get(String path, String token) throws IOException {
        requireToken(token);
        return LIVE.call(path, null, token);
    }

    private JSONObject call(String path, byte[] payload, String token) throws IOException {
        HttpsURLConnection connection = null;
        try {
            connection = connections.open(new URL(HOST + path));
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", APP + "/1.0 (Wear OS)");
            connection.setRequestProperty("X-BBL-Client-Name", APP);
            connection.setRequestProperty("X-BBL-Client-Version", "1.0");
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (payload != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream stream = connection.getOutputStream()) {
                    stream.write(payload);
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw httpError(status);
            // Only the email request needs no response data. Login still requires a token.
            if (SEND_CODE.equals(path)) {
                if (status == 204) return new JSONObject();
                if (status != 200 && status != 202) throw unconfirmed();
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (buffer.size() + n > MAX_BYTES) throw invalid();
                    buffer.write(chunk, 0, n);
                }
                String content = buffer.toString("UTF-8");
                if (SEND_CODE.equals(path) && content.matches("[ \\r\\n\\t]*")) return new JSONObject();
                JSONObject json = new JSONObject(content);
                if ((!json.isNull("code") && !"0".equals(json.optString("code")))
                        || (!json.isNull("error") && !"".equals(json.opt("error")))) {
                    throw new Failure(0, "cloud_rejected");
                }
                return json;
            }
        } catch (Failure error) {
            throw error;
        } catch (JSONException ignored) {
            if (SEND_CODE.equals(path)) throw unconfirmed();
            throw invalid();
        } catch (IOException | SecurityException ignored) {
            if (SEND_CODE.equals(path)) throw unconfirmed();
            throw new Failure(0, "cloud_network");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static Failure unconfirmed() {
        return new Failure(0, "cloud_unconfirmed");
    }

    private static Failure invalid() {
        return new Failure(0, "cloud_invalid");
    }

    private static Failure httpError(int status) {
        switch (status) {
            case 401: return new Failure(status, "cloud_unauthorized");
            case 403: return new Failure(status, "cloud_forbidden");
            case 429: return new Failure(status, "cloud_limit");
            default: return new Failure(status, "cloud_http");
        }
    }
}

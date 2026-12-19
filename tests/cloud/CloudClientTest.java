package br.com.gdantas.watch;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.Base64;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** In-process HTTPS stub. Run only in a dedicated JVM. No connection or DNS lookup. */
public final class CloudClientTest {
    private static final String EMAIL = "test@example.invalid";
    private static final String MARKER = "private-fixture";
    private static Stub last;
    private static String response;
    private static int http;
    private static int requests;

    private static final class Stub extends HttpsURLConnection {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        boolean closed;

        Stub(URL url) { super(url); }
        public void connect() { throw new AssertionError("No network"); }
        public void disconnect() { closed = true; }
        public boolean usingProxy() { return false; }
        public String getCipherSuite() { return null; }
        public Certificate[] getLocalCertificates() { return null; }
        public Certificate[] getServerCertificates() { return null; }
        public OutputStream getOutputStream() { return output; }
        public int getResponseCode() throws IOException {
            if (http == -1) throw new IOException(MARKER);
            return http;
        }
        public InputStream getInputStream() throws IOException {
            check(http >= 200 && http < 300);
            if (response == null) throw new SocketTimeoutException(MARKER);
            return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void sent(String method, String path, String token) {
        check(last.closed && last.getRequestMethod().equals(method));
        check(last.getURL().toString().equals("https://api.bambulab.com/v1/" + path));
        check(!last.getUseCaches() && !last.getInstanceFollowRedirects());
        check(last.getReadTimeout() > 0 && last.getConnectTimeout() > 0);
        check("3dantasWatch".equals(last.getRequestProperty("X-BBL-Client-Name")));
        check(last.getRequestProperty("User-Agent").startsWith("3dantasWatch/"));
        String auth = last.getRequestProperty("Authorization");
        check(token == null ? auth == null : ("Bearer " + token).equals(auth));
        if (method.equals("GET")) check(last.output.size() == 0);
    }

    private interface Call { void run() throws IOException; }

    private static String reject(Call call, int count) {
        int before = requests;
        try {
            call.run();
            throw new AssertionError("Expected a rejected operation");
        } catch (CloudClient.Failure error) {
            check(error.getCause() == null && !error.getMessage().contains(MARKER));
            check(requests - before == count);
            if (count > 0) check(last.closed);
            if (http >= 300) check(error.status == http);
            check(error.key.matches("cloud_[a-z_]+") && error.key.equals(error.getMessage()));
            return error.key;
        } catch (IOException unexpected) {
            throw new AssertionError("Expected a localized failure");
        }
    }

    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> {
            if (!"https".equals(protocol) && !"http".equals(protocol)) return null;
            return new URLStreamHandler() {
                protected URLConnection openConnection(URL url) {
                    check("https".equals(protocol));
                    requests++;
                    return last = new Stub(url);
                }
            };
        });

        http = 200;
        response = "{\"code\":0}";
        CloudClient.LIVE.requestCode(EMAIL);
        sent("POST", "user-service/user/sendemail/code", null);
        JSONObject payload = new JSONObject(last.output.toString("UTF-8"));
        check(payload.length() == 2 && EMAIL.equals(payload.getString("email")));
        check("codeLogin".equals(payload.getString("type")));

        // An empty acknowledgment may occur after the email has already been delivered.
        for (int status : new int[]{200, 202, 204}) {
            http = status;
            response = status == 202 ? " \r\n" : "";
            int start = requests;
            CloudClient.LIVE.requestCode(EMAIL);
            sent("POST", "user-service/user/sendemail/code", null);
            check(requests == start + 1);
            reject(() -> CloudClient.LIVE.login(EMAIL, "001234"), 1);
            reject(() -> CloudClient.listPrinters(MARKER), 1);
        }
        http = 200;
        for (String bad : new String[]{"<html>private-fixture</html>", "{", "null",
                "{\"error\":\"private-fixture\"}", "{\"loginType\":\"tfa\"}"}) {
            response = bad;
            reject(() -> CloudClient.LIVE.requestCode(EMAIL), 1);
        }
        response = "";
        for (int status : new int[]{302, 400, 403, 429, 500}) {
            http = status;
            reject(() -> CloudClient.LIVE.requestCode(EMAIL), 1);
        }
        http = 200;

        http = 206;
        check("cloud_unconfirmed".equals(reject(() -> CloudClient.LIVE.requestCode(EMAIL), 1)));
        http = 200;
        // Server accepted the POST. A read timeout must allow using the delivered code.
        response = null;
        check("cloud_unconfirmed".equals(reject(() -> CloudClient.LIVE.requestCode(EMAIL), 1)));
        sent("POST", "user-service/user/sendemail/code", null);
        check(last.output.size() > 0);
        int afterRequest = requests;
        response = "{\"accessToken\":\"private-fixture\",\"loginType\":\"\"}";
        String token = CloudClient.LIVE.login(EMAIL, "001234");
        check(requests == afterRequest + 1);
        sent("POST", "user-service/user/login", null);
        payload = new JSONObject(last.output.toString("UTF-8"));
        check(payload.length() == 2 && EMAIL.equals(payload.getString("account")));
        check("001234".equals(payload.getString("code")) && token.equals(MARKER));
        check("cloud_email".equals(reject(() -> CloudClient.LIVE.requestCode(""), 0)));
        check("cloud_code".equals(reject(() -> CloudClient.LIVE.login(EMAIL, "12"), 0)));
        reject(() -> CloudClient.listPrinters("x\r\nX-Injected: 1"), 0);
        response = "{\"loginType\":\"tfa\",\"tfaKey\":\"private-fixture\"}";
        reject(() -> CloudClient.LIVE.login(EMAIL, "001234"), 1);
        response = "{\"code\":1,\"error\":\"private-fixture\"}";
        reject(() -> CloudClient.LIVE.requestCode(EMAIL), 1);

        response = "{\"devices\":[{\"dev_id\":\"DEVICE1\",\"name\":\"Mesa\",\"dev_product_name\":\"A2L\","
                + "\"dev_access_code\":\"private-fixture\",\"online\":true,\"print_status\":\"RUNNING\",\"progress\":99},"
                + "{\"dev_id\":\"DEVICE2\",\"dev_model_name\":\"A1 mini\",\"online\":false,\"print_status\":\"RUNNING\"},"
                + "{\"dev_id\":\"DEVICE3\",\"name\":null,\"print_status\":\"ACTIVE\"}],\"code\":null,\"error\":null}";
        List<CloudClient.Printer> printers = CloudClient.listPrinters(token);
        sent("GET", "iot-service/api/user/bind", token);
        check(printers.size() == 3);
        CloudClient.Printer first = printers.get(0);
        check(first.serial.equals("DEVICE1") && first.model.equals("A2L") && first.name.equals("Mesa"));
        check(first.state.equals("printing") && first.progress == null && first.minutesLeft == null);
        check(printers.get(1).state.equals("offline") && printers.get(1).model.equals("A1 mini"));
        check(printers.get(2).state.equals("unknown") && printers.get(2).name.isEmpty());
        response = "{\"devices\":[]}";
        check(CloudClient.listPrinters(token).isEmpty());
        response = "{\"devices\":[{\"dev_id\":\"+/request\"}]}";
        reject(() -> CloudClient.listPrinters(token), 1);

        response = "{\"devices\":[{\"dev_id\":\"DEVICE1\",\"mc_percent\":\"8%\",\"mc_remaining_time\":525,\"task_status\":\"RUNNING\"},"
                + "{\"dev_id\":\"DEVICE2\",\"task_status\":\"FINISH\",\"progress\":99},"
                + "{\"dev_id\":\"DEVICE3\",\"progress\":0,\"prediction\":800},"
                + "{\"dev_id\":\"DEVICE4\",\"progress\":101,\"mc_remaining_time\":-1},"
                + "{\"dev_id\":\"DEVICE5\",\"dev_online\":false,\"progress\":8},"
                + "{\"dev_id\":\"OTHER\",\"progress\":90}]}";
        java.util.Set<String> active = new java.util.HashSet<>(java.util.Arrays.asList(
            "DEVICE1","DEVICE2","DEVICE3","DEVICE4","DEVICE5"));
        java.util.Map<String,CloudClient.Current> jobs = CloudClient.current(token,active,false);
        sent("GET", "iot-service/api/user/print", token);
        check(jobs.size()==2 && jobs.get("DEVICE1").progress==8 && jobs.get("DEVICE1").minutes==525);
        check(jobs.get("DEVICE3").progress==0 && jobs.get("DEVICE3").minutes==null);
        check(CloudClient.current(token,active,true).get("DEVICE1").progress==8);
        sent("GET", "iot-service/api/user/print?force=true", token);
        int count=requests;
        check(CloudClient.current(token,java.util.Collections.emptySet(),true).isEmpty() && requests==count);

        String claims = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"username\":\"u_123\"}".getBytes(StandardCharsets.UTF_8));
        int before = requests;
        check(CloudClient.mqttUsername("test." + claims + ".test").equals("u_123"));
        check(requests == before);
        response = "{\"uid\":12345678901}";
        check(CloudClient.mqttUsername(token).equals("u_12345678901"));
        sent("GET", "design-user-service/my/preference", token);
        response = "{\"uid\":\"private-fixture\"}";
        reject(() -> CloudClient.mqttUsername(token), 1);
        for (String bad : new String[]{"{}", MARKER, new String(new char[262145])}) {
            response = bad;
            reject(() -> CloudClient.listPrinters(token), 1);
        }
        for (int rc : new int[]{302, 401, 403, 429, 503, -1}) {
            http = rc;
            reject(() -> CloudClient.listPrinters(token), 1);
        }
        System.out.println("CloudClient OK | HTTPS simulado | 0 conexões externas");
    }
}

package br.com.gdantas.watch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.eclipse.paho.client.mqttv3.MqttMessage;

/** Synthetic MQTT messages fed straight to the callback. No socket or account. */
public final class ReportsTest {
    private static final String ONE = "device/TEST1/report";
    private static final String TWO = "device/TEST2/report";

    private static Reports.Window open() throws IOException {
        return new Reports.Window(Arrays.asList("TEST1", "TEST2"));
    }

    private static MqttMessage message(String fields) {
        String json = "{\"print\":{" + fields.replace('\'', '"') + "}}";
        return new MqttMessage(json.getBytes(StandardCharsets.UTF_8));
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) throws IOException {
        Reports.Window window = open();
        window.messageArrived(ONE, message("'mc_percent':0"));
        window.messageArrived(TWO, message("'gcode_state':'IDLE'"));
        window.messageArrived(ONE, message("'gcode_state':'RUNNING','mc_remaining_time':45"));
        window.messageArrived(ONE, message("'nozzle_temper':225"));
        Map<String, Reports.Sample> result = window.finish();
        window.messageArrived(ONE, message("'mc_percent':90"));
        Reports.Sample a = result.get("TEST1"), b = result.get("TEST2");
        check("printing".equals(a.state) && a.progress == 0 && a.minutesLeft == 45);
        check("idle".equals(b.state) && b.progress == null && b.minutesLeft == null);
        check(b.activeSlot == -1 && b.colors.length == 0);

        window = open();
        window.messageArrived(ONE, message("'subtask_id':'1','gcode_state':'RUNNING','mc_percent':80"));
        window.messageArrived(ONE, message("'subtask_id':'2','gcode_state':'PAUSE'"));
        window.messageArrived(TWO, message("'gcode_state':'RUNNING','mc_remaining_time':100"));
        window.messageArrived(TWO, message("'gcode_state':'FINISH'"));
        result = window.finish();
        check(result.get("TEST1").progress == null && "paused".equals(result.get("TEST1").state));
        check(result.get("TEST2").minutesLeft == null && "finished".equals(result.get("TEST2").state));

        window = open();
        window.messageArrived(ONE, message("'gcode_state':'RUNNING','mc_percent':101,'mc_remaining_time':-1"));
        window.messageArrived(TWO, message("'mc_percent':35"));
        result = window.finish();
        check(result.get("TEST1").progress == null && result.get("TEST1").minutesLeft == null);
        check("unknown".equals(result.get("TEST2").state) && result.get("TEST2").progress == 35);

        window = open();
        window.messageArrived(ONE, message("'ams':{'ams':[{'id':'0','tray':[{'id':0},"
                + "{'id':'1','tray_color':'AABBCCFF'},{'id':3,'tray_color':'123456'}]}]}"));
        window.messageArrived(ONE, message("'ams':{'tray_now':'3'}"));
        a = window.finish().get("TEST1");
        check(a.activeSlot == 1 && Arrays.equals(a.colors, new String[]{"#AABBCC", "#123456"}));

        window = open();
        MqttMessage retained = message("'gcode_state':'RUNNING'");
        retained.setRetained(true);
        window.messageArrived(ONE, retained);
        window.messageArrived(TWO, new MqttMessage(new byte[]{123}));
        window.messageArrived(ONE, message("'nozzle_temper':235"));
        window.messageArrived("device/TEST3/report", message("'gcode_state':'FINISH'"));
        window.messageArrived("device/TEST2/request", message("'gcode_state':'FAILED'"));
        window.connectionLost(null);
        check(window.finish().isEmpty());

        for (String bad : Arrays.asList("+", "TEST1/report", "#", "", null)) {
            try {
                new Reports.Window(Arrays.asList("TEST1", bad));
                throw new AssertionError();
            } catch (IOException expected) { /* invalid topic */ }
        }
        window=new Reports.Window(Arrays.asList("TEST1","TEST2","TEST3"));
        window.messageArrived("device/TEST3/report",message("'gcode_state':'RUNNING','mc_percent':8"));
        check(window.finish().get("TEST3").progress==8);
        fieldAges();
        boundaries();
        System.out.println("Reports OK · mensagens, mudanças, validade por campo e troca de tarefa simuladas");
    }

    private static void fieldAges() throws IOException {
        AtomicLong now = new AtomicLong(1700000000000L);
        Reports.Cache cache = new Reports.Cache(now::get);
        Map<String,String> account = Collections.singletonMap("TEST1", "printing");
        cache.sync(account);
        List<Map<String, Reports.Sample>> updates = new ArrayList<>();
        List<String> ids = Collections.singletonList("TEST1");
        Reports.Window first = new Reports.Window(ids, cache, updates::add);
        check(first.extendIfNeeded());
        first.messageArrived(ONE, message("'subtask_id':'1','mc_percent':0"));
        first.messageArrived(ONE, message("'mc_percent':0"));
        first.messageArrived(ONE, message("'nozzle_temper':200"));
        check(updates.size() == 1 && updates.get(0).get("TEST1").progress == 0);
        check(first.extendIfNeeded());
        first.finish();

        now.addAndGet(60000L);
        cache.sync(account);
        Reports.Window second = new Reports.Window(ids, cache, updates::add);
        second.messageArrived(ONE, message("'mc_remaining_time':9"));
        check(!second.extendIfNeeded() && updates.size() == 2);
        Reports.Sample combined = updates.get(1).get("TEST1");
        check(combined.progress == 0 && combined.minutesLeft == 9 && "1".equals(combined.taskId));
        check(combined.minutesAt - combined.progressAt == 60000L);
        check(updates.get(0).get("TEST1").minutesLeft == null);
        combined.progress = 100;
        check(cache.snapshot().get("TEST1").progress == 0);

        now.addAndGet(240000L);
        second.messageArrived(ONE, message("'gcode_state':'RUNNING'"));
        Reports.Sample expired = cache.snapshot().get("TEST1");
        check(expired.progress == null && expired.minutesLeft == 9 && second.extendIfNeeded());
        now.addAndGet(60000L);
        check(cache.snapshot().get("TEST1").minutesLeft == null);
        second.messageArrived(ONE, message("'mc_percent':35"));
        cache.clear();
        second.messageArrived(ONE, message("'mc_percent':40"));
        check(cache.snapshot().isEmpty() && second.finish().isEmpty());
    }

    private static void boundaries() throws IOException {
        Reports.Cache cache = new Reports.Cache();
        List<String> ids = Collections.singletonList("TEST1");
        Reports.Window first = new Reports.Window(ids, cache, null);
        first.messageArrived(ONE, message("'mc_percent':13"));
        check(cache.snapshot().get("TEST1").state.equals("unknown"));
        first.messageArrived(ONE, message("'mc_percent':14"));
        check(cache.snapshot().get("TEST1").state.equals("printing"));
        first.messageArrived(ONE, message("'subtask_id':'A','mc_remaining_time':12"));
        first.finish();
        Reports.Window next = new Reports.Window(ids, cache, null);
        next.messageArrived(ONE, message("'subtask_id':'B','mc_percent':5"));
        Reports.Sample job = next.finish().get("TEST1");
        check(job.minutesLeft == null && job.progress == 5 && "B".equals(job.taskId));

        for (String status : Arrays.asList("offline","idle","finished","failed")) {
            cache.sync(Collections.singletonMap("TEST1","printing"));
            Reports.Window current = new Reports.Window(ids, cache, null);
            current.messageArrived(ONE, message("'mc_remaining_time':30,'mc_percent':15"));
            cache.sync(Collections.singletonMap("TEST1",status));
            current.messageArrived(ONE, message("'gcode_state':'RUNNING','mc_percent':40"));
            Reports.Sample inactive = cache.snapshot().get("TEST1");
            check(status.equals(inactive.state) && inactive.progress == null && inactive.minutesLeft == null);
        }
        cache.sync(Collections.singletonMap("TEST2","printing"));
        check(!cache.snapshot().containsKey("TEST1") && cache.snapshot().get("TEST2").progress == null);
        Reports.Window replacement = new Reports.Window(Collections.singletonList("TEST2"), cache, null);
        replacement.messageArrived(TWO, message("'mc_remaining_time':9,'mc_percent':0"));
        check(!replacement.extendIfNeeded());
        replacement.messageArrived(TWO, message("'gcode_state':'IDLE'"));
        check(!replacement.extendIfNeeded());
        replacement.finish();
    }
}

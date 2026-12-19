package br.com.gdantas.watch;

import static br.com.gdantas.watch.PrintAlerts.Event.*;

public final class PrintAlertsTest {
    private static final long NOW = 1700000000000L;
    private final String[] phases = new String[2];

    private void poll(String first, String second, PrintAlerts.Event expected) {
        Reading[] rows = {new Reading(0, first, null, NOW), new Reading(1, second, null, NOW)};
        assert PrintAlerts.advance(phases, rows, NOW) == expected;
    }

    public static void main(String[] args) {
        PrintAlertsTest t = new PrintAlertsTest();
        t.poll("finished", "failed", NONE);
        t.poll("paused", "idle", NONE);
        t.poll("paused", "printing", NONE);
        t.poll("finished", "paused", PAUSED);
        t.poll("finished", "paused", NONE);
        t.poll("printing", "failed", FAILED);
        t.poll("printing", "failed", NONE);
        assert PrintAlerts.advance(t.phases, null, NOW) == NONE;
        t.poll("offline", "unknown", NONE);
        t.poll("unknown", "idle", NONE);
        Reading stale = new Reading(0, "finished", null, NOW - 300000L);
        assert PrintAlerts.advance(t.phases, new Reading[]{stale}, NOW) == NONE;
        assert "printing".equals(t.phases[0]) && t.phases[1] == null;
        // Recreate the state available to another process from the two stored values.
        PrintAlertsTest resumed = new PrintAlertsTest();
        resumed.phases[0] = t.phases[0];
        resumed.poll("finished", "idle", FINISHED);
        resumed.poll("finished", "idle", NONE);
        resumed.poll("printing", "printing", NONE);
        resumed.poll("idle", "failed", FAILED);
        resumed.poll("finished", "finished", NONE);
        resumed.poll("printing", "idle", NONE);
        resumed.poll("paused", "idle", PAUSED);
        resumed.poll("finished", "idle", FINISHED);
        resumed.poll("printing", "printing", NONE);
        resumed.poll("failed", "finished", FAILED);
        resumed.poll("failed", "finished", NONE);
        System.out.println("PrintAlerts OK · primeira leitura, transições, repetição, falha de rede e retomada simuladas");
    }
}

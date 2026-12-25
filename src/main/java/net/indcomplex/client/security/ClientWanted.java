package net.indcomplex.client.security;

public final class ClientWanted {
    private ClientWanted() {}
    public static volatile int level, fadeSecs, alarmSecs;
    public static volatile long receivedAt;
    public static void set(int l, int fade, int alarm) { level = l; fadeSecs = fade; alarmSecs = alarm; receivedAt = System.currentTimeMillis(); }
}

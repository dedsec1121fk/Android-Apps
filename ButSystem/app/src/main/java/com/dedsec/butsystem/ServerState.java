package com.dedsec.butsystem;

public final class ServerState {
    private ServerState() {}

    public static volatile boolean starting = false;
    public static volatile boolean ready = false;
    public static volatile String localUrl = "";
    public static volatile String lanUrl = "";
    public static volatile String cloudflareUrl = "";
    public static volatile String onionUrl = "";
    public static volatile int localPort = 0;
    public static volatile int lanPort = 0;
    public static volatile String error = "";
}

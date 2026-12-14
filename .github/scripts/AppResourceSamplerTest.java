package com.dedsec.applauncher;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.Arrays;
import java.util.Map;

public final class AppResourceSamplerTest {
    private static String row(int uid, int pid, String name, long tick, long start, long rss) {
        String[] fields = new String[22];
        Arrays.fill(fields, "0");
        fields[0] = "S";
        fields[11] = Long.toString(tick);
        fields[19] = Long.toString(start);
        fields[21] = Long.toString(rss);
        return uid + " " + name + " " + pid + " (comm with ) and spaces) " + String.join(" ", fields) + "\n";
    }

    private static AppResourceSampler.Sample sample(String data) throws Exception {
        return AppResourceSampler.parse(new BufferedReader(new StringReader(data)));
    }

    public static void main(String[] args) throws Exception {
        String first = "CPU 100 0 0 100 0 0 0 0 900\n"
            + row(10001, 12, "com.example", 10, 5, 40)
            + row(10001, 13, "com.example:remote", 20, 6, 100)
            + row(10002, 14, "com.other", 10, 7, 100);
        String second = "CPU 150 0 0 150 0 0 0 0 1200\n"
            + row(10001, 12, "com.example", 14, 5, 30)
            + row(10001, 13, "com.example:remote", 26, 6, 130)
            + row(10002, 14, "com.other", 30, 88, 125);
        Map<String, AppResourceSampler.Usage> usage = sample(second).usageSince(sample(first), 4096);
        if (usage.get("10001:com.example").cpu != 10 || usage.get("10001:com.example").kib != 640)
            throw new AssertionError("Package aggregation or CPU interval is incorrect");
        if (!Double.isNaN(usage.get("10002:com.other").cpu) || usage.get("10002:com.other").kib != 500)
            throw new AssertionError("Reused PID must not inherit CPU time");
        if (!Double.isNaN(sample(first).usageSince(null, 4096).get("10001:com.example").cpu))
            throw new AssertionError("First sample must not invent CPU time");
        System.out.println("PASS: live CPU deltas, RSS aggregation and reused PIDs");
    }
}

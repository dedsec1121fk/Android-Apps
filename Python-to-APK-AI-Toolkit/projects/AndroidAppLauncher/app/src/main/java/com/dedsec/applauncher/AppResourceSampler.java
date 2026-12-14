package com.dedsec.applauncher;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Read-only Linux process sampling, enabled only by an explicit monitor action. */
final class AppResourceSampler {
    private static final String COMMAND =
        "read -r cpu total < /proc/stat || exit 1\n" +
        "printf 'CPU %s\\n' \"$total\"\n" +
        "ps -A -w -o PID,UID,NAME | while read -r pid uid name; do\n" +
        "  case \"$pid:$uid\" in *[!0-9:]*|:*) continue;; esac\n" +
        "  case \"$name\" in *.*) ;; *) continue;; esac\n" +
        "  read -r stat 2>/dev/null < /proc/\"$pid\"/stat || continue\n" +
        "  printf '%s %s %s\\n' \"$uid\" \"$name\" \"$stat\"\n" +
        "done";

    static final class Usage {
        long kib;
        double cpu = Double.NaN;
        void add(long ram, double percent) {
            kib += ram;
            if (Double.isFinite(percent)) cpu = (Double.isFinite(cpu) ? cpu : 0) + percent;
        }
    }

    private static final class ProcessStat {
        final String key;
        final long start, ticks, pages;
        ProcessStat(String key, long start, long ticks, long pages) {
            this.key = key;
            this.start = start;
            this.ticks = ticks;
            this.pages = pages;
        }
    }

    static final class Sample {
        long total;
        final Map<Integer, ProcessStat> processes = new HashMap<>();

        Map<String, Usage> usageSince(Sample previous, long pageBytes) {
            Map<String, Usage> result = new HashMap<>();
            long elapsed = previous == null ? 0 : total - previous.total;
            for (Map.Entry<Integer, ProcessStat> entry : processes.entrySet()) {
                ProcessStat current = entry.getValue();
                ProcessStat old = previous == null ? null : previous.processes.get(entry.getKey());
                double percent = elapsed > 0 && old != null && old.start == current.start
                    && old.key.equals(current.key) && current.ticks >= old.ticks
                    ? 100.0 * (current.ticks - old.ticks) / elapsed : Double.NaN;
                result.computeIfAbsent(current.key, ignored -> new Usage())
                    .add(current.pages * pageBytes / 1024, percent);
            }
            return result;
        }
    }

    static Sample parse(BufferedReader in) throws java.io.IOException {
        Sample sample = new Sample();
        String line = in.readLine();
        if (line == null || !line.startsWith("CPU ")) throw new java.io.IOException("CPU data unavailable");
        try {
            String[] ticks = line.substring(4).trim().split("\\s+");
            // User, nice, system, idle, iowait, irq, softirq, steal. Guest is already included.
            for (int i = 0; i < Math.min(8, ticks.length); i++) sample.total += Long.parseLong(ticks[i]);
        } catch (NumberFormatException e) {
            throw new java.io.IOException("Invalid CPU data", e);
        }
        if (sample.total <= 0) throw new java.io.IOException("CPU data unavailable");
        for (int rows = 0; rows < 8192 && (line = in.readLine()) != null; rows++) {
            int end = line.lastIndexOf(')');
            int open = line.indexOf('(');
            if (open < 0 || end < open) continue;
            try {
                String[] head = line.substring(0, open).trim().split("\\s+");
                if (head.length != 3 || !head[1].matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+(?:[:][A-Za-z0-9_.-]+)?")) continue;
                int uid = Integer.parseInt(head[0]);
                int pid = Integer.parseInt(head[2]);
                String pkg = head[1].split(":", 2)[0];
                // The first field following comm is stat field 3.
                String[] fields = line.substring(end + 1).trim().split("\\s+");
                if (fields.length < 22 || fields[0].equals("Z") || fields[0].equals("X")) continue;
                sample.processes.put(pid, new ProcessStat(uid + ":" + pkg,
                    Long.parseLong(fields[19]), Long.parseLong(fields[11]) + Long.parseLong(fields[12]),
                    Math.max(0, Long.parseLong(fields[21]))));
            } catch (NumberFormatException ignored) {
                // Processes can exit while the system is listing them.
            }
        }
        if (sample.processes.isEmpty()) throw new java.io.IOException("App process data unavailable");
        return sample;
    }

    static Sample readRoot(boolean first) throws Exception {
        java.lang.Process process = new ProcessBuilder("su", "-c", COMMAND).redirectErrorStream(true).start();
        FutureTask<Sample> read = new FutureTask<>(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                return parse(in);
            }
        });
        new Thread(read, "monitor-process-reader").start();
        try {
            Sample result = read.get(first ? 30 : 6, TimeUnit.SECONDS);
            if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new java.io.IOException("Process sampling failed");
            return result;
        } finally {
            read.cancel(true);
            process.destroyForcibly();
        }
    }
}

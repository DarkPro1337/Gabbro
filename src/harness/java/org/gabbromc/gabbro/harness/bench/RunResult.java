package org.gabbromc.gabbro.harness.bench;

import org.gabbromc.gabbro.harness.BenchmarkRecords;

/** One validated benchmark row. Formal runs write one row per JVM. Interactive runs write one row per window. */
final class RunResult {
    static final String SUMMARY_HEADER = "config\tscenario\trun\twindowIndex\tsetupMs\tstartupMs\twarmupMs\t"
            + "measurementMs\tshutdownMs\tprocessingMs\treadyMs\tdoneNs\tgcPauses\tgcPauseMs\tgcMaxPauseMs\t"
            + "elapsedMs\tcount\tmeanMspt\tp50\tp95\tp99\tmax\tover50ms\ttps\tmeanIntervalMs\t"
            + "intervalMinusMeanMs\twallMs\tnominalMs\tovershootMs\tlastReturnMs\teffectiveTps\tjfr\n";

    String config;
    String scenario;
    int run;
    int windowIndex;
    long setupMs;
    long startupMs;
    long warmupMs;
    long measurementMs;
    long shutdownMs;
    long processingMs;
    long runtimeSetupMs;
    long worldCopyMs;
    long readyMs;
    String javaVersion = "unavailable";
    String warmupSeconds;
    String measureSeconds;
    String jfr;
    String loadedChunkLookup = "false";
    String doneNs = "n/a";
    String gcPauses = "n/a";
    String gcPauseMs = "n/a";
    String gcMaxPauseMs = "n/a";
    String elapsedMs = "n/a";
    String count = "n/a";
    String meanMspt = "n/a";
    String p50 = "n/a";
    String p95 = "n/a";
    String p99 = "n/a";
    String max = "n/a";
    String over50ms = "n/a";
    String tps = "n/a";
    String window = "n/a";
    String meanIntervalMs = "n/a";
    String intervalMinusMeanMs = "n/a";
    String wallMs = "n/a";
    String nominalMs = "n/a";
    String overshootMs = "n/a";
    String lastReturnMs = "n/a";
    String effectiveTps = "n/a";

    String properties() {
        String text = "config=" + config + "\n"
                + "scenario=" + scenario + "\n"
                + "run=" + run + "\n"
                + "windowIndex=" + windowIndex + "\n"
                + "setupMs=" + setupMs + "\n"
                + "startupMs=" + startupMs + "\n"
                + "warmupMs=" + warmupMs + "\n"
                + "measurementMs=" + measurementMs + "\n"
                + "shutdownMs=" + shutdownMs + "\n"
                + "processingMs=" + processingMs + "\n"
                + "runtimeSetupMs=" + runtimeSetupMs + "\n"
                + "worldCopyMs=" + worldCopyMs + "\n"
                + "readyMs=" + readyMs + "\n"
                + "java=" + javaVersion + "\n"
                + "heap=-Xms1G -Xmx1G\n"
                + "gc=G1\n"
                + "seed=gabbro-m2\n"
                + "viewDistance=10\n"
                + "difficulty=2\n"
                + "warmupSeconds=" + warmupSeconds + "\n"
                + "measureSeconds=" + measureSeconds + "\n"
                + "jfr=" + jfr + "\n"
                + "loadedChunkLookup=" + loadedChunkLookup + "\n"
                + "doneNs=" + doneNs + "\n"
                + "gcPauses=" + gcPauses + "\n"
                + "gcPauseMs=" + gcPauseMs + "\n"
                + "gcMaxPauseMs=" + gcMaxPauseMs + "\n"
                + "elapsedMs=" + elapsedMs + "\n"
                + "count=" + count + "\n"
                + "meanMspt=" + meanMspt + "\n"
                + "p50=" + p50 + "\n"
                + "p95=" + p95 + "\n"
                + "p99=" + p99 + "\n"
                + "max=" + max + "\n"
                + "over50ms=" + over50ms + "\n"
                + "tps=" + tps + "\n"
                + "window=" + window + "\n"
                + "meanIntervalMs=" + meanIntervalMs + "\n"
                + "intervalMinusMeanMs=" + intervalMinusMeanMs + "\n"
                + "wallMs=" + wallMs + "\n"
                + "nominalMs=" + nominalMs + "\n"
                + "overshootMs=" + overshootMs + "\n"
                + "lastReturnMs=" + lastReturnMs + "\n"
                + "effectiveTps=" + effectiveTps + "\n";
        BenchmarkRecords.requireResult(text);
        return text;
    }

    String summaryRow() {
        return config + "\t" + scenario + "\t" + run + "\t" + windowIndex + "\t"
                + setupMs + "\t" + startupMs + "\t" + warmupMs + "\t" + measurementMs + "\t"
                + shutdownMs + "\t" + processingMs + "\t" + readyMs + "\t" + doneNs + "\t"
                + gcPauses + "\t" + gcPauseMs + "\t" + gcMaxPauseMs + "\t"
                + elapsedMs + "\t" + count + "\t" + meanMspt + "\t" + p50 + "\t" + p95 + "\t" + p99 + "\t"
                + max + "\t" + over50ms + "\t" + tps + "\t" + meanIntervalMs + "\t" + intervalMinusMeanMs + "\t"
                + wallMs + "\t" + nominalMs + "\t" + overshootMs + "\t" + lastReturnMs + "\t" + effectiveTps + "\t"
                + jfr + "\n";
    }
}

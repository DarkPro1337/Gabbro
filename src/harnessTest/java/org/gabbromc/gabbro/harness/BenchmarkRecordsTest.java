package org.gabbromc.gabbro.harness;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BenchmarkRecordsTest {
    @Test
    void acceptsACompleteInstrumentedResultAndAnExplicitlyUnavailableRun() {
        assertDoesNotThrow(() -> BenchmarkRecords.requireResult(gabbroResult()));
        String plain = gabbroResult()
                .replace("config=gabbro", "config=original")
                .replaceAll("(?m)^(elapsedMs|count|meanMspt|p50|p95|p99|max|over50ms|tps|window|meanIntervalMs|intervalMinusMeanMs|wallMs|nominalMs|overshootMs|lastReturnMs|effectiveTps)=.*$", "$1=n/a")
                .replace("gcPauses=0", "gcPauses=unavailable")
                .replace("gcPauseMs=0.000", "gcPauseMs=unavailable")
                .replace("gcMaxPauseMs=0.000", "gcMaxPauseMs=unavailable");
        assertDoesNotThrow(() -> BenchmarkRecords.requireResult(plain));
    }

    @Test
    void rejectsMalformedAndIncompleteResults() {
        IllegalArgumentException missing = assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkRecords.requireResult(gabbroResult().replace("over50ms=0\n", "")));
        assertTrue(missing.getMessage().contains("over50ms"));

        assertThrows(IllegalArgumentException.class, () -> BenchmarkRecords.requireResult(gabbroResult().replace("meanMspt=10.000", "meanMspt=abc")));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkRecords.requireResult(gabbroResult().replace("p50=10.000", "p50=11.000")));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkRecords.requireResult(gabbroResult().replace("over50ms=0", "over50ms=3")));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkRecords.requireResult(gabbroResult().replace("count=2", "count=0")));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkRecords.requireResult(gabbroResult().replace("wallMs=5000", "wallMs=10")));
        assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkRecords.requireResult(gabbroResult().replace("gcPauses=0", "gcPauses=unavailable")));
        assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkRecords.requireResult(gabbroResult().replace("gcPauseMs=0.000", "gcPauseMs=1.000")));
        assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkRecords.requireResult(gabbroResult().replace("config=gabbro", "config=original").replace("meanMspt=10.000", "meanMspt=0")));
        assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkRecords.requireResult(gabbroResult().replace("startupMs=1000", "startupMs=1001")));
        assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkRecords.requireResult(gabbroResult().replace("setupMs=20", "setupMs=1")));
    }

    private static String gabbroResult() {
        return """
                config=gabbro
                scenario=warm
                run=1
                windowIndex=1
                setupMs=20
                startupMs=1000
                warmupMs=0
                measurementMs=5000
                shutdownMs=2000
                processingMs=1
                runtimeSetupMs=5
                worldCopyMs=5
                readyMs=1000
                warmupSeconds=0
                measureSeconds=1
                jfr=false
                loadedChunkLookup=false
                doneNs=3000
                gcPauses=0
                gcPauseMs=0.000
                gcMaxPauseMs=0.000
                elapsedMs=60
                count=2
                meanMspt=10.000
                p50=10.000
                p95=10.000
                p99=10.000
                max=10.000
                over50ms=0
                tps=20.000
                window=2
                meanIntervalMs=50.000
                intervalMinusMeanMs=40.000
                wallMs=5000
                nominalMs=1000
                overshootMs=4000
                lastReturnMs=60
                effectiveTps=0.400
                """;
    }
}

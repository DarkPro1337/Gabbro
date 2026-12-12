package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class JvmFlagsTest {
    @Test
    void formalGabbroFlagsMatchThePinnedBaseline() {
        assertEquals(
                List.of(
                        "java",
                        "-XX:+UnlockDiagnosticVMOptions",
                        "-XX:-UseBASE64Intrinsics",
                        "-Xms1G",
                        "-Xmx1G",
                        "-XX:+UseG1GC",
                        "-XX:+AlwaysPreTouch",
                        "-Xlog:gc*:file=gc.log:time,uptime,level,tags",
                        "-Dgabbro.bench.warmupSeconds=60",
                        "-Dgabbro.bench.measureSeconds=120"),
                JvmFlags.prefix(Path.of("java"), true, 60, 120, false));
    }

    @Test
    void interactiveAndProfileFlagsDoNotChangeTheHeapOrCollector() {
        List<String> interactive = JvmFlags.prefix(Path.of("java"), false, 60, 120, false);
        assertFalse(interactive.stream().anyMatch(flag -> flag.startsWith("-Dgabbro.bench.")));
        assertEquals(
                List.of(
                        "-XX:+UnlockDiagnosticVMOptions",
                        "-XX:-UseBASE64Intrinsics",
                        "-Xms1G",
                        "-Xmx1G",
                        "-XX:+UseG1GC",
                        "-XX:+AlwaysPreTouch",
                        "-Xlog:gc*:file=gc.log:time,uptime,level,tags"),
                interactive.subList(1, interactive.size()));

        List<String> profile = JvmFlags.flags(true);
        assertEquals(JvmFlags.JFR, profile.get(profile.size() - 1));
        assertEquals(
                "-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -Xms1G -Xmx1G -XX:+UseG1GC "
                        + "-XX:+AlwaysPreTouch -Xlog:gc*:file=gc.log:time,uptime,level,tags "
                        + JvmFlags.JFR,
                JvmFlags.manifestArguments(true));
    }
}

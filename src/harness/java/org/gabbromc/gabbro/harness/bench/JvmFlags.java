package org.gabbromc.gabbro.harness.bench;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Pinned benchmark JVM flags. Formal Gabbro runs add the automatic window properties.
 * Interactive and manual runs omit those properties so the server does not arm a window at startup.
 */
public final class JvmFlags {
    static final String JFR =
            "-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true";

    private JvmFlags() {
    }

    public static List<String> prefix(
            Path javaExecutable,
            boolean automaticWindow,
            long warmupSeconds,
            long measureSeconds,
            boolean jfr) {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable.toString());
        command.addAll(flags(jfr));
        if (automaticWindow) {
            command.add("-Dgabbro.bench.warmupSeconds=" + warmupSeconds);
            command.add("-Dgabbro.bench.measureSeconds=" + measureSeconds);
        }
        return command;
    }

    public static List<String> flags(boolean jfr) {
        List<String> flags = new ArrayList<>();
        flags.add("-XX:+UnlockDiagnosticVMOptions");
        flags.add("-XX:-UseBASE64Intrinsics");
        flags.add("-Xms1G");
        flags.add("-Xmx1G");
        flags.add("-XX:+UseG1GC");
        flags.add("-XX:+AlwaysPreTouch");
        flags.add("-Xlog:gc*:file=gc.log:time,uptime,level,tags");
        if (jfr) {
            flags.add(JFR);
        }
        return flags;
    }

    public static String manifestArguments(boolean jfr) {
        return String.join(" ", flags(jfr));
    }
}

package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Records native libraries and display sockets of one headless client process.
 * GLFW and LWJGL class initialization may still map their own JNI libraries.
 * A window, OpenGL context, X11 socket, or software rasterizer is a failed invariant.
 * Missing or unreadable {@code /proc} files are unavailable inspection, not a clean result.
 * Each snapshot is sampled diagnostic evidence, not exhaustive proof of all native activity.
 */
final class HeadlessNativeMaps {
    private HeadlessNativeMaps() {
    }

    static Snapshot capture(long pid) {
        return capture(Path.of("/proc"), pid);
    }

    static Snapshot capture(Path procRoot, long pid) {
        if (pid <= 0) {
            return Snapshot.unavailable(pid, "client pid is missing");
        }
        Path process = procRoot.resolve(Long.toString(pid));
        Inspection maps = mappedSonames(process.resolve("maps"));
        if (!maps.ok) {
            return Snapshot.unavailable(pid, maps.problem);
        }
        Inspection sockets = displaySockets(process, procRoot);
        if (!sockets.ok) {
            return Snapshot.unavailable(pid, sockets.problem);
        }
        Inspection environment = displayEnvironment(process.resolve("environ"));
        if (!environment.ok) {
            return Snapshot.unavailable(pid, environment.problem);
        }
        return new Snapshot(pid, maps.values, sockets.values, environment.values, true, "");
    }

    static String render(String phase, Snapshot snapshot) {
        StringBuilder text = new StringBuilder();
        text.append("phase=").append(phase).append('\n');
        text.append("pid=").append(snapshot.pid).append('\n');
        text.append("inspection=").append(snapshot.inspectionOk ? "ok" : "unavailable").append('\n');
        if (!snapshot.inspectionOk) {
            text.append("inspectionProblem=").append(snapshot.inspectionProblem).append('\n');
        }
        text.append("mapped=").append(join(snapshot.sonames)).append('\n');
        text.append("displaySockets=").append(join(snapshot.sockets)).append('\n');
        text.append("displayEnvironment=").append(join(snapshot.environment)).append('\n');
        text.append("glfwMapped=").append(containsToken(snapshot.sonames, "libglfw")).append('\n');
        text.append("openalMapped=").append(containsToken(snapshot.sonames, "openal")).append('\n');
        text.append("softwareRasterizer=").append(softwareRasterizer(snapshot.sonames)).append('\n');
        return text.toString();
    }

    static String problem(Snapshot snapshot) {
        if (snapshot.pid <= 0) {
            return "headless-native: client pid is missing";
        }
        if (!snapshot.inspectionOk) {
            return "headless-native: inspection unavailable: " + snapshot.inspectionProblem;
        }
        if (!snapshot.sockets.isEmpty()) {
            return "headless-native: display socket " + join(snapshot.sockets);
        }
        if (!snapshot.environment.isEmpty()) {
            return "headless-native: display environment " + join(snapshot.environment);
        }
        if (softwareRasterizer(snapshot.sonames)) {
            return "headless-native: software rasterizer mapped";
        }
        return "";
    }

    static String evidenceProblem(String maps) {
        if (maps == null || maps.isBlank()) {
            return "headless-native";
        }
        Map<String, Map<String, String>> phases = parsePhases(maps);
        for (String phase : phases()) {
            Map<String, String> fields = phases.get(phase);
            if (fields == null) {
                return "headless-native";
            }
            String problem = phaseProblem(fields);
            if (!problem.isEmpty()) {
                return "headless-native";
            }
        }
        return "";
    }

    static String phaseProblem(Map<String, String> fields) {
        if (fields == null || fields.isEmpty()) {
            return "missing";
        }
        if (!"ok".equals(fields.get("inspection"))) {
            return "inspection";
        }
        if (!fields.containsKey("displaySockets") || fields.get("displaySockets").isBlank()) {
            return "displaySockets";
        }
        if (!"none".equals(fields.get("displaySockets"))) {
            return "displaySockets";
        }
        if (!fields.containsKey("displayEnvironment") || fields.get("displayEnvironment").isBlank()) {
            return "displayEnvironment";
        }
        if (!"none".equals(fields.get("displayEnvironment"))) {
            return "displayEnvironment";
        }
        if (!"false".equals(fields.get("softwareRasterizer"))) {
            return "softwareRasterizer";
        }
        return "";
    }

    static Map<String, Map<String, String>> parsePhases(String maps) {
        Map<String, Map<String, String>> phases = new LinkedHashMap<>();
        Map<String, String> current = null;
        String phase = null;
        for (String line : maps.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            int split = line.indexOf('=');
            if (split <= 0) {
                continue;
            }
            String key = line.substring(0, split);
            String value = line.substring(split + 1);
            if ("phase".equals(key)) {
                phase = value;
                current = new LinkedHashMap<>();
                phases.put(phase, current);
                current.put(key, value);
                continue;
            }
            if (current != null) {
                current.put(key, value);
            }
        }
        return phases;
    }

    static Inspection mappedSonames(Path maps) {
        Set<String> names = new TreeSet<>();
        if (!Files.isRegularFile(maps)) {
            return Inspection.failed("maps file is missing");
        }
        try {
            for (String line : Files.readAllLines(maps, StandardCharsets.UTF_8)) {
                String path = mappedPath(line);
                if (path.isEmpty()) {
                    continue;
                }
                String file = Path.of(path).getFileName().toString();
                if (file.endsWith(".so") || file.contains(".so.")) {
                    names.add(file);
                }
            }
        } catch (IOException exception) {
            return Inspection.failed("maps file is unreadable");
        }
        return Inspection.ok(names);
    }

    static Inspection displaySockets(Path process, Path procRoot) {
        Path fd = process.resolve("fd");
        if (!Files.isDirectory(fd)) {
            return Inspection.failed("fd directory is missing");
        }
        Map<String, String> unixPaths;
        try {
            unixPaths = unixSocketPaths(process, procRoot);
        } catch (IOException exception) {
            return Inspection.failed("unix socket table is unreadable");
        }
        Set<String> found = new TreeSet<>();
        try (DirectoryStream<Path> listing = Files.newDirectoryStream(fd)) {
            for (Path entry : listing) {
                String target;
                try {
                    target = Files.readSymbolicLink(entry).toString();
                } catch (IOException exception) {
                    return Inspection.failed("fd symlink is unreadable");
                }
                String inode = socketInode(target);
                if (inode != null) {
                    String path = unixPaths.get(inode);
                    if (path != null && displayPath(path)) {
                        found.add(path);
                    }
                    continue;
                }
                if (displayPath(target)) {
                    found.add(target);
                }
            }
        } catch (IOException exception) {
            return Inspection.failed("fd directory is unreadable");
        }
        return Inspection.ok(found);
    }

    static Map<String, String> unixSocketPaths(Path process, Path procRoot) throws IOException {
        Path processUnix = process.resolve("net").resolve("unix");
        Path rootUnix = procRoot.resolve("net").resolve("unix");
        Path table = Files.isRegularFile(processUnix) ? processUnix : rootUnix;
        if (!Files.isRegularFile(table)) {
            throw new IOException("unix socket table is missing");
        }
        return parseUnixTable(Files.readString(table, StandardCharsets.UTF_8));
    }

    static Map<String, String> parseUnixTable(String text) {
        Map<String, String> paths = new LinkedHashMap<>();
        String[] lines = text.split("\\R");
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].trim();
            if (line.isEmpty() || index == 0 && line.startsWith("Num")) {
                continue;
            }
            String[] parts = line.split("\\s+");
            if (parts.length < 7) {
                continue;
            }
            String inode = parts[6];
            String path = parts.length >= 8 ? parts[7] : "";
            if (!inode.isBlank()) {
                paths.put(inode, path);
            }
        }
        return paths;
    }

    static String socketInode(String target) {
        if (target == null || !target.startsWith("socket:[") || !target.endsWith("]")) {
            return null;
        }
        String inode = target.substring("socket:[".length(), target.length() - 1);
        return inode.isBlank() ? null : inode;
    }

    static boolean displayPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.contains("x11")
                || lower.contains("wayland")
                || lower.contains("/tmp/.x11-unix")
                || lower.contains("x11-unix");
    }

    static Inspection displayEnvironment(Path environ) {
        Set<String> found = new TreeSet<>();
        if (!Files.isRegularFile(environ)) {
            return Inspection.failed("environ file is missing");
        }
        try {
            String text = Files.readString(environ, StandardCharsets.ISO_8859_1);
            for (String entry : text.split("\0")) {
                if (entry.startsWith("DISPLAY=") && entry.length() > "DISPLAY=".length()) {
                    found.add(entry);
                }
                if (entry.startsWith("WAYLAND_DISPLAY=") && entry.length() > "WAYLAND_DISPLAY=".length()) {
                    found.add(entry);
                }
            }
        } catch (IOException exception) {
            return Inspection.failed("environ file is unreadable");
        }
        return Inspection.ok(found);
    }

    static boolean supportedPlatform(String osName, String osArch) {
        String name = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        String arch = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        return name.contains("linux") && ("amd64".equals(arch) || "x86_64".equals(arch));
    }

    static void requireSupportedPlatform() {
        if (!supportedPlatform(System.getProperty("os.name"), System.getProperty("os.arch"))) {
            throw new IllegalStateException(
                    "The headless backend requires Linux x86_64. This JVM is "
                            + System.getProperty("os.name")
                            + " "
                            + System.getProperty("os.arch")
                            + ". No client was launched.");
        }
    }

    private static String mappedPath(String line) {
        int slash = line.indexOf('/');
        if (slash < 0) {
            return "";
        }
        return line.substring(slash).trim();
    }

    private static boolean softwareRasterizer(Set<String> sonames) {
        for (String name : sonames) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("llvmpipe") || lower.contains("swrast") || lower.contains("softpipe")) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsToken(Set<String> sonames, String token) {
        for (String name : sonames) {
            if (name.toLowerCase(Locale.ROOT).contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static String join(Set<String> values) {
        if (values == null || values.isEmpty()) {
            return "none";
        }
        return String.join(",", values);
    }

    static final class Snapshot {
        final long pid;
        final Set<String> sonames;
        final Set<String> sockets;
        final Set<String> environment;
        final boolean inspectionOk;
        final String inspectionProblem;

        Snapshot(
                long pid,
                Set<String> sonames,
                Set<String> sockets,
                Set<String> environment,
                boolean inspectionOk,
                String inspectionProblem) {
            this.pid = pid;
            this.sonames = Set.copyOf(sonames);
            this.sockets = Set.copyOf(sockets);
            this.environment = Set.copyOf(environment);
            this.inspectionOk = inspectionOk;
            this.inspectionProblem = inspectionProblem == null ? "" : inspectionProblem;
        }

        Snapshot(long pid, Set<String> sonames, Set<String> sockets, Set<String> environment) {
            this(pid, sonames, sockets, environment, true, "");
        }

        static Snapshot unavailable(long pid, String problem) {
            return new Snapshot(pid, Set.of(), Set.of(), Set.of(), false, problem);
        }
    }

    static final class Inspection {
        final boolean ok;
        final String problem;
        final Set<String> values;

        private Inspection(boolean ok, String problem, Set<String> values) {
            this.ok = ok;
            this.problem = problem;
            this.values = values;
        }

        static Inspection ok(Set<String> values) {
            return new Inspection(true, "", values);
        }

        static Inspection failed(String problem) {
            return new Inspection(false, problem, Set.of());
        }
    }

    static List<String> phases() {
        List<String> phases = new ArrayList<>();
        phases.add("startup");
        phases.add("ready");
        phases.add("prepared");
        phases.add("opened");
        phases.add("completed");
        return phases;
    }

    static Set<String> unionMapped(List<Snapshot> snapshots) {
        Set<String> names = new LinkedHashSet<>();
        for (Snapshot snapshot : snapshots) {
            names.addAll(snapshot.sonames);
        }
        return names;
    }
}

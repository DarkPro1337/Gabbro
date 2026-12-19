package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Records native libraries and display sockets of one headless client process.
 * GLFW and LWJGL class initialization may still map their own JNI libraries.
 * A window, OpenGL context, X11 socket, or software rasterizer is a failed invariant.
 */
final class HeadlessNativeMaps {
    private HeadlessNativeMaps() {
    }

    static Snapshot capture(long pid) {
        Set<String> sonames = mappedSonames(pid);
        Set<String> sockets = displaySockets(pid);
        Set<String> environment = displayEnvironment(pid);
        return new Snapshot(pid, sonames, sockets, environment);
    }

    static String render(String phase, Snapshot snapshot) {
        StringBuilder text = new StringBuilder();
        text.append("phase=").append(phase).append('\n');
        text.append("pid=").append(snapshot.pid).append('\n');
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

    static Set<String> mappedSonames(long pid) {
        Path maps = Path.of("/proc", Long.toString(pid), "maps");
        Set<String> names = new TreeSet<>();
        if (!Files.isRegularFile(maps)) {
            return names;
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
            return names;
        }
        return names;
    }

    static Set<String> displaySockets(long pid) {
        Path fd = Path.of("/proc", Long.toString(pid), "fd");
        Set<String> found = new TreeSet<>();
        if (!Files.isDirectory(fd)) {
            return found;
        }
        try (DirectoryStream<Path> listing = Files.newDirectoryStream(fd)) {
            for (Path entry : listing) {
                String target;
                try {
                    target = Files.readSymbolicLink(entry).toString();
                } catch (IOException exception) {
                    continue;
                }
                String lower = target.toLowerCase(Locale.ROOT);
                if (lower.contains("x11")
                        || lower.contains("wayland")
                        || lower.contains("/tmp/.x11-unix")
                        || lower.contains("x11-unix")) {
                    found.add(target);
                }
            }
        } catch (IOException exception) {
            return found;
        }
        return found;
    }

    static Set<String> displayEnvironment(long pid) {
        Path environ = Path.of("/proc", Long.toString(pid), "environ");
        Set<String> found = new TreeSet<>();
        if (!Files.isRegularFile(environ)) {
            return found;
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
            return found;
        }
        return found;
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

        Snapshot(long pid, Set<String> sonames, Set<String> sockets, Set<String> environment) {
            this.pid = pid;
            this.sonames = Set.copyOf(sonames);
            this.sockets = Set.copyOf(sockets);
            this.environment = Set.copyOf(environment);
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

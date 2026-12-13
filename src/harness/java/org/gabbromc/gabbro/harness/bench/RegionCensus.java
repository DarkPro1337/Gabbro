package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Region files present before and after a run. A new file is unexpected generation. */
final class RegionCensus {
    private RegionCensus() {
    }

    static Map<String, String> snapshot(Path world) {
        Map<String, String> files = new TreeMap<>();
        if (!Files.isDirectory(world)) {
            return files;
        }
        try (Stream<Path> walk = Files.walk(world)) {
            walk.filter(path -> path.getFileName().toString().endsWith(".mcr")).forEach(path -> {
                String relative = world.relativize(path).toString().replace('\\', '/');
                files.put(relative, BenchmarkFiles.sha256(path));
            });
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read region files under " + world);
        }
        return files;
    }

    static Comparison compare(Map<String, String> before, Path world) {
        Map<String, String> after = snapshot(world);
        int created = 0;
        int changed = 0;
        StringBuilder detail = new StringBuilder();
        for (Map.Entry<String, String> entry : after.entrySet()) {
            String previous = before.get(entry.getKey());
            if (previous == null) {
                created++;
                detail.append("created ").append(entry.getKey()).append('\n');
            } else if (!previous.equals(entry.getValue())) {
                changed++;
                detail.append("rewritten ").append(entry.getKey()).append('\n');
            }
        }
        for (String name : before.keySet()) {
            if (!after.containsKey(name)) {
                detail.append("missing ").append(name).append('\n');
            }
        }
        if (detail.length() == 0) {
            detail.append("unchanged\n");
        }
        return new Comparison(created, changed, detail.toString(), after.size());
    }

    static final class Comparison {
        final int created;
        final int changed;
        final String detail;
        final int files;

        Comparison(int created, int changed, String detail, int files) {
            this.created = created;
            this.changed = changed;
            this.detail = detail;
            this.files = files;
        }
    }

    static Map<String, String> copyOf(Map<String, String> snapshot) {
        return new LinkedHashMap<>(snapshot);
    }
}

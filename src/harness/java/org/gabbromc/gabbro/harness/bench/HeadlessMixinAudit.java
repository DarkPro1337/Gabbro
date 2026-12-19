package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks that headless mixins fail closed against the pinned BTA client and LWJGL jars.
 * Mixin cannot inject a native method, so a native target is a failed audit.
 * This is a static name and descriptor check. It does not prove that Mixin applied
 * a hook at runtime, that the dummy window replaced GLFW, or that a remaining
 * native call is unreachable.
 */
public final class HeadlessMixinAudit {
    private static final Pattern MIXIN_VALUE = Pattern.compile("@Mixin\\(\\s*value\\s*=\\s*([A-Za-z0-9_$.]+)\\.class");
    private static final Pattern MIXIN_TARGET = Pattern.compile("@Mixin\\(\\s*targets\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern INJECT_METHOD = Pattern.compile("method\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern REQUIRE = Pattern.compile("require\\s*=\\s*(\\d+)");
    private static final Pattern IMPORT = Pattern.compile("import\\s+([A-Za-z0-9_.]+);");

    private HeadlessMixinAudit() {
    }

    public static void main(String[] args) throws Exception {
        Path projectDir = Path.of(args.length == 0 ? "." : args[0]);
        List<String> problems = problems(projectDir, true);
        if (!problems.isEmpty()) {
            for (String problem : problems) {
                System.err.println(problem);
            }
            throw new IllegalStateException("Headless mixin audit failed with " + problems.size() + " problem(s)");
        }
        System.out.println("Headless mixin targets match the pinned BTA and LWJGL jars");
    }

    static List<String> problems(Path projectDir, boolean requireJars) throws IOException {
        List<String> problems = new ArrayList<>();
        Path mixinDir = projectDir.resolve("src/testkit/java/org/gabbromc/gabbro/testkit/client/mixin");
        Path mixinsJson = projectDir.resolve("src/testkit/resources/gabbro-testkit.mixins.json");
        problems.addAll(sourceProblems(mixinDir, mixinsJson));
        Path vanilla = projectDir.resolve("upstream/jars/minecraft.b1.7.3.client.jar");
        Path overlay = projectDir.resolve("upstream/jars/bta.v8.0.1.client.jar");
        Path instanceZip = projectDir.resolve("upstream/babric/8.0.1/bta_fabric_instance_8.0.1.zip");
        if (!Files.isRegularFile(vanilla) || !Files.isRegularFile(overlay) || !Files.isRegularFile(instanceZip)) {
            if (requireJars) {
                problems.add("Pinned BTA, Minecraft, or instance jars are missing for the headless mixin audit");
            }
            return problems;
        }
        HeadlessLibraries.Resolved resolved;
        try {
            resolved = HeadlessLibraries.ensure(projectDir, instanceZip, vanilla, overlay);
        } catch (Exception exception) {
            problems.add("Headless mixin audit could not prepare the launcher classpath: "
                    + (exception.getMessage() == null ? exception.toString() : exception.getMessage()));
            return problems;
        }
        if (!HeadlessGameJar.current(resolved.gameJar, vanilla, overlay)) {
            problems.add("Merged game JAR failed integrity verification before the mixin audit");
            return problems;
        }
        problems.addAll(targetProblems(mixinDir, HeadlessClientLaunch.classpath(resolved, resolved.gameJar)));
        return problems;
    }

    static List<String> sourceProblems(Path mixinDir, Path mixinsJson) throws IOException {
        List<String> problems = new ArrayList<>();
        String json = Files.readString(mixinsJson, StandardCharsets.UTF_8);
        if (!json.contains("\"required\": true") || !json.contains("\"defaultRequire\": 1")) {
            problems.add("gabbro-testkit.mixins.json must keep required=true and defaultRequire=1");
        }
        if (!json.contains("\"plugin\": \"org.gabbromc.gabbro.testkit.client.mixin.HeadlessMixinPlugin\"")) {
            problems.add("gabbro-testkit.mixins.json must isolate headless mixins with HeadlessMixinPlugin");
        }
        try (Stream<Path> listing = Files.list(mixinDir)) {
            for (Path file : listing.filter(path -> path.getFileName().toString().startsWith("Headless")
                    && path.getFileName().toString().endsWith("Mixin.java")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                if (text.contains("require = 0") || text.contains("require=0")) {
                    problems.add(file.getFileName() + " still has require=0");
                }
                Matcher inject = Pattern.compile("@(Inject|Redirect)\\(").matcher(text);
                int hooks = 0;
                while (inject.find()) {
                    hooks++;
                }
                Matcher require = REQUIRE.matcher(text);
                int required = 0;
                while (require.find()) {
                    required++;
                    if (!"1".equals(require.group(1))) {
                        problems.add(file.getFileName() + " has require=" + require.group(1));
                    }
                }
                if (hooks > 0 && required < hooks) {
                    problems.add(file.getFileName() + " has a hook without require=1");
                }
                String simple = file.getFileName().toString().replace(".java", "");
                if (!json.contains("\"" + simple) && !text.contains("static class")) {
                    problems.add(simple + " is missing from gabbro-testkit.mixins.json");
                }
            }
        }
        return problems;
    }

    static List<String> targetProblems(Path mixinDir, String classpath) throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, String> cache = new LinkedHashMap<>();
        try (Stream<Path> listing = Files.list(mixinDir)) {
            for (Path file : listing.filter(path -> path.getFileName().toString().startsWith("Headless")
                    && path.getFileName().toString().endsWith("Mixin.java")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                Map<String, String> imports = imports(text);
                Matcher mixin = Pattern.compile(
                        "@Mixin\\(\\s*(?:value\\s*=\\s*([A-Za-z0-9_$.]+)\\.class|targets\\s*=\\s*\"([^\"]+)\")")
                        .matcher(text);
                List<int[]> ranges = new ArrayList<>();
                List<String> targets = new ArrayList<>();
                while (mixin.find()) {
                    ranges.add(new int[] {mixin.start(), mixin.end()});
                    targets.add(mixin.group(1) != null ? resolve(mixin.group(1), imports) : mixin.group(2));
                }
                for (int index = 0; index < targets.size(); index++) {
                    int from = ranges.get(index)[1];
                    int to = index + 1 < ranges.size() ? ranges.get(index + 1)[0] : text.length();
                    String block = text.substring(from, to);
                    String target = targets.get(index);
                    Matcher method = INJECT_METHOD.matcher(block);
                    while (method.find()) {
                        String descriptor = method.group(1);
                        if (!descriptor.contains("(")) {
                            continue;
                        }
                        String javap = javap(cache, classpath, target);
                        String problem = match(target, descriptor, javap);
                        if (!problem.isEmpty()) {
                            problems.add(file.getFileName() + ": " + problem);
                        }
                    }
                }
            }
        }
        return problems;
    }

    private static String match(String target, String method, String javap) {
        int split = method.indexOf('(');
        String name = method.substring(0, split);
        String descriptor = method.substring(split);
        String[] lines = javap.split("\\R");
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].trim();
            if (!Pattern.compile("(^|\\s)" + Pattern.quote(name) + "\\(").matcher(line).find()) {
                continue;
            }
            if (index + 1 >= lines.length || !lines[index + 1].contains("descriptor: " + descriptor)) {
                continue;
            }
            if (line.contains(" native ")) {
                return target + "." + method + " is native and cannot be a Mixin inject target";
            }
            return "";
        }
        return target + "." + method + " is missing from the pinned jars";
    }

    private static String javap(Map<String, String> cache, String classpath, String target) {
        return cache.computeIfAbsent(target, ignored -> {
            try {
                Process process = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "javap").toString(),
                        "-p",
                        "-s",
                        "-classpath",
                        classpath,
                        target)
                        .redirectErrorStream(true)
                        .start();
                String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                if (process.waitFor() != 0) {
                    return output;
                }
                return output;
            } catch (Exception exception) {
                return exception.getMessage() == null ? "javap failed" : exception.getMessage();
            }
        });
    }

    private static Map<String, String> imports(String text) {
        Map<String, String> imports = new LinkedHashMap<>();
        Matcher matcher = IMPORT.matcher(text);
        while (matcher.find()) {
            String name = matcher.group(1);
            imports.put(name.substring(name.lastIndexOf('.') + 1), name);
        }
        return imports;
    }

    private static String resolve(String name, Map<String, String> imports) {
        if (name.contains(".")) {
            return name;
        }
        return imports.getOrDefault(name, name);
    }
}

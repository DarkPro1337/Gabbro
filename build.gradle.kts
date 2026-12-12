import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.TimeUnit
import java.util.jar.JarFile
import java.util.zip.ZipFile
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources

group = "org.gabbromc"
version = "0.0.1-SNAPSHOT"

plugins {
    java
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.encoding = "UTF-8"
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

val harnessSource = sourceSets.create("harness")
val harnessTestSource = sourceSets.create("harnessTest")

sourceSets.named("main") {
    compileClasspath += harnessSource.output
    runtimeClasspath += harnessSource.output
}

sourceSets.named("harnessTest") {
    compileClasspath += harnessSource.output
    runtimeClasspath += harnessSource.output
}

val upstreamLockFile = layout.projectDirectory.file("upstream.lock")
val babricLockFile = layout.projectDirectory.file("babric.lock")

fun loadProperties(file: File): Properties {
    val properties = Properties()
    file.reader(Charsets.UTF_8).use { properties.load(it) }
    return properties
}

fun requireProperty(properties: Properties, key: String): String {
    val value = properties.getProperty(key)?.trim().orEmpty()
    if (value.isEmpty()) {
        throw GradleException("$key is missing")
    }
    return value
}

val upstreamProperties = loadProperties(upstreamLockFile.asFile)
val babricProperties = loadProperties(babricLockFile.asFile)
val upstreamJar = layout.projectDirectory.file(requireProperty(upstreamProperties, "path"))
val babricZip = layout.projectDirectory.file(requireProperty(babricProperties, "zip-path"))

dependencies {
    compileOnly(files(upstreamJar))
    compileOnly(libs.fabric.loader) {
        isTransitive = false
    }
    compileOnly(libs.sponge.mixin) {
        isTransitive = false
    }
    compileOnly(libs.slf4j.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    "harnessTestImplementation"(platform(libs.junit.bom))
    "harnessTestImplementation"(libs.junit.jupiter)
    "harnessTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

tasks.named<ProcessResources>("processResources") {
    val modVersion = project.version.toString()
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") {
        expand("version" to modVersion)
    }
}

tasks.named<Jar>("jar") {
    from(harnessSource.output) {
        include("org/gabbromc/gabbro/TickStats*.class")
        include("org/gabbromc/gabbro/MeasurementWindow.class")
    }
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn("verifyUpstream")
}

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input -> digestFile(digest, input) }
    return hex(digest)
}

fun sha256(zip: ZipFile, entryName: String): String {
    val entry = zip.getEntry(entryName) ?: throw GradleException("Babric zip is missing $entryName")
    val digest = MessageDigest.getInstance("SHA-256")
    zip.getInputStream(entry).use { input -> digestFile(digest, input) }
    return hex(digest)
}

fun digestFile(digest: MessageDigest, input: InputStream) {
    val buffer = ByteArray(1024 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) {
            break
        }
        digest.update(buffer, 0, read)
    }
}

fun hex(digest: MessageDigest): String = digest.digest().joinToString("") { "%02x".format(it) }

fun requireHash(file: File, expected: String, label: String) {
    if (!file.isFile) {
        throw GradleException("$label not found at ${file.absolutePath}")
    }
    val actual = sha256(file)
    if (actual != expected.lowercase()) {
        throw GradleException("$label SHA-256 $actual does not match $expected")
    }
}

fun withRunChecks(action: (Class<*>) -> Unit) {
    val urls = harnessSource.output.classesDirs.files.map { it.toURI().toURL() }.toTypedArray()
    val loader = URLClassLoader(urls, Thread.currentThread().contextClassLoader)
    var failure: String? = null
    try {
        val type = loader.loadClass("org.gabbromc.gabbro.harness.RunChecks")
        try {
            action(type)
        } catch (invocation: InvocationTargetException) {
            failure = invocation.targetException.message ?: invocation.targetException.toString()
        }
    } finally {
        loader.close()
    }
    if (failure != null) {
        throw GradleException(failure)
    }
}

fun call(type: Class<*>, method: String, vararg args: String) {
    val types = Array(args.size) { String::class.java }
    type.getMethod(method, *types).invoke(null, *args)
}

fun callBoolean(type: Class<*>, method: String, arg: String): Boolean {
    return type.getMethod(method, String::class.java).invoke(null, arg) as Boolean
}

fun callHarness(className: String, method: String, vararg args: String): String {
    val urls = harnessSource.output.classesDirs.files.map { it.toURI().toURL() }.toTypedArray()
    val loader = URLClassLoader(urls, Thread.currentThread().contextClassLoader)
    try {
        val type = loader.loadClass(className)
        val types = Array(args.size) { String::class.java }
        return type.getMethod(method, *types).invoke(null, *args)?.toString() ?: ""
    } catch (invocation: InvocationTargetException) {
        throw GradleException(invocation.targetException.message ?: invocation.targetException.toString())
    } finally {
        loader.close()
    }
}

val verifyUpstream = tasks.register("verifyUpstream") {
    group = "verification"
    description = "Checks the local BTA server JAR against upstream.lock."
    inputs.file(upstreamLockFile)
    inputs.file(upstreamJar)
    doLast {
        val properties = loadProperties(upstreamLockFile.asFile)
        val expectedSize = requireProperty(properties, "size").toLong()
        val expectedHash = requireProperty(properties, "sha256").lowercase()
        val expectedMainClass = requireProperty(properties, "main-class")
        val expectedVersion = requireProperty(properties, "implementation-version")
        if (!Regex("[0-9a-f]{64}").matches(expectedHash)) {
            throw GradleException("upstream.lock sha256 must be 64 hexadecimal characters")
        }
        val jar = upstreamJar.asFile
        if (!jar.isFile) {
            throw GradleException(
                "Upstream JAR not found at ${jar.absolutePath}. Place the supplied BTA 8.0.1 server JAR there. This build does not download it.",
            )
        }
        if (jar.length() != expectedSize) {
            throw GradleException("Upstream JAR size ${jar.length()} does not match upstream.lock size $expectedSize")
        }
        requireHash(jar, expectedHash, "Upstream JAR")
        JarFile(jar).use { jarFile ->
            val attributes = jarFile.manifest?.mainAttributes
                ?: throw GradleException("Upstream JAR has no manifest")
            val mainClass = attributes.getValue("Main-Class")
            val implementationVersion = attributes.getValue("Implementation-Version")
            if (mainClass != expectedMainClass) {
                throw GradleException("Upstream JAR Main-Class '$mainClass' does not match upstream.lock '$expectedMainClass'")
            }
            if (implementationVersion != expectedVersion) {
                throw GradleException(
                    "Upstream JAR Implementation-Version '$implementationVersion' does not match upstream.lock '$expectedVersion'",
                )
            }
        }
        logger.lifecycle("Verified ${jar.name}: $expectedSize bytes, SHA-256 $expectedHash, $expectedMainClass, version $expectedVersion")
    }
}

val verifyBabric = tasks.register("verifyBabric") {
    group = "verification"
    description = "Checks the Babric zip, then the launch, loader, mixin, and bundled server entries inside it."
    inputs.file(babricLockFile)
    inputs.file(babricZip)
    dependsOn(verifyUpstream, "compileHarnessJava")
    doLast {
        val properties = loadProperties(babricLockFile.asFile)
        val zip = babricZip.asFile
        val expectedZipSize = requireProperty(properties, "zip-size").toLong()
        if (!zip.isFile) {
            throw GradleException(
                "Babric distribution not found at ${zip.absolutePath}. Download ${requireProperty(properties, "source-url")} and leave it there. This build does not download it.",
            )
        }
        if (zip.length() != expectedZipSize) {
            throw GradleException("Babric zip size ${zip.length()} does not match babric.lock size $expectedZipSize")
        }
        requireHash(zip, requireProperty(properties, "zip-sha256"), "Babric distribution")
        ZipFile(zip).use { archive ->
            withRunChecks { checks ->
                val entries = archive.entries()
                while (entries.hasMoreElements()) {
                    call(checks, "requireSafeZipEntry", entries.nextElement().name)
                }
            }
            val checks = listOf(
                requireProperty(properties, "launch-jar") to requireProperty(properties, "launch-jar-sha256"),
                requireProperty(properties, "loader-jar") to requireProperty(properties, "loader-jar-sha256"),
                requireProperty(properties, "mixin-jar") to requireProperty(properties, "mixin-jar-sha256"),
                "server.jar" to requireProperty(properties, "server-jar-sha256"),
            )
            checks.forEach { (entry, expected) ->
                val actual = sha256(archive, entry)
                if (actual != expected.lowercase()) {
                    throw GradleException("Babric zip entry $entry SHA-256 $actual does not match $expected")
                }
            }
        }
        requireHash(upstreamJar.asFile, requireProperty(properties, "server-jar-sha256"), "Pinned upstream JAR")
        logger.lifecycle(
            "Verified Babric zip ${requireProperty(properties, "version")} and pinned server JAR ${requireProperty(properties, "server-jar-sha256")}",
        )
    }
}

val gabbroJar = tasks.named<Jar>("jar")

val verifyGabbroJar = tasks.register("verifyGabbroJar") {
    group = "verification"
    description = "Fails if the Gabbro jar contains upstream classes, nested archives, or other unexpected entries."
    dependsOn(gabbroJar, "compileHarnessJava")
    doLast {
        val jar = gabbroJar.get().archiveFile.get().asFile
        withRunChecks { checks ->
            JarFile(jar).use { jarFile ->
                val entries = jarFile.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val embeddedZip = if (entry.isDirectory) {
                        false
                    } else {
                        jarFile.getInputStream(entry).use { input ->
                            val header = ByteArray(4)
                            val read = input.read(header)
                            read == 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() && header[2] == 3.toByte() && header[3] == 4.toByte()
                        }
                    }
                    call(checks, "requireModEntry", entry.name, embeddedZip.toString())
                }
            }
        }
        logger.lifecycle("Verified ${jar.name} contains only Gabbro classes and mod metadata")
    }
}

val harnessTestTask = tasks.register<Test>("harnessTest") {
    group = "verification"
    description = "Runs tick, log, and artifact checks that do not need the BTA JAR."
    testClassesDirs = harnessTestSource.output.classesDirs
    classpath = harnessTestSource.runtimeClasspath
    useJUnitPlatform()
}

tasks.named("check") {
    dependsOn(verifyUpstream, verifyBabric, verifyGabbroJar, harnessTestTask)
}

val serverJavaProperty = providers.gradleProperty("gabbro.server.java").orElse(
    providers.environmentVariable("GABBRO_SERVER_JAVA"),
)
val serverLauncher = extensions.getByType(org.gradle.jvm.toolchain.JavaToolchainService::class.java).launcherFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}

fun resolveServerJava(configured: String?): File {
    if (!configured.isNullOrBlank()) {
        val executable = file(configured)
        if (!executable.isFile) {
            throw GradleException("gabbro.server.java does not point at a java executable: ${executable.absolutePath}")
        }
        val major = javaMajor(executable)
        if (major == null || major < 17) {
            throw GradleException("gabbro.server.java must be Java 17 or newer. Detected: ${major ?: "unknown"}")
        }
        return executable
    }
    return serverLauncher.get().executablePath.asFile
}

fun javaMajor(executable: File): Int? {
    val process = ProcessBuilder(executable.absolutePath, "-version")
        .redirectErrorStream(true)
        .start()
    val text = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(15, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return null
    }
    return Regex("""version "(\d+)""").find(text)?.groupValues?.get(1)?.toInt()
}

fun readIfExists(file: File): String {
    if (!file.isFile) {
        return ""
    }
    return file.readText(Charsets.UTF_8)
}

fun tail(text: String): String = text.lineSequence().toList().takeLast(40).joinToString("\n")

fun resetLog(logFile: File) {
    logFile.parentFile.mkdirs()
    if (logFile.exists() && !logFile.delete()) {
        throw GradleException("Could not remove stale log ${logFile.absolutePath}")
    }
}

fun destroyServer(process: Process) {
    if (!process.isAlive) {
        return
    }
    process.destroy()
    if (!process.waitFor(5, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        process.waitFor(5, TimeUnit.SECONDS)
    }
}

fun prepareServerProperties(workDir: File, port: String, disableAutosave: Boolean) {
    val propertiesFile = workDir.resolve("server.properties")
    if (!propertiesFile.exists()) {
        val autosave = if (disableAutosave) "\nautosaveInterval=0" else ""
        propertiesFile.writeText(
            """
            server-ip=127.0.0.1
            online-mode=false
            level-seed=gabbro-m0
            server-port=$port
            """.trimIndent() + autosave + "\n",
        )
        return
    }
    val lines = propertiesFile.readLines().toMutableList()
    fun upsert(key: String, value: String) {
        val index = lines.indexOfFirst { it.trimStart().startsWith("$key=") }
        val line = "$key=$value"
        if (index >= 0) {
            lines[index] = line
        } else {
            lines += line
        }
    }
    upsert("server-ip", "127.0.0.1")
    upsert("server-port", port)
    if (disableAutosave) {
        upsert("autosaveInterval", "0")
    }
    propertiesFile.writeText(lines.joinToString("\n").trimEnd() + "\n")
}

fun stopAfterReady(process: Process, logFile: File, settleSeconds: Long) {
    try {
        val readyDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180)
        var ready = false
        while (System.nanoTime() < readyDeadline) {
            if (!process.isAlive) {
                throw GradleException("Server exited before it was ready. See ${logFile.absolutePath}")
            }
            val logText = readIfExists(logFile)
            if (logText.contains("FAILED TO BIND TO PORT")) {
                throw GradleException("Server failed to bind its port. See ${logFile.absolutePath}")
            }
            if (logText.contains("Done (")) {
                ready = true
                break
            }
            Thread.sleep(400)
        }
        if (!ready) {
            throw GradleException("Server did not report ready within 180s. See ${logFile.absolutePath}")
        }
        if (settleSeconds > 0) {
            Thread.sleep(TimeUnit.SECONDS.toMillis(settleSeconds))
        }
        process.outputStream.bufferedWriter().use { writer ->
            writer.write("stop")
            writer.newLine()
            writer.flush()
        }
        if (!process.waitFor(90, TimeUnit.SECONDS)) {
            throw GradleException("Server did not exit within 90s after stop. See ${logFile.absolutePath}")
        }
    } catch (interrupted: InterruptedException) {
        Thread.currentThread().interrupt()
        throw GradleException("Server run was interrupted. See ${logFile.absolutePath}", interrupted)
    }
}

fun runStoppedServer(
    workDir: File,
    command: List<String>,
    logFile: File,
    stdout: File,
    stderr: File,
    settleSeconds: Long,
): Pair<Int, String> {
    resetLog(logFile)
    stdout.parentFile.mkdirs()
    if (stdout.exists()) {
        stdout.delete()
    }
    if (stderr.exists()) {
        stderr.delete()
    }
    val process = ProcessBuilder(command)
        .directory(workDir)
        .redirectOutput(stdout)
        .redirectError(stderr)
        .start()
    try {
        stopAfterReady(process, logFile, settleSeconds)
        return process.exitValue() to readIfExists(logFile)
    } catch (failure: Exception) {
        if (failure is InterruptedException) {
            Thread.currentThread().interrupt()
        }
        val logText = readIfExists(logFile)
        val preserved = workDir.resolve("logs/failed-${System.currentTimeMillis()}.log")
        if (logText.isNotEmpty()) {
            preserved.parentFile.mkdirs()
            preserved.writeText(logText, Charsets.UTF_8)
        }
        throw GradleException(
            (failure.message ?: "Server run failed") +
                (if (logText.isNotEmpty()) "\nPreserved ${preserved.absolutePath}\n--- log tail ---\n${tail(logText)}" else ""),
            failure,
        )
    } finally {
        destroyServer(process)
    }
}

fun explain(logFile: File, logText: String, failure: RuntimeException): GradleException {
    return GradleException(
        (failure.message ?: "verification failed") + "\nSee ${logFile.absolutePath}\n--- log tail ---\n${tail(logText)}",
        failure,
    )
}

fun regionHashes(worldDir: File): Map<String, String> {
    val hashes = linkedMapOf<String, String>()
    if (!worldDir.isDirectory) {
        return hashes
    }
    worldDir.walkTopDown().filter { it.isFile && it.extension == "mcr" }.forEach { file ->
        val relative = worldDir.toPath().relativize(file.toPath()).toString().replace('\\', '/')
        hashes[relative] = sha256(file)
    }
    return hashes
}

fun requireLevelDat(workDir: File) {
    val level = workDir.resolve("baseline/level.dat")
    if (!level.isFile || level.length() == 0L) {
        throw GradleException("World save is missing at ${level.absolutePath}")
    }
}

val serverPort = providers.gradleProperty("gabbro.server.port").orElse("35565")

tasks.register("runOriginalServer") {
    group = "gabbro"
    description = "Cold- or warm-starts the original BTA server in run/original-server, then checks shutdown."
    dependsOn(verifyUpstream, "compileHarnessJava")
    doLast {
        val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
        val port = serverPort.get()
        if (!Regex("[0-9]+").matches(port) || port.toInt() !in 1..65535) {
            throw GradleException("gabbro.server.port must be a TCP port")
        }
        val workDir = layout.projectDirectory.dir("run/original-server").asFile
        workDir.mkdirs()
        val cold = !workDir.resolve("baseline/level.dat").isFile
        prepareServerProperties(workDir, port, disableAutosave = false)
        val logFile = workDir.resolve("logs/latest.log")
        val command = listOf(
            javaExecutable.absolutePath,
            "-Xms512M",
            "-Xmx1G",
            "-jar",
            upstreamJar.asFile.absolutePath,
            "--nogui",
            "--offline",
            "--world",
            "baseline",
            "--port",
            port,
        )
        logger.lifecycle(
            "${if (cold) "Cold start" else "Warm start"} of the original BTA server with ${javaExecutable.absolutePath} on 127.0.0.1:$port",
        )
        val (exitCode, logText) = runStoppedServer(
            workDir,
            command,
            logFile,
            workDir.resolve("logs/stdout.log"),
            workDir.resolve("logs/stderr.log"),
            2,
        )
        try {
            withRunChecks { checks -> call(checks, "requireRun", exitCode.toString(), logText, "127.0.0.1", port) }
            requireLevelDat(workDir)
        } catch (failure: RuntimeException) {
            throw explain(logFile, logText, failure)
        }
        logger.lifecycle("Original server reached ready and its shutdown log passed. Log: ${logFile.absolutePath}")
    }
}

fun extractRuntime(zip: File, workDir: File) {
    ZipFile(zip).use { archive ->
        withRunChecks { checks ->
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                call(checks, "requireSafeZipEntry", entry.name)
                if (entry.isDirectory || !callBoolean(checks, "isRuntimeEntry", entry.name)) {
                    continue
                }
                val relative = Path.of(entry.name.replace('\\', '/'))
                val destination = workDir.toPath().resolve(relative).normalize()
                if (!destination.startsWith(workDir.toPath().normalize())) {
                    throw GradleException("Zip entry escapes the work directory: ${entry.name}")
                }
                Files.createDirectories(destination.parent)
                archive.getInputStream(entry).use { input ->
                    Files.copy(input, destination, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}

fun prepareBabricWorkDir(workDir: File, port: String, gabbroMod: File?) {
    if (workDir.exists()) {
        workDir.deleteRecursively()
    }
    workDir.mkdirs()
    extractRuntime(babricZip.asFile, workDir)
    upstreamJar.asFile.copyTo(workDir.resolve("server.jar"), overwrite = true)
    val mods = workDir.resolve("mods")
    mods.mkdirs()
    if (gabbroMod != null) {
        gabbroMod.copyTo(mods.resolve("gabbro.jar"), overwrite = true)
    }
    prepareServerProperties(workDir, port, disableAutosave = gabbroMod != null)
}

fun babricCommand(javaExecutable: File, port: String): List<String> {
    return listOf(
        javaExecutable.absolutePath,
        "-XX:+UnlockDiagnosticVMOptions",
        "-XX:-UseBASE64Intrinsics",
        "-Xms512M",
        "-Xmx1G",
        "-jar",
        "fabric-server-launch.jar",
        "nogui",
        "--offline",
        "--world",
        "baseline",
        "--port",
        port,
    )
}

tasks.register("runBabricServer") {
    group = "gabbro"
    description = "Cold-starts Babric from the verified zip with the pinned BTA JAR and no Gabbro mod."
    dependsOn(verifyBabric, "compileHarnessJava")
    doLast {
        val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
        val port = "35571"
        val workDir = layout.projectDirectory.dir("run/babric-server").asFile
        prepareBabricWorkDir(workDir, port, null)
        val logFile = workDir.resolve("logs/latest.log")
        logger.lifecycle("Cold start of Babric without Gabbro on 127.0.0.1:$port")
        val (exitCode, logText) = runStoppedServer(
            workDir,
            babricCommand(javaExecutable, port),
            logFile,
            workDir.resolve("logs/stdout.log"),
            workDir.resolve("logs/stderr.log"),
            2,
        )
        try {
            withRunChecks { checks -> call(checks, "requirePlainBabric", exitCode.toString(), logText, "127.0.0.1", port) }
            requireLevelDat(workDir)
        } catch (failure: RuntimeException) {
            throw explain(logFile, logText, failure)
        }
        logger.lifecycle("Babric server reached ready and its shutdown log passed. Log: ${logFile.absolutePath}")
    }
}

tasks.register("runGabbroServer") {
    group = "gabbro"
    description = "Cold-starts Gabbro, then warm-starts it on the world the first cycle saved."
    dependsOn(verifyBabric, gabbroJar, "compileHarnessJava")
    doLast {
        val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
        val port = "35572"
        val workDir = layout.projectDirectory.dir("run/gabbro-server").asFile
        prepareBabricWorkDir(workDir, port, gabbroJar.get().archiveFile.get().asFile)
        var previousRegions = emptyMap<String, String>()
        repeat(2) { cycle ->
            val cold = cycle == 0
            val levelDat = workDir.resolve("baseline/level.dat")
            if (!cold && !levelDat.isFile) {
                throw GradleException("Warm start is missing the world produced by cycle 1 at ${levelDat.absolutePath}")
            }
            val logFile = workDir.resolve("logs/latest.log")
            logger.lifecycle(
                "${if (cold) "Cold start" else "Warm start"} of Gabbro cycle ${cycle + 1} on 127.0.0.1:$port",
            )
            val (exitCode, logText) = runStoppedServer(
                workDir,
                babricCommand(javaExecutable, port),
                logFile,
                workDir.resolve("logs/stdout-cycle-${cycle + 1}.log"),
                workDir.resolve("logs/stderr-cycle-${cycle + 1}.log"),
                5,
            )
            val saved = workDir.resolve("logs/cycle-${cycle + 1}.log")
            saved.parentFile.mkdirs()
            saved.writeText(logText, Charsets.UTF_8)
            try {
                withRunChecks { checks ->
                    call(
                        checks,
                        "requireGabbroRun",
                        exitCode.toString(),
                        logText,
                        "127.0.0.1",
                        port,
                        version.toString(),
                        "8.0.1",
                    )
                }
                requireLevelDat(workDir)
                val regions = regionHashes(workDir.resolve("baseline"))
                if (cold) {
                    if (regions.isEmpty()) {
                        throw GradleException("Cold start did not write a region file under ${workDir.resolve("baseline")}")
                    }
                    previousRegions = regions
                } else {
                    val retained = previousRegions.count { (path, hash) -> regions[path] == hash }
                    withRunChecks { checks -> call(checks, "requireRetainedRegions", retained.toString()) }
                }
            } catch (failure: RuntimeException) {
                throw explain(saved, logText, failure)
            }
            logger.lifecycle("Gabbro cycle ${cycle + 1} ${if (cold) "created" else "reloaded"} world baseline and its shutdown log passed.")
        }
    }
}

tasks.register("smokeTest") {
    group = "verification"
    description = "Runs the original server, a cold Babric start, and a cold then warm Gabbro start."
    dependsOn("runOriginalServer", "runBabricServer", "runGabbroServer")
}

val benchWarmupSeconds = (findProperty("gabbro.bench.warmup") as String?)?.toIntOrNull() ?: 60
val benchMeasureSeconds = (findProperty("gabbro.bench.measure") as String?)?.toIntOrNull() ?: 120
val benchRuns = (findProperty("gabbro.bench.runs") as String?)?.toIntOrNull() ?: 3
val benchScenario = (findProperty("gabbro.bench.scenario") as String?) ?: "warm"
val benchJfr = (findProperty("gabbro.bench.jfr") as String?) == "true"

fun writeBenchmarkProperties(workDir: File, port: String) {
    workDir.resolve("server.properties").writeText(
        """
        server-ip=127.0.0.1
        online-mode=false
        level-seed=gabbro-m2
        server-port=$port
        view-distance=10
        difficulty=2
        max-players=20
        spawn-monsters=true
        autosaveInterval=0
        """.trimIndent() + "\n",
    )
}

fun benchmarkJvmPrefix(javaExecutable: File, instrumented: Boolean): List<String> {
    val prefix = mutableListOf(
        javaExecutable.absolutePath,
        "-XX:+UnlockDiagnosticVMOptions",
        "-XX:-UseBASE64Intrinsics",
        "-Xms1G",
        "-Xmx1G",
        "-XX:+UseG1GC",
        "-XX:+AlwaysPreTouch",
        "-Xlog:gc*:file=gc.log:time,uptime,level,tags",
    )
    if (instrumented) {
        prefix += "-Dgabbro.bench.warmupSeconds=$benchWarmupSeconds"
        prefix += "-Dgabbro.bench.measureSeconds=$benchMeasureSeconds"
    }
    if (benchJfr) {
        prefix += "-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true"
    }
    return prefix
}

fun copyWorld(source: File, destination: File) {
    if (destination.exists()) {
        destination.deleteRecursively()
    }
    source.copyRecursively(destination)
}

fun runMeasuredServer(
    workDir: File,
    command: List<String>,
    logFile: File,
    stdout: File,
    stderr: File,
    waitForBench: Boolean,
    idleSeconds: Int,
): Triple<Int, Long, Long> {
    resetLog(logFile)
    stdout.parentFile.mkdirs()
    stdout.delete()
    stderr.delete()
    val started = System.nanoTime()
    val process = ProcessBuilder(command)
        .directory(workDir)
        .redirectOutput(stdout)
        .redirectError(stderr)
        .start()
    var readyAt = 0L
    try {
        val readyDeadline = started + TimeUnit.SECONDS.toNanos(180)
        while (System.nanoTime() < readyDeadline) {
            if (!process.isAlive) {
                throw GradleException("Server exited before it was ready. See ${logFile.absolutePath}")
            }
            val logText = readIfExists(logFile)
            if (logText.contains("FAILED TO BIND TO PORT")) {
                throw GradleException("Server failed to bind its port. See ${logFile.absolutePath}")
            }
            if (logText.contains("Done (")) {
                readyAt = System.nanoTime()
                break
            }
            Thread.sleep(400)
        }
        if (readyAt == 0L) {
            throw GradleException("Server did not report ready within 180s. See ${logFile.absolutePath}")
        }
        if (waitForBench) {
            val deadline = readyAt + TimeUnit.SECONDS.toNanos((benchWarmupSeconds + benchMeasureSeconds + 60).toLong())
            var closed = false
            while (System.nanoTime() < deadline) {
                if (!process.isAlive) {
                    throw GradleException("Server exited before the benchmark window closed. See ${logFile.absolutePath}")
                }
                if (readIfExists(logFile).contains("GABBRO_BENCH ")) {
                    closed = true
                    break
                }
                Thread.sleep(400)
            }
            if (!closed) {
                throw GradleException("Benchmark window did not close. See ${logFile.absolutePath}")
            }
        } else {
            val holdMillis = TimeUnit.SECONDS.toMillis(idleSeconds.toLong())
            val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - readyAt)
            if (holdMillis > elapsed) {
                Thread.sleep(holdMillis - elapsed)
            }
        }
        val stopSent = System.nanoTime()
        process.outputStream.bufferedWriter().use { writer ->
            writer.write("stop")
            writer.newLine()
            writer.flush()
        }
        if (!process.waitFor(120, TimeUnit.SECONDS)) {
            throw GradleException("Server did not exit within 120s after stop. See ${logFile.absolutePath}")
        }
        val readyMs = TimeUnit.NANOSECONDS.toMillis(readyAt - started)
        val shutdownMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - stopSent)
        return Triple(process.exitValue(), readyMs, shutdownMs)
    } catch (interrupted: InterruptedException) {
        Thread.currentThread().interrupt()
        throw GradleException("Benchmark run was interrupted. See ${logFile.absolutePath}", interrupted)
    } finally {
        destroyServer(process)
    }
}

fun logField(line: String, key: String): String {
    val match = Regex("""(?:^|\s)${Regex.escape(key)}=(\S+)""").find(line)
        ?: throw GradleException("Benchmark line is missing $key: $line")
    return match.groupValues[1]
}

tasks.register("benchmark") {
    group = "gabbro"
    description = "Runs the idle baseline for the original server, plain Babric, and instrumented Gabbro."
    dependsOn(verifyBabric, gabbroJar, "compileHarnessJava")
    doLast {
        val scenarios = when (benchScenario) {
            "warm", "cold" -> listOf(benchScenario)
            "both" -> listOf("cold", "warm")
            else -> throw GradleException("gabbro.bench.scenario must be warm, cold, or both")
        }
        if (benchRuns < 1 || benchWarmupSeconds < 0 || benchMeasureSeconds < 1) {
            throw GradleException("Benchmark warmup, measure, and run count are invalid")
        }
        val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
        val versionLine = providers.exec {
            commandLine(javaExecutable.absolutePath, "-version")
            isIgnoreExitValue = true
        }.standardError.asText.get().lineSequence().firstOrNull().orEmpty()
        val prepared = layout.projectDirectory.dir("run/benchmarks/prepared-world").asFile
        if (scenarios.contains("warm") && !prepared.resolve("baseline/level.dat").isFile) {
            if (prepared.exists()) {
                prepared.deleteRecursively()
            }
            prepared.mkdirs()
            writeBenchmarkProperties(prepared, "35580")
            val prepareLog = prepared.resolve("logs/latest.log")
            logger.lifecycle("Preparing the shared warm world with seed gabbro-m2")
            runMeasuredServer(
                prepared,
                benchmarkJvmPrefix(javaExecutable, false) + listOf(
                    "-jar",
                    upstreamJar.asFile.absolutePath,
                    "--nogui",
                    "--offline",
                    "--world",
                    "baseline",
                    "--port",
                    "35580",
                ),
                prepareLog,
                prepared.resolve("logs/stdout.log"),
                prepared.resolve("logs/stderr.log"),
                false,
                8,
            )
            if (!prepared.resolve("baseline/level.dat").isFile) {
                throw GradleException("Prepared world is missing level.dat")
            }
        }
        val resultsDir = layout.projectDirectory.dir("run/benchmarks/results").asFile
        resultsDir.mkdirs()
        val summary = StringBuilder("config\tscenario\trun\treadyMs\tshutdownMs\tdoneNs\tgcPauses\tgcPauseMs\tgcMaxPauseMs\telapsedMs\tcount\tmeanMspt\tp50\tp95\tp99\tmax\ttps\tmeanIntervalMs\tintervalMinusMeanMs\tjfr\n")
        val configs = listOf(
            Triple("original", "35581", false),
            Triple("babric", "35582", false),
            Triple("gabbro", "35583", true),
        )
        for (scenario in scenarios) {
            for ((name, port, instrumented) in configs) {
                for (run in 1..benchRuns) {
                    val workDir = layout.projectDirectory.dir("run/benchmarks/$name/$scenario/$run").asFile
                    if (workDir.exists()) {
                        workDir.deleteRecursively()
                    }
                    workDir.mkdirs()
                    if (name != "original") {
                        extractRuntime(babricZip.asFile, workDir)
                        upstreamJar.asFile.copyTo(workDir.resolve("server.jar"), overwrite = true)
                        val mods = workDir.resolve("mods")
                        mods.mkdirs()
                        if (instrumented) {
                            gabbroJar.get().archiveFile.get().asFile.copyTo(mods.resolve("gabbro.jar"), overwrite = true)
                        }
                    }
                    writeBenchmarkProperties(workDir, port)
                    if (scenario == "warm") {
                        copyWorld(prepared.resolve("baseline"), workDir.resolve("baseline"))
                    }
                    val command = benchmarkJvmPrefix(javaExecutable, instrumented) + if (name == "original") {
                        listOf("-jar", upstreamJar.asFile.absolutePath, "--nogui", "--offline", "--world", "baseline", "--port", port)
                    } else {
                        listOf("-jar", "fabric-server-launch.jar", "nogui", "--offline", "--world", "baseline", "--port", port)
                    }
                    val logFile = workDir.resolve("logs/latest.log")
                    logger.lifecycle("Benchmark $name $scenario run $run on 127.0.0.1:$port")
                    val (exitCode, readyMs, shutdownMs) = try {
                        runMeasuredServer(
                            workDir,
                            command,
                            logFile,
                            workDir.resolve("logs/stdout.log"),
                            workDir.resolve("logs/stderr.log"),
                            instrumented,
                            benchWarmupSeconds + benchMeasureSeconds,
                        )
                    } catch (failure: RuntimeException) {
                        throw explain(logFile, readIfExists(logFile), failure)
                    }
                    val logText = readIfExists(logFile)
                    try {
                        withRunChecks { checks ->
                            val method = if (instrumented) "requireGabbroRun" else if (name == "babric") "requirePlainBabric" else "requireRun"
                            if (instrumented) {
                                call(checks, method, exitCode.toString(), logText, "127.0.0.1", port, version.toString(), "8.0.1")
                            } else {
                                call(checks, method, exitCode.toString(), logText, "127.0.0.1", port)
                            }
                        }
                    } catch (failure: RuntimeException) {
                        throw explain(logFile, logText, failure)
                    }
                    val doneNs = Regex("""Done \((\d+)ns\)""").find(logText)?.groupValues?.get(1) ?: "n/a"
                    val readySeconds = readyMs / 1000.0
                    val gcText = readIfExists(workDir.resolve("gc.log"))
                    val gcReport = callHarness(
                        "org.gabbromc.gabbro.harness.GcLogSummary",
                        "report",
                        gcText,
                        (readySeconds + benchWarmupSeconds).toString(),
                        (readySeconds + benchWarmupSeconds + benchMeasureSeconds).toString(),
                    ).split(" ")
                    val gcPauses = gcReport[0]
                    val gcPauseMs = gcReport[1]
                    val gcMaxPauseMs = gcReport[2]
                    var elapsed = "n/a"
                    var count = "n/a"
                    var mean = "n/a"
                    var p50 = "n/a"
                    var p95 = "n/a"
                    var p99 = "n/a"
                    var max = "n/a"
                    var tps = "n/a"
                    var interval = "n/a"
                    var outside = "n/a"
                    if (instrumented) {
                        val benchAt = logText.lastIndexOf("GABBRO_BENCH ")
                        val shutdownAt = logText.lastIndexOf("GABBRO_SHUTDOWN_BEGIN")
                        if (benchAt < 0 || shutdownAt < benchAt) {
                            throw explain(logFile, logText, GradleException("The benchmark window did not close before shutdown"))
                        }
                        val benchLine = logText.substring(benchAt).lineSequence().first()
                        elapsed = logField(benchLine, "elapsedMs")
                        count = logField(benchLine, "count")
                        mean = logField(benchLine, "meanMspt")
                        p50 = logField(benchLine, "p50")
                        p95 = logField(benchLine, "p95")
                        p99 = logField(benchLine, "p99")
                        max = logField(benchLine, "max")
                        tps = logField(benchLine, "tps")
                        interval = logField(benchLine, "meanIntervalMs")
                        outside = logField(benchLine, "intervalMinusMeanMs")
                    }
                    val result = resultsDir.resolve("$name-$scenario-$run.properties")
                    result.writeText(
                        """
                        config=$name
                        scenario=$scenario
                        run=$run
                        java=$versionLine
                        heap=-Xms1G -Xmx1G
                        gc=G1
                        seed=gabbro-m2
                        viewDistance=10
                        difficulty=2
                        warmupSeconds=$benchWarmupSeconds
                        measureSeconds=$benchMeasureSeconds
                        jfr=$benchJfr
                        readyMs=$readyMs
                        shutdownMs=$shutdownMs
                        doneNs=$doneNs
                        gcPauses=$gcPauses
                        gcPauseMs=$gcPauseMs
                        gcMaxPauseMs=$gcMaxPauseMs
                        elapsedMs=$elapsed
                        count=$count
                        meanMspt=$mean
                        p50=$p50
                        p95=$p95
                        p99=$p99
                        max=$max
                        tps=$tps
                        meanIntervalMs=$interval
                        intervalMinusMeanMs=$outside
                        """.trimIndent() + "\n",
                    )
                    summary.append("$name\t$scenario\t$run\t$readyMs\t$shutdownMs\t$doneNs\t$gcPauses\t$gcPauseMs\t$gcMaxPauseMs\t$elapsed\t$count\t$mean\t$p50\t$p95\t$p99\t$max\t$tps\t$interval\t$outside\t$benchJfr\n")
                    logger.lifecycle("Recorded ${result.absolutePath}")
                }
            }
        }
        val summaryFile = resultsDir.resolve(if (benchJfr) "summary-jfr.tsv" else "summary.tsv")
        summaryFile.writeText(summary.toString())
        logger.lifecycle("Benchmark summary: ${summaryFile.absolutePath}")
    }
}

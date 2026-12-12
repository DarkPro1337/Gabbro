import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties
import java.util.UUID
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
        include("org/gabbromc/gabbro/DurationLimits.class")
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

val benchSeed = "gabbro-m2"
val benchViewDistance = "10"
val benchDifficulty = "2"
val benchSpawnMonsters = "true"

fun suppliedProperty(name: String): Pair<String, String> {
    val value = findProperty(name) ?: return "0" to "no"
    if (value !is String) {
        throw GradleException("$name must be a string")
    }
    return value to "yes"
}

fun benchmarkSettings(): Map<String, String> {
    val warmup = suppliedProperty("gabbro.bench.warmup")
    val measure = suppliedProperty("gabbro.bench.measure")
    val runs = suppliedProperty("gabbro.bench.runs")
    val scenario = suppliedProperty("gabbro.bench.scenario")
    val jfr = suppliedProperty("gabbro.bench.jfr")
    val text = callHarness(
        "org.gabbromc.gabbro.harness.BenchmarkConfig",
        "resolve",
        warmup.first,
        warmup.second,
        measure.first,
        measure.second,
        runs.first,
        runs.second,
        scenario.first,
        scenario.second,
        jfr.first,
        jfr.second,
    )
    return text.lineSequence().filter { it.contains('=') }.associate { line ->
        val index = line.indexOf('=')
        line.substring(0, index) to line.substring(index + 1)
    }
}

fun createFreshDir(path: File) {
    callHarness("org.gabbromc.gabbro.harness.SessionPaths", "createFresh", path.absolutePath)
}

fun commandText(directory: File, command: List<String>): String? {
    return try {
        val process = ProcessBuilder(command)
            .directory(directory)
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        if (!process.waitFor(15, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return null
        }
        if (process.exitValue() == 0) text.trim() else null
    } catch (_: Exception) {
        null
    }
}

fun sanitizeManifest(value: String): String {
    val cleaned = value.replace('\\', '/').replace('\r', ' ').replace('\n', ' ').trim()
    return cleaned.ifBlank { "unavailable" }
}

fun writeManifest(
    file: File,
    status: String,
    startedUtc: String,
    gitRevision: String,
    gitDirty: String,
    upstreamSha: String,
    babricSha: String,
    jvmVersion: String,
    jvmArguments: String,
    settings: Map<String, String>,
    fixture: String,
    fixtureHash: String,
) {
    val draft = buildString {
        appendLine("status=$status")
        appendLine("startedUtc=$startedUtc")
        appendLine("gitRevision=$gitRevision")
        appendLine("gitDirty=$gitDirty")
        appendLine("upstreamSha256=$upstreamSha")
        appendLine("babricSha256=$babricSha")
        appendLine("jvmVersion=${sanitizeManifest(jvmVersion)}")
        appendLine("jvmArguments=${sanitizeManifest(jvmArguments)}")
        appendLine("warmupSeconds=${settings.getValue("warmupSeconds")}")
        appendLine("measureSeconds=${settings.getValue("measureSeconds")}")
        appendLine("runs=${settings.getValue("runs")}")
        appendLine("scenario=${settings.getValue("scenario")}")
        appendLine("jfr=${settings.getValue("jfr")}")
        appendLine("seed=$benchSeed")
        appendLine("viewDistance=$benchViewDistance")
        appendLine("difficulty=$benchDifficulty")
        appendLine("spawnMonsters=$benchSpawnMonsters")
        appendLine("fixture=$fixture")
        appendLine("fixtureLevelDatSha256=$fixtureHash")
    }
    file.parentFile.mkdirs()
    file.writeText(
        callHarness("org.gabbromc.gabbro.harness.SessionManifest", "render", draft),
        Charsets.UTF_8,
    )
}

fun gcAvailability(file: File): String {
    if (!file.exists()) {
        return "missing"
    }
    if (!file.isFile || !file.canRead()) {
        return "unreadable"
    }
    return "present"
}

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

fun benchmarkJvmPrefix(
    javaExecutable: File,
    instrumented: Boolean,
    warmupSeconds: Long,
    measureSeconds: Long,
    jfr: Boolean,
): List<String> {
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
        prefix += "-Dgabbro.bench.warmupSeconds=$warmupSeconds"
        prefix += "-Dgabbro.bench.measureSeconds=$measureSeconds"
    }
    if (jfr) {
        prefix += "-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true"
    }
    return prefix
}

fun sharedJvmArguments(jfr: Boolean): String {
    val flags = mutableListOf(
        "-XX:+UnlockDiagnosticVMOptions",
        "-XX:-UseBASE64Intrinsics",
        "-Xms1G",
        "-Xmx1G",
        "-XX:+UseG1GC",
        "-XX:+AlwaysPreTouch",
        "-Xlog:gc*:file=gc.log:time,uptime,level,tags",
    )
    if (jfr) {
        flags += "-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true"
    }
    return flags.joinToString(" ")
}

fun copyPreparedWorld(source: File, destination: File) {
    if (destination.exists()) {
        throw GradleException("Refusing to replace ${destination.absolutePath}")
    }
    if (!source.isDirectory) {
        throw GradleException("Prepared world is missing at ${source.absolutePath}")
    }
    if (!source.copyRecursively(destination, overwrite = false)) {
        throw GradleException("World copy failed from ${source.absolutePath}")
    }
    callHarness(
        "org.gabbromc.gabbro.harness.PreparedWorld",
        "requireCopiedWorld",
        source.absolutePath,
        destination.absolutePath,
    )
}

fun runMeasuredServer(
    workDir: File,
    command: List<String>,
    logFile: File,
    stdout: File,
    stderr: File,
    waitForBench: Boolean,
    idleSeconds: Long,
    warmupSeconds: Long,
    measureSeconds: Long,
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
            val holdSeconds = Math.addExact(Math.addExact(warmupSeconds, measureSeconds), 60L)
            val deadline = readyAt + TimeUnit.SECONDS.toNanos(holdSeconds)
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
            val holdMillis = TimeUnit.SECONDS.toMillis(idleSeconds)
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

fun findPublishedFixture(root: File, upstreamSha: String, rejections: File): File? {
    if (!root.isDirectory) {
        rejections.parentFile.mkdirs()
        rejections.writeText("none\n", Charsets.UTF_8)
        return null
    }
    val lines = StringBuilder()
    var match: File? = null
    val dirs = root.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
    for (dir in dirs) {
        val record = dir.resolve("fixture.properties")
        val level = dir.resolve("baseline/level.dat")
        val text = if (record.isFile) record.readText(Charsets.UTF_8) else "status=missing"
        val hash = if (level.isFile && level.length() > 0L) sha256(level) else "missing"
        val bytes = if (level.isFile) level.length().toString() else "0"
        val decision = callHarness(
            "org.gabbromc.gabbro.harness.PreparedWorld",
            "acceptance",
            text,
            upstreamSha,
            benchSeed,
            benchViewDistance,
            benchDifficulty,
            benchSpawnMonsters,
            hash,
            bytes,
        )
        if (decision == "ok" && match == null) {
            match = dir
        } else if (decision != "ok") {
            lines.append(dir.name).append(": ").append(decision).append('\n')
        }
    }
    rejections.parentFile.mkdirs()
    rejections.writeText(if (lines.isEmpty()) "none\n" else lines.toString(), Charsets.UTF_8)
    return match
}

fun prepareFixture(root: File, sessionId: String, upstreamSha: String, javaExecutable: File): File {
    val staging = root.resolve("$sessionId-prep")
    createFreshDir(staging)
    writeBenchmarkProperties(staging, "35580")
    val prepareLog = staging.resolve("logs/latest.log")
    logger.lifecycle("Preparing warm-world fixture ${staging.name} with seed $benchSeed")
    val (exitCode, _, _) = runMeasuredServer(
        staging,
        benchmarkJvmPrefix(javaExecutable, false, 0, 0, false) + listOf(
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
        staging.resolve("logs/stdout.log"),
        staging.resolve("logs/stderr.log"),
        false,
        8,
        0,
        0,
    )
    val logText = readIfExists(prepareLog)
    try {
        withRunChecks { checks -> call(checks, "requireRun", exitCode.toString(), logText, "127.0.0.1", "35580") }
        requireLevelDat(staging)
    } catch (failure: RuntimeException) {
        throw explain(prepareLog, logText, failure)
    }
    val level = staging.resolve("baseline/level.dat")
    val hash = sha256(level)
    val bytes = level.length().toString()
    val draft = """
        status=published
        upstreamSha256=$upstreamSha
        seed=$benchSeed
        viewDistance=$benchViewDistance
        difficulty=$benchDifficulty
        spawnMonsters=$benchSpawnMonsters
        levelDatSha256=$hash
        levelDatBytes=$bytes
    """.trimIndent() + "\n"
    val decision = callHarness(
        "org.gabbromc.gabbro.harness.PreparedWorld",
        "acceptance",
        draft,
        upstreamSha,
        benchSeed,
        benchViewDistance,
        benchDifficulty,
        benchSpawnMonsters,
        hash,
        bytes,
    )
    if (decision != "ok") {
        throw GradleException("Prepared world failed provenance check: $decision")
    }
    staging.resolve("fixture.properties").writeText(draft, Charsets.UTF_8)
    return staging
}

tasks.register("benchmark") {
    group = "gabbro"
    description = "Runs the idle baseline for the original server, plain Babric, and instrumented Gabbro."
    dependsOn(verifyBabric, gabbroJar, "compileHarnessJava")
    doLast {
        val settings = benchmarkSettings()
        val warmupSeconds = settings.getValue("warmupSeconds").toLong()
        val measureSeconds = settings.getValue("measureSeconds").toLong()
        val runs = settings.getValue("runs").toInt()
        val jfr = settings.getValue("jfr") == "true"
        val scenarios = when (settings.getValue("scenario")) {
            "warm" -> listOf("warm")
            "cold" -> listOf("cold")
            "both" -> listOf("cold", "warm")
            else -> throw GradleException("gabbro.bench.scenario must be warm, cold, or both")
        }
        val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
        val versionLine = providers.exec {
            commandLine(javaExecutable.absolutePath, "-version")
            isIgnoreExitValue = true
        }.standardError.asText.get().lineSequence().firstOrNull().orEmpty()
        val upstreamSha = sha256(upstreamJar.asFile)
        val babricSha = sha256(babricZip.asFile)
        val revision = commandText(rootDir, listOf("git", "rev-parse", "HEAD"))
        val porcelain = commandText(rootDir, listOf("git", "status", "--porcelain"))
        val gitRevision = revision?.takeIf { it.matches(Regex("[0-9a-fA-F]{7,64}")) } ?: "unavailable"
        val gitDirty = when {
            gitRevision == "unavailable" -> "unavailable"
            porcelain == null -> "unavailable"
            porcelain.isEmpty() -> "false"
            else -> "true"
        }
        val now = Instant.now()
        val startedUtc = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC).format(now)
        val sessionId = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'").withZone(ZoneOffset.UTC).format(now) +
            "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)
        val sessionDir = layout.projectDirectory.dir("run/benchmarks/sessions").asFile.resolve(sessionId)
        createFreshDir(sessionDir)
        sessionDir.resolve("git-status.txt").writeText(
            if (porcelain == null) "unavailable\n" else porcelain + "\n",
            Charsets.UTF_8,
        )
        var fixtureName = if (scenarios.contains("warm")) "pending" else "not-used"
        var fixtureHash = "unavailable"
        var publishedFixture: File? = null
        fun publishManifest(status: String) {
            writeManifest(
                sessionDir.resolve("manifest.properties"),
                status,
                startedUtc,
                gitRevision,
                gitDirty,
                upstreamSha,
                babricSha,
                versionLine,
                sharedJvmArguments(jfr),
                settings,
                fixtureName,
                fixtureHash,
            )
        }
        fun resolveFixture(): File {
            publishedFixture?.let { return it }
            val root = layout.projectDirectory.dir("run/benchmarks/fixtures").asFile
            val found = findPublishedFixture(root, upstreamSha, sessionDir.resolve("fixture-rejections.txt"))
            val selected = found ?: prepareFixture(root, sessionId, upstreamSha, javaExecutable)
            publishedFixture = selected
            fixtureName = selected.name
            fixtureHash = sha256(selected.resolve("baseline/level.dat"))
            publishManifest("incomplete")
            return selected
        }
        val summaryHeader = "config\tscenario\trun\treadyMs\tshutdownMs\tdoneNs\tgcPauses\tgcPauseMs\tgcMaxPauseMs\telapsedMs\tcount\tmeanMspt\tp50\tp95\tp99\tmax\tover50ms\ttps\tmeanIntervalMs\tintervalMinusMeanMs\twallMs\tnominalMs\tovershootMs\tlastReturnMs\teffectiveTps\tjfr\n"
        val summaryFile = sessionDir.resolve(if (jfr) "summary-jfr.tsv" else "summary.tsv")
        try {
            publishManifest("incomplete")
            summaryFile.writeText(summaryHeader, Charsets.UTF_8)
            logger.lifecycle("Benchmark session ${sessionDir.absolutePath}")
            val configs = listOf(
                Triple("original", "35581", false),
                Triple("babric", "35582", false),
                Triple("gabbro", "35583", true),
            )
            for (scenario in scenarios) {
                for ((name, port, instrumented) in configs) {
                    for (run in 1..runs) {
                        val workDir = sessionDir.resolve("$name/$scenario/$run")
                        createFreshDir(workDir)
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
                        copyPreparedWorld(resolveFixture().resolve("baseline"), workDir.resolve("baseline"))
                    }
                    val command = benchmarkJvmPrefix(javaExecutable, instrumented, warmupSeconds, measureSeconds, jfr) + if (name == "original") {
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
                            Math.addExact(warmupSeconds, measureSeconds),
                            warmupSeconds,
                            measureSeconds,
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
                    val gcFile = workDir.resolve("gc.log")
                    val availability = gcAvailability(gcFile)
                    val gcText = if (availability == "present") gcFile.readText(Charsets.UTF_8) else ""
                    val gcFrom = readyMs / 1000.0 + warmupSeconds
                    val gcReport = callHarness(
                        "org.gabbromc.gabbro.harness.GcLogSummary",
                        "report",
                        availability,
                        gcText,
                        gcFrom.toString(),
                        (gcFrom + measureSeconds).toString(),
                    ).split(" ")
                    if (gcReport.size != 3) {
                        throw GradleException("GC report is incomplete: ${gcReport.joinToString(" ")}")
                    }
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
                    var overBudget = "n/a"
                    var tps = "n/a"
                    var windowSize = "n/a"
                    var interval = "n/a"
                    var outside = "n/a"
                    var wall = "n/a"
                    var nominal = "n/a"
                    var overshoot = "n/a"
                    var lastReturn = "n/a"
                    var effective = "n/a"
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
                        overBudget = logField(benchLine, "over50ms")
                        tps = logField(benchLine, "tps")
                        windowSize = logField(benchLine, "window")
                        interval = logField(benchLine, "meanIntervalMs")
                        outside = logField(benchLine, "intervalMinusMeanMs")
                        wall = logField(benchLine, "wallMs")
                        nominal = logField(benchLine, "nominalMs")
                        overshoot = logField(benchLine, "overshootMs")
                        lastReturn = logField(benchLine, "lastReturnMs")
                        effective = logField(benchLine, "effectiveTps")
                    }
                    val resultText = """
                        config=$name
                        scenario=$scenario
                        run=$run
                        java=${sanitizeManifest(versionLine)}
                        heap=-Xms1G -Xmx1G
                        gc=G1
                        seed=$benchSeed
                        viewDistance=$benchViewDistance
                        difficulty=$benchDifficulty
                        warmupSeconds=$warmupSeconds
                        measureSeconds=$measureSeconds
                        jfr=$jfr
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
                        over50ms=$overBudget
                        tps=$tps
                        window=$windowSize
                        meanIntervalMs=$interval
                        intervalMinusMeanMs=$outside
                        wallMs=$wall
                        nominalMs=$nominal
                        overshootMs=$overshoot
                        lastReturnMs=$lastReturn
                        effectiveTps=$effective
                    """.trimIndent() + "\n"
                    callHarness("org.gabbromc.gabbro.harness.BenchmarkRecords", "requireResult", resultText)
                    val result = workDir.resolve("result.properties")
                    result.writeText(resultText, Charsets.UTF_8)
                    summaryFile.appendText(
                        "$name\t$scenario\t$run\t$readyMs\t$shutdownMs\t$doneNs\t$gcPauses\t$gcPauseMs\t$gcMaxPauseMs\t$elapsed\t$count\t$mean\t$p50\t$p95\t$p99\t$max\t$overBudget\t$tps\t$interval\t$outside\t$wall\t$nominal\t$overshoot\t$lastReturn\t$effective\t$jfr\n",
                        Charsets.UTF_8,
                    )
                    logger.lifecycle("Recorded ${result.absolutePath}")
                }
            }
        }
            publishManifest("complete")
            logger.lifecycle("Benchmark summary: ${summaryFile.absolutePath}")
        } catch (failure: Exception) {
            if (fixtureName == "pending") {
                fixtureName = "failed"
            }
            try {
                publishManifest("failed")
            } catch (manifestFailure: RuntimeException) {
                logger.warn("Could not record the failed session manifest: ${manifestFailure.message}")
            }
            throw failure
        }
    }
}

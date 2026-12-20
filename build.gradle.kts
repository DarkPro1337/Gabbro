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
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.process.CommandLineArgumentProvider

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
val testkitCoreSource = sourceSets.create("testkitCore")
val testkitSource = sourceSets.create("testkit")

sourceSets.named("main") {
    compileClasspath += harnessSource.output
    runtimeClasspath += harnessSource.output
}

sourceSets.named("harness") {
    compileClasspath += testkitCoreSource.output
    runtimeClasspath += testkitCoreSource.output
}

sourceSets.named("test") {
    compileClasspath += harnessSource.output
    runtimeClasspath += harnessSource.output
}

sourceSets.named("harnessTest") {
    compileClasspath += harnessSource.output
    runtimeClasspath += harnessSource.output
    compileClasspath += testkitCoreSource.output
    runtimeClasspath += testkitCoreSource.output
}

sourceSets.named("testkit") {
    compileClasspath += testkitCoreSource.output
    runtimeClasspath += testkitCoreSource.output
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
val clientLockFile = layout.projectDirectory.file("client.lock")
val clientProperties = loadProperties(clientLockFile.asFile)
val clientJar = layout.projectDirectory.file(requireProperty(clientProperties, "path"))
val clientInstanceZip = layout.projectDirectory.file(requireProperty(clientProperties, "instance-zip"))

dependencies {
    compileOnly(files(upstreamJar))
    compileOnly(libs.fabric.loader) {
        isTransitive = false
    }
    compileOnly(libs.sponge.mixin) {
        isTransitive = false
    }
    compileOnly(libs.asm.tree)
    compileOnly(libs.slf4j.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(files(upstreamJar))
    testImplementation(libs.asm.tree)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    "harnessTestImplementation"(platform(libs.junit.bom))
    "harnessTestImplementation"(libs.junit.jupiter)
    "harnessTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    "testkitCompileOnly"(files(clientJar))
    "testkitCompileOnly"(libs.fabric.loader) {
        isTransitive = false
    }
    "testkitCompileOnly"(libs.sponge.mixin) {
        isTransitive = false
    }
    "testkitCompileOnly"(libs.asm.tree)
    "testkitCompileOnly"(libs.slf4j.api)
}

tasks.named<ProcessResources>("processTestkitResources") {
    val modVersion = project.version.toString()
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") {
        expand("version" to modVersion)
    }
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
        include("org/gabbromc/gabbro/BenchWindows.class")
        include("org/gabbromc/gabbro/BenchCommands.class")
        include("org/gabbromc/gabbro/*.class")
        include("org/gabbromc/gabbro/harness/GcLogSummary.class")
    }
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn("verifyUpstream")
}

fun sha1(file: File): String {
    val digest = MessageDigest.getInstance("SHA-1")
    file.inputStream().use { input -> digestFile(digest, input) }
    return hex(digest)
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
                    if (entry.name.contains("testkit")) {
                        throw GradleException("Gabbro server JAR must not contain TestKit: ${entry.name}")
                    }
                    call(checks, "requireModEntry", entry.name, embeddedZip.toString())
                }
            }
        }
        logger.lifecycle("Verified ${jar.name} contains only Gabbro classes and mod metadata")
    }
}

val verifyClient = tasks.register("verifyClient") {
    group = "verification"
    description = "Checks the local BTA client JAR and the official client instance zip. It does not download them."
    inputs.file(clientLockFile)
    doLast {
        val properties = loadProperties(clientLockFile.asFile)
        val jar = clientJar.asFile
        if (!jar.isFile) {
            throw GradleException(
                "BTA client JAR not found at ${jar.absolutePath}. Copy the verified v8.0.1 client there. This build does not download it.",
            )
        }
        val expectedSize = requireProperty(properties, "size").toLong()
        if (jar.length() != expectedSize) {
            throw GradleException("Client JAR size ${jar.length()} does not match client.lock size $expectedSize")
        }
        val sha1Actual = sha1(jar)
        val expectedSha1 = requireProperty(properties, "sha1").lowercase()
        if (sha1Actual != expectedSha1) {
            throw GradleException("Client JAR SHA-1 $sha1Actual does not match $expectedSha1")
        }
        requireHash(jar, requireProperty(properties, "sha256"), "BTA client JAR")
        val zip = clientInstanceZip.asFile
        if (!zip.isFile) {
            throw GradleException(
                "BTA client instance zip not found at ${zip.absolutePath}. Download ${requireProperty(properties, "instance-zip-url")} and leave it there.",
            )
        }
        val expectedZipSize = requireProperty(properties, "instance-zip-size").toLong()
        if (zip.length() != expectedZipSize) {
            throw GradleException("Client instance zip size ${zip.length()} does not match client.lock size $expectedZipSize")
        }
        requireHash(zip, requireProperty(properties, "instance-zip-sha256"), "BTA client instance zip")
        logger.lifecycle("Verified BTA client ${requireProperty(properties, "version")} and instance zip")
    }
}

val verifyHeadlessClient = tasks.register("verifyHeadlessClient") {
    group = "verification"
    description = "Checks the Minecraft b1.7.3 client JAR required to merge the headless game JAR. It does not download it."
    inputs.file(clientLockFile)
    doLast {
        val properties = loadProperties(clientLockFile.asFile)
        val minecraft = layout.projectDirectory.file(requireProperty(properties, "minecraft-path")).asFile
        if (!minecraft.isFile) {
            throw GradleException(
                "Minecraft b1.7.3 client JAR not found at ${minecraft.absolutePath}. Copy the verified Mojang client there. This build does not download it.",
            )
        }
        val expectedMinecraftSize = requireProperty(properties, "minecraft-size").toLong()
        if (minecraft.length() != expectedMinecraftSize) {
            throw GradleException(
                "Minecraft client JAR size ${minecraft.length()} does not match client.lock size $expectedMinecraftSize",
            )
        }
        val minecraftSha1 = sha1(minecraft)
        val expectedMinecraftSha1 = requireProperty(properties, "minecraft-sha1").lowercase()
        if (minecraftSha1 != expectedMinecraftSha1) {
            throw GradleException("Minecraft client JAR SHA-1 $minecraftSha1 does not match $expectedMinecraftSha1")
        }
        requireHash(minecraft, requireProperty(properties, "minecraft-sha256"), "Minecraft b1.7.3 client JAR")
        logger.lifecycle("Verified Minecraft b1.7.3 client JAR")
    }
}

tasks.named<JavaCompile>("compileTestkitJava") {
    dependsOn(verifyClient)
}

val testkitJar = tasks.register<Jar>("testkitJar") {
    group = "build"
    description = "Client-only TestKit mod. It is not packaged in the Gabbro server JAR."
    archiveBaseName.set("gabbro-testkit")
    from(testkitSource.output)
    from(testkitCoreSource.output)
    dependsOn("compileTestkitJava", "processTestkitResources")
}

val harnessTestTask = tasks.register<Test>("harnessTest") {
    group = "verification"
    description = "Runs tick, log, and artifact checks that do not need the BTA JAR."
    testClassesDirs = harnessTestSource.output.classesDirs
    classpath = harnessTestSource.runtimeClasspath
    useJUnitPlatform()
}

val verifyHeadlessMixins = tasks.register<JavaExec>("verifyHeadlessMixins") {
    group = "verification"
    description = "Checks headless mixin targets against the pinned BTA client and LWJGL jars."
    dependsOn(verifyClient, verifyHeadlessClient, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.HeadlessMixinAudit")
    workingDir = rootDir
    args(rootDir.absolutePath)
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

fun stopAfterReady(process: Process, logFile: File, settleSeconds: Long, afterReady: () -> Unit = {}) {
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
        afterReady()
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
    afterReady: () -> Unit = {},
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
        stopAfterReady(process, logFile, settleSeconds, afterReady)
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

fun babricCommand(
    javaExecutable: File,
    port: String,
    loadedChunkLookup: String? = null,
    consistency: String? = null,
    extraJvmArgs: List<String> = emptyList(),
): List<String> {
    val command = mutableListOf(
        javaExecutable.absolutePath,
        "-XX:+UnlockDiagnosticVMOptions",
        "-XX:-UseBASE64Intrinsics",
        "-Xms512M",
        "-Xmx1G",
    )
    if (loadedChunkLookup != null) {
        command.add("-Dgabbro.optimization.loaded-chunk-lookup=$loadedChunkLookup")
    }
    if (consistency != null) {
        command.add("-Dgabbro.diagnostic.loaded-chunk-consistency=$consistency")
    }
    extraJvmArgs.forEach { command.add(it) }
    command.add("-jar")
    command.add("fabric-server-launch.jar")
    command.add("nogui")
    command.add("--offline")
    command.add("--world")
    command.add("baseline")
    command.add("--port")
    command.add(port)
    return command
}

fun enabledObservabilityFlags(): List<String> {
    return listOf(
        "-Dgabbro.observability.loop=true",
        "-Dgabbro.observability.phases=true",
        "-Dgabbro.observability.periodic=true",
        "-Dgabbro.observability.reportSeconds=1",
    )
}

fun loadedChunkLookupSetting(): String? {
    val value = findProperty("gabbro.optimization.loaded-chunk-lookup") ?: return null
    if (value !is String || (value != "true" && value != "false")) {
        throw GradleException("gabbro.optimization.loaded-chunk-lookup must be true or false")
    }
    return value
}

fun consistencySetting(): String? {
    val value = findProperty("gabbro.diagnostic.loaded-chunk-consistency") ?: return null
    if (value !is String || (value != "true" && value != "false")) {
        throw GradleException("gabbro.diagnostic.loaded-chunk-consistency must be true or false")
    }
    return value
}

fun rejectConsistencyDiagnostic() {
    if (findProperty("gabbro.diagnostic.loaded-chunk-consistency") != null) {
        throw GradleException(
            "gabbro.diagnostic.loaded-chunk-consistency is a startup diagnostic. Do not set it on benchmark, profileSession, clientBenchmark, or clientBenchmarkMatrix.",
        )
    }
}

fun observabilityArguments(): List<String> {
    val arguments = mutableListOf<String>()
    fun flag(property: String, argument: String) {
        val value = findProperty(property) ?: return
        if (value !is String || (value != "true" && value != "false")) {
            throw GradleException("$property must be true or false")
        }
        arguments += argument
        arguments += value
    }
    flag("gabbro.observability.loop", "--observability-loop-raw")
    flag("gabbro.observability.phases", "--observability-phases-raw")
    flag("gabbro.observability.periodic", "--observability-periodic-raw")
    val report = findProperty("gabbro.observability.reportSeconds")
    if (report != null) {
        if (report !is String || !report.matches(Regex("[0-9]{1,18}"))) {
            throw GradleException("gabbro.observability.reportSeconds must be an integer in range 1..86400")
        }
        arguments += "--observability-report-seconds-raw"
        arguments += report
    }
    return arguments
}

fun loadedChunkLookupArguments(): List<String> {
    val setting = loadedChunkLookupSetting()
    return if (setting == null) {
        listOf("--loaded-chunk-lookup-raw", "0", "--loaded-chunk-lookup-supplied", "no")
    } else {
        listOf("--loaded-chunk-lookup-raw", setting, "--loaded-chunk-lookup-supplied", "yes")
    }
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
                babricCommand(javaExecutable, port, loadedChunkLookupSetting(), consistencySetting()),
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
                        loadedChunkLookupSetting() ?: "false",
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

tasks.register("runGabbroObservabilityServer") {
    group = "verification"
    description = "Cold-starts Gabbro with loop, phases, and periodic observability, then initializes packet classes."
    dependsOn(verifyBabric, gabbroJar, "compileHarnessJava")
    doLast {
        val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
        val port = "35573"
        val workDir = layout.projectDirectory.dir("run/gabbro-observability-server").asFile
        prepareBabricWorkDir(workDir, port, gabbroJar.get().archiveFile.get().asFile)
        val logFile = workDir.resolve("logs/latest.log")
        logger.lifecycle("Cold start of Gabbro with observability enabled on 127.0.0.1:$port")
        val (exitCode, logText) = runStoppedServer(
            workDir,
            babricCommand(
                javaExecutable,
                port,
                loadedChunkLookupSetting(),
                consistencySetting(),
                enabledObservabilityFlags(),
            ),
            logFile,
            workDir.resolve("logs/stdout.log"),
            workDir.resolve("logs/stderr.log"),
            5,
        ) {
            callHarness("org.gabbromc.gabbro.harness.PacketInitProbe", "touch", "127.0.0.1", port)
        }
        val saved = workDir.resolve("logs/observability.log")
        saved.parentFile.mkdirs()
        saved.writeText(logText, Charsets.UTF_8)
        try {
            withRunChecks { checks ->
                call(
                    checks,
                    "requireObservabilityRun",
                    exitCode.toString(),
                    logText,
                    "127.0.0.1",
                    port,
                    version.toString(),
                    "8.0.1",
                    loadedChunkLookupSetting() ?: "false",
                    "GABBRO_OBS_CONFIG loop=true phases=true periodic=true reportSeconds=1",
                )
            }
            requireLevelDat(workDir)
        } catch (failure: RuntimeException) {
            throw explain(saved, logText, failure)
        }
        logger.lifecycle("Gabbro observability start reached ready, initialized packet classes, and its shutdown log passed.")
    }
}

tasks.register("smokeTest") {
    group = "verification"
    description = "Runs the original server, a cold Babric start, a cold then warm Gabbro start, and an enabled observability start."
    dependsOn("runOriginalServer", "runBabricServer", "runGabbroServer", "runGabbroObservabilityServer")
}

tasks.register<JavaExec>("differentialCheck") {
    group = "verification"
    description = "Runs loaded-chunk differential cases on disposable worlds. This is not a benchmark."
    dependsOn(verifyBabric, gabbroJar, "compileTestJava")
    classpath = sourceSets.named("test").get().runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.differential.LoadedChunkDifferential")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            val fixture = findProperty("gabbro.differential.fixture") as String?
                ?: "run/benchmarks/fixtures/20261212T145620273Z-3e99910e-prep/baseline"
            val arguments = mutableListOf(
                "--project", rootDir.absolutePath,
                "--java", javaExecutable.absolutePath,
                "--upstream", upstreamJar.asFile.absolutePath,
                "--babric", babricZip.asFile.absolutePath,
                "--gabbro", gabbro.absolutePath,
                "--fixture", fixture,
            )
            val report = findProperty("gabbro.differential.report") as String?
            if (!report.isNullOrBlank()) {
                arguments += "--report"
                arguments += report
            }
            return arguments
        }
    })
}

fun profileProbeArguments(): List<String> {
    if (findProperty("gabbro.bench.profileProbe") != "true") {
        return emptyList()
    }
    return listOf("--profile-probe-raw", "true", "--profile-probe-supplied", "yes")
}

fun suppliedProperty(name: String): Pair<String, String> {
    val value = findProperty(name) ?: return "0" to "no"
    if (value !is String) {
        throw GradleException("$name must be a string")
    }
    return value to "yes"
}

tasks.register<JavaExec>("clientBenchmark") {
    group = "gabbro"
    description = "Runs one short unattended connected-player diagnostic with the BTA client."
    dependsOn(verifyBabric, verifyClient, gabbroJar, testkitJar, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.ClientBenchmark")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            rejectConsistencyDiagnostic()
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            val testkit = testkitJar.get().archiveFile.get().asFile
            val arguments = mutableListOf(
                "--project-dir", rootDir.absolutePath,
                "--java", javaExecutable.absolutePath,
                "--upstream-jar", upstreamJar.asFile.absolutePath,
                "--babric-zip", babricZip.asFile.absolutePath,
                "--gabbro-jar", gabbro.absolutePath,
                "--testkit-jar", testkit.absolutePath,
                "--client-jar", clientJar.asFile.absolutePath,
                "--instance-zip", clientInstanceZip.asFile.absolutePath,
            )
            for ((property, argument) in listOf(
                "workload" to "workload",
                "warmup" to "warmup",
                "measure" to "measure",
                "runs" to "runs",
                "jfr" to "jfr",
                "serverProperties" to "server-properties",
                "prism" to "prism",
                "prismData" to "prism-data",
                "instance" to "instance",
                "clientJava" to "client-java",
                "backend" to "backend",
            )) {
                val supplied = suppliedProperty("gabbro.bench.$property")
                arguments += "--$argument-raw"
                arguments += supplied.first
                arguments += "--$argument-supplied"
                arguments += supplied.second
            }
            return arguments
        }
    })
}

tasks.register<JavaExec>("headlessClientBenchmark") {
    group = "gabbro"
    description = "Runs one TestKit session with the direct headless BTA client backend."
    dependsOn(verifyBabric, verifyClient, verifyHeadlessClient, gabbroJar, testkitJar, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.ClientBenchmark")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            rejectConsistencyDiagnostic()
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            val testkit = testkitJar.get().archiveFile.get().asFile
            val defaultClientJava = file("/usr/lib/jvm/temurin-17-jdk-amd64/bin/java")
            val arguments = mutableListOf(
                "--project-dir", rootDir.absolutePath,
                "--java", javaExecutable.absolutePath,
                "--upstream-jar", upstreamJar.asFile.absolutePath,
                "--babric-zip", babricZip.asFile.absolutePath,
                "--gabbro-jar", gabbro.absolutePath,
                "--testkit-jar", testkit.absolutePath,
                "--client-jar", clientJar.asFile.absolutePath,
                "--instance-zip", clientInstanceZip.asFile.absolutePath,
                "--backend-raw", "headless",
                "--backend-supplied", "yes",
            )
            for ((property, argument) in listOf(
                "workload" to "workload",
                "warmup" to "warmup",
                "measure" to "measure",
                "runs" to "runs",
                "jfr" to "jfr",
                "serverProperties" to "server-properties",
                "clientJava" to "client-java",
            )) {
                val supplied = suppliedProperty("gabbro.bench.$property")
                if (property == "clientJava" && supplied.second == "no" && defaultClientJava.isFile) {
                    arguments += "--client-java-raw"
                    arguments += defaultClientJava.absolutePath
                    arguments += "--client-java-supplied"
                    arguments += "yes"
                } else {
                    arguments += "--$argument-raw"
                    arguments += supplied.first
                    arguments += "--$argument-supplied"
                    arguments += supplied.second
                }
            }
            return arguments
        }
    })
}

tasks.register<JavaExec>("clientBenchmarkMatrix") {
    group = "gabbro"
    description = "Runs an ordered paired TestKit matrix through the existing client benchmark."
    dependsOn(verifyBabric, verifyClient, gabbroJar, testkitJar, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.MatrixRunner")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            rejectConsistencyDiagnostic()
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            val testkit = testkitJar.get().archiveFile.get().asFile
            val arguments = mutableListOf(
                "--project-dir", rootDir.absolutePath,
                "--java", javaExecutable.absolutePath,
                "--upstream-jar", upstreamJar.asFile.absolutePath,
                "--babric-zip", babricZip.asFile.absolutePath,
                "--gabbro-jar", gabbro.absolutePath,
                "--testkit-jar", testkit.absolutePath,
                "--client-jar", clientJar.asFile.absolutePath,
                "--instance-zip", clientInstanceZip.asFile.absolutePath,
            )
            val backend = suppliedProperty("gabbro.bench.backend")
            val defaultClientJava = file("/usr/lib/jvm/temurin-17-jdk-amd64/bin/java")
            for ((property, argument) in listOf(
                "matrix" to "matrix",
                "matrixId" to "matrix-id",
                "prism" to "prism",
                "prismData" to "prism-data",
                "instance" to "instance",
                "clientJava" to "client-java",
                "backend" to "backend",
            )) {
                val supplied = suppliedProperty("gabbro.bench.$property")
                if (property == "clientJava"
                    && supplied.second == "no"
                    && backend.first == "headless"
                    && defaultClientJava.isFile
                ) {
                    arguments += "--client-java-raw"
                    arguments += defaultClientJava.absolutePath
                    arguments += "--client-java-supplied"
                    arguments += "yes"
                } else {
                    arguments += "--$argument-raw"
                    arguments += supplied.first
                    arguments += "--$argument-supplied"
                    arguments += supplied.second
                }
            }
            return arguments
        }
    })
}

tasks.register<JavaExec>("headlessClientProfile") {
    group = "gabbro"
    description = "Records a diagnostic client JFR of one headless TestKit session. This is not benchmark evidence."
    dependsOn(verifyBabric, verifyClient, verifyHeadlessClient, gabbroJar, testkitJar, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.ClientBenchmark")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            rejectConsistencyDiagnostic()
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            val testkit = testkitJar.get().archiveFile.get().asFile
            val defaultClientJava = file("/usr/lib/jvm/temurin-17-jdk-amd64/bin/java")
            val arguments = mutableListOf(
                "--project-dir", rootDir.absolutePath,
                "--java", javaExecutable.absolutePath,
                "--upstream-jar", upstreamJar.asFile.absolutePath,
                "--babric-zip", babricZip.asFile.absolutePath,
                "--gabbro-jar", gabbro.absolutePath,
                "--testkit-jar", testkit.absolutePath,
                "--client-jar", clientJar.asFile.absolutePath,
                "--instance-zip", clientInstanceZip.asFile.absolutePath,
                "--backend-raw", "headless",
                "--backend-supplied", "yes",
                "--client-jfr-raw", "true",
                "--client-jfr-supplied", "yes",
            )
            for ((property, argument) in listOf(
                "workload" to "workload",
                "warmup" to "warmup",
                "measure" to "measure",
                "runs" to "runs",
                "serverProperties" to "server-properties",
                "clientJava" to "client-java",
            )) {
                val supplied = suppliedProperty("gabbro.bench.$property")
                if (property == "clientJava" && supplied.second == "no" && defaultClientJava.isFile) {
                    arguments += "--client-java-raw"
                    arguments += defaultClientJava.absolutePath
                    arguments += "--client-java-supplied"
                    arguments += "yes"
                } else {
                    arguments += "--$argument-raw"
                    arguments += supplied.first
                    arguments += "--$argument-supplied"
                    arguments += supplied.second
                }
            }
            return arguments
        }
    })
}

tasks.register<JavaExec>("benchmark") {
    group = "gabbro"
    description = "Runs idle benchmark configurations. Omitting gabbro.bench.configs runs original, Babric, and Gabbro."
    dependsOn(verifyBabric, gabbroJar, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.BenchmarkDriver")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            val arguments = mutableListOf(
                "--project-dir",
                rootDir.absolutePath,
                "--java",
                javaExecutable.absolutePath,
                "--upstream-jar",
                upstreamJar.asFile.absolutePath,
                "--babric-zip",
                babricZip.asFile.absolutePath,
                "--gabbro-jar",
                gabbro.absolutePath,
                "--mod-version",
                version.toString(),
                "--game-version",
                requireProperty(upstreamProperties, "version"),
            )
            for (name in listOf("warmup", "measure", "runs", "scenario", "jfr", "configs", "windows", "manual")) {
                val supplied = suppliedProperty("gabbro.bench.$name")
                arguments += "--$name-raw"
                arguments += supplied.first
                arguments += "--$name-supplied"
                arguments += supplied.second
            }
            arguments += loadedChunkLookupArguments()
            arguments += observabilityArguments()
            rejectConsistencyDiagnostic()
            return arguments
        }
    })
}

tasks.register<JavaExec>("profileSession") {
    group = "gabbro"
    description = "Starts one loopback Gabbro server and leaves measurement windows to the console."
    dependsOn(verifyBabric, gabbroJar, "compileHarnessJava")
    classpath = harnessSource.runtimeClasspath
    mainClass.set("org.gabbromc.gabbro.harness.bench.BenchmarkDriver")
    workingDir = rootDir
    javaLauncher.set(serverLauncher)
    standardInput = System.`in`
    outputs.upToDateWhen { false }
    argumentProviders.add(object : CommandLineArgumentProvider {
        override fun asArguments(): Iterable<String> {
            rejectConsistencyDiagnostic()
            val javaExecutable = resolveServerJava(serverJavaProperty.orNull)
            val gabbro = gabbroJar.get().archiveFile.get().asFile
            return listOf(
                "--project-dir", rootDir.absolutePath,
                "--java", javaExecutable.absolutePath,
                "--upstream-jar", upstreamJar.asFile.absolutePath,
                "--babric-zip", babricZip.asFile.absolutePath,
                "--gabbro-jar", gabbro.absolutePath,
                "--mod-version", version.toString(),
                "--game-version", requireProperty(upstreamProperties, "version"),
                "--warmup-raw", "0", "--warmup-supplied", "no",
                "--measure-raw", "0", "--measure-supplied", "no",
                "--runs-raw", "1", "--runs-supplied", "yes",
                "--scenario-raw", "warm", "--scenario-supplied", "yes",
                "--jfr-raw", "false", "--jfr-supplied", "yes",
                "--configs-raw", "gabbro", "--configs-supplied", "yes",
                "--windows-raw", "0", "--windows-supplied", "no",
                "--manual-raw", "true", "--manual-supplied", "yes",
            ) + profileProbeArguments() + loadedChunkLookupArguments() + observabilityArguments()
        }
    })
}

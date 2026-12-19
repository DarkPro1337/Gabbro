package org.gabbromc.gabbro.testkit.client;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.PlayerLocal;
import net.minecraft.client.gui.ScreenConnectFailed;
import net.minecraft.client.gui.ScreenMainMenu;
import net.minecraft.client.gui.ScreenPause;
import net.minecraft.client.gui.error.ScreenBadJavaArch;
import net.minecraft.client.gui.error.ScreenMissingMinecraft;
import net.minecraft.client.option.GameSettings;
import net.minecraft.client.world.WorldClientMP;
import net.minecraft.core.block.Block;
import net.minecraft.core.util.helper.Side;
import net.minecraft.core.world.Dimension;
import net.minecraft.core.world.pos.ChunkPos;
import net.minecraft.core.world.pos.TilePos;
import org.gabbromc.gabbro.testkit.ControlLines;
import org.gabbromc.gabbro.testkit.PlayerSample;
import org.gabbromc.gabbro.testkit.RouteBounds;
import org.gabbromc.gabbro.testkit.WorkloadMachine;

/**
 * Game-thread owner for one TestKit session. The socket thread only moves lines.
 */
public final class TestKitRuntime {
    private static final ConcurrentLinkedQueue<String> inbound = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<String> outbound = new ConcurrentLinkedQueue<>();
    private static final WorkloadMachine machine = new WorkloadMachine();
    private static volatile Movement movement = Movement.inactive();
    private static volatile boolean stopControl;
    private static volatile boolean connectionLost;
    private static Thread gameThread;
    private static String pending;
    private static boolean readySent;
    private static boolean failureSent;
    private static PlayerSample lastSample;
    private static boolean optionsApplied;
    private static int exitDelay = -1;
    private static int blockedTicks;
    private static int prepareTicks;
    private static int digX = Integer.MIN_VALUE;
    private static int digY = Integer.MIN_VALUE;
    private static int digZ = Integer.MIN_VALUE;
    private static boolean holdingDig;
    private static int loggedWaypoint = Integer.MIN_VALUE;
    private static float loggedTurn;

    private TestKitRuntime() {
    }

    public static boolean enabled() {
        return token() != null;
    }

    public static void startControl() {
        Thread thread = new Thread(TestKitRuntime::controlLoop, "gabbro-testkit-control");
        thread.setDaemon(false);
        thread.start();
    }

    public static void connect(Minecraft minecraft) {
        if (!enabled()) {
            return;
        }
        minecraft.setServer(loopbackHost("gabbro.testkit.serverHost"), integerProperty("gabbro.testkit.serverPort"));
    }

    public static void applyOptions() {
        if (!enabled() || optionsApplied) {
            return;
        }
        GameSettings.PAUSE_ON_LOST_FOCUS.set(Boolean.FALSE);
        GameSettings.ENABLE_VSYNC.set(Boolean.FALSE);
        GameSettings.ENABLE_VSYNC.onUpdate();
        GameSettings.CLOUDS.set(Boolean.FALSE);
        GameSettings.CUSTOM_FPS_LIMIT.set(Integer.valueOf(30));
        GameSettings.CUSTOM_FPS_LIMIT.onUpdate();
        GameSettings.DISCORD_RICH_PRESENCE.set(Boolean.FALSE);
        optionsApplied = true;
    }

    public static void onTick(Minecraft minecraft) {
        if (!enabled()) {
            return;
        }
        Thread current = Thread.currentThread();
        if (gameThread == null) {
            gameThread = current;
        }
        if (current != gameThread) {
            return;
        }
        holdingDig = false;
        if (exitDelay >= 0) {
            if (exitDelay == 0) {
                minecraft.shutdown();
                System.exit(0);
            }
            exitDelay--;
            return;
        }
        if (minecraft.currentScreen instanceof ScreenPause) {
            minecraft.displayScreen(null);
        }
        if (minecraft.currentWorld instanceof WorldClientMP) {
            minecraft.isGamePaused = false;
        }
        drain(minecraft);
        if (machine.phase() == WorkloadMachine.Phase.EXITING) {
            beginExit(minecraft);
            return;
        }
        if (failureSent) {
            movement = new Movement(true, 0F, 0F);
            return;
        }
        if (connectionLost && machine.phase() != WorkloadMachine.Phase.IDLE) {
            reportFailure(lastSample == null ? new PlayerSample(0D, 0D, 0D, 0) : lastSample, "connection");
            return;
        }
        if (machine.phase() == WorkloadMachine.Phase.FAILED) {
            reportFailure(lastSample == null ? new PlayerSample(0D, 0D, 0D, 0) : lastSample, machine.failure());
            return;
        }
        if (readySent && minecraft.currentScreen != null) {
            blockedTicks++;
            if (blockedTicks == 1 || blockedTicks % 20 == 0) {
                TestKitClient.LOGGER.info("GABBRO_TESTKIT_SCREEN {}", minecraft.currentScreen.getClass().getName());
            }
            if (blockedTicks >= 40) {
                PlayerSample sample = minecraft.thePlayer == null
                        ? (lastSample == null ? new PlayerSample(0D, 0D, 0D, 0) : lastSample)
                        : sample(minecraft);
                reportFailure(sample, "screen");
            }
            return;
        }
        blockedTicks = 0;
        if (!usable(minecraft)) {
            if (readySent && minecraft.thePlayer == null) {
                reportFailure(lastSample == null ? new PlayerSample(0D, 0D, 0D, 0) : lastSample, "connection");
            }
            return;
        }
        PlayerSample sample = sample(minecraft);
        lastSample = sample;
        if (!readySent) {
            if (sample.dimension != Dimension.OVERWORLD.id) {
                reportFailure(sample, "dimension");
                return;
            }
            send("READY", sample, 0L, Map.of());
            readySent = true;
            TestKitClient.LOGGER.info("GABBRO_TESTKIT_READY");
        }
        if (minecraft.currentScreen != null
                && (machine.phase() == WorkloadMachine.Phase.RUNNING
                        || machine.phase() == WorkloadMachine.Phase.PREPARED)) {
            reportFailure(sample, "screen");
            return;
        }
        WorkloadMachine.Step step = machine.tick(sample);
        noteSteering(step);
        boolean active = step.phase != WorkloadMachine.Phase.IDLE
                && step.phase != WorkloadMachine.Phase.FAILED
                && step.phase != WorkloadMachine.Phase.EXITING;
        movement = new Movement(active, step.moving ? 1F : 0F, step.yaw);
        if (step.phase == WorkloadMachine.Phase.PREPARING) {
            holdingDig = digEmbedded(minecraft, minecraft.thePlayer)
                    || digAhead(minecraft, minecraft.thePlayer, step.yaw);
            if (!holdingDig) {
                digX = Integer.MIN_VALUE;
            } else {
                machine.forgiveStall();
            }
            prepareTicks++;
            if (prepareTicks % 20 == 0) {
                send("PROGRESS", sample, prepareTicks, step.fields);
            }
        } else {
            holdingDig = false;
        }
        if (step.report != null) {
            send(step.report, sample, step.ticks, step.fields);
            if ("FAILED".equals(step.report)) {
                failureSent = true;
                movement = new Movement(true, 0F, 0F);
                TestKitClient.LOGGER.info("GABBRO_TESTKIT_FAILED reason={}", step.failure);
            }
        }
    }

    public static Movement movement() {
        return movement;
    }

    public static boolean holdingDig() {
        return holdingDig;
    }

    private static void noteSteering(WorkloadMachine.Step step) {
        if (step.phase != WorkloadMachine.Phase.RUNNING || step.fields == null) {
            return;
        }
        String waypoint = step.fields.get("waypoint");
        String turnText = step.fields.get("turn");
        String yaw = step.fields.get("yaw");
        if (waypoint == null || turnText == null || yaw == null) {
            return;
        }
        int index;
        float turn;
        try {
            index = Integer.parseInt(waypoint);
            turn = Float.parseFloat(turnText);
        } catch (NumberFormatException exception) {
            return;
        }
        boolean changed = loggedWaypoint != Integer.MIN_VALUE && index != loggedWaypoint;
        boolean reversed = loggedTurn * turn < 0F && Math.abs(loggedTurn) >= 5F && Math.abs(turn) >= 5F;
        if (changed || reversed) {
            TestKitClient.LOGGER.info(
                    "GABBRO_TESTKIT_STEER waypoint={} yaw={} turn={} reversal={}",
                    index,
                    yaw,
                    turnText,
                    reversed);
        }
        loggedWaypoint = index;
        if (turn != 0F) {
            loggedTurn = turn;
        }
    }

    private static void drain(Minecraft minecraft) {
        if (pending == null) {
            pending = inbound.poll();
        }
        if (pending == null) {
            return;
        }
        ControlLines.Message message;
        try {
            message = ControlLines.parse(pending);
        } catch (IllegalArgumentException exception) {
            pending = null;
            if (minecraft.thePlayer != null) {
                reportFailure(sample(minecraft), "protocol");
            }
            return;
        }
        if ("PREPARE".equals(message.type) && !usable(minecraft)) {
            return;
        }
        pending = null;
        switch (message.type) {
            case "PREPARE" -> {
                loggedWaypoint = Integer.MIN_VALUE;
                loggedTurn = 0F;
                machine.prepare(message.field("workload"), sample(minecraft).dimension);
            }
            case "START" -> machine.start();
            case "STOP" -> {
                machine.stop();
                if (machine.phase() == WorkloadMachine.Phase.STOPPED && lastSample != null) {
                    Map<String, String> fields = machine.lastStep() == null ? machine.progressFields() : machine.lastStep().fields;
                    send("STOPPED", lastSample, machine.ticks(), fields);
                    send("COMPLETED", lastSample, machine.ticks(), fields);
                }
            }
            case "DISCONNECT" -> machine.disconnect();
            default -> {
                reportFailure(sample(minecraft), "protocol");
                return;
            }
        }
        if (machine.phase() == WorkloadMachine.Phase.FAILED && minecraft.thePlayer != null) {
            reportFailure(sample(minecraft), machine.failure().isEmpty() ? "phase" : machine.failure());
        }
    }

    private static void beginExit(Minecraft minecraft) {
        if (minecraft.currentWorld instanceof WorldClientMP world) {
            world.sendQuittingDisconnectingPacket();
        }
        sendRaw(ControlLines.exiting());
        stopControl = true;
        exitDelay = 2;
    }

    private static boolean digEmbedded(Minecraft minecraft, PlayerLocal player) {
        if (player == null || minecraft.playerController == null) {
            return false;
        }
        int minX = (int) Math.floor(player.bb.minX);
        int maxX = (int) Math.floor(player.bb.maxX - 1.0E-6D);
        int minY = (int) Math.floor(player.bb.minY);
        int maxY = (int) Math.floor(player.bb.maxY - 1.0E-6D);
        int minZ = (int) Math.floor(player.bb.minZ);
        int maxZ = (int) Math.floor(player.bb.maxZ - 1.0E-6D);
        if (collidable(minecraft, digX, digY, digZ)
                && digX >= minX && digX <= maxX
                && digY >= minY && digY <= maxY
                && digZ >= minZ && digZ <= maxZ
                && dig(minecraft, digX, digY, digZ)) {
            return true;
        }
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (dig(minecraft, x, y, z)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean digAhead(Minecraft minecraft, PlayerLocal player, float yaw) {
        if (player == null || minecraft.playerController == null) {
            return false;
        }
        double radians = Math.toRadians(yaw);
        double ahead = 0.55D;
        int x = (int) Math.floor(player.x + (-Math.sin(radians) * ahead));
        int y = (int) Math.floor(player.y + 0.05D);
        int z = (int) Math.floor(player.z + (Math.cos(radians) * ahead));
        boolean feet = collidable(minecraft, x, y, z);
        boolean head = collidable(minecraft, x, y + 1, z);
        boolean above = collidable(minecraft, x, y + 2, z);
        if (feet && !head && !above) {
            return false;
        }
        return dig(minecraft, x, y, z) || dig(minecraft, x, y + 1, z);
    }

    private static boolean collidable(Minecraft minecraft, int x, int y, int z) {
        if (x == Integer.MIN_VALUE) {
            return false;
        }
        Block<?> block = minecraft.thePlayer.world.getBlockType(new TilePos(x, y, z));
        return block != null && block.isCollidable();
    }

    private static boolean dig(Minecraft minecraft, int x, int y, int z) {
        TilePos pos = new TilePos(x, y, z);
        Block<?> block = minecraft.thePlayer.world.getBlockType(pos);
        if (block == null || !block.isCollidable()) {
            return false;
        }
        if (x != digX || y != digY || z != digZ) {
            digX = x;
            digY = y;
            digZ = z;
            TestKitClient.LOGGER.info("GABBRO_TESTKIT_DIG x={} y={} z={} id={}", x, y, z, block.id());
            minecraft.playerController.startDestroyBlock(pos, Side.TOP, 0.5D, 0.5D, false);
        } else {
            minecraft.playerController.continueDestroyBlock(pos, Side.TOP, 0.5D, 0.5D);
        }
        return true;
    }

    private static boolean usable(Minecraft minecraft) {
        if (minecraft.thePlayer == null || !(minecraft.currentWorld instanceof WorldClientMP world)) {
            return false;
        }
        if (minecraft.currentScreen instanceof ScreenConnectFailed) {
            reportFailure(sample(minecraft), "connection");
            return false;
        }
        if (minecraft.currentScreen instanceof ScreenMissingMinecraft) {
            reportFailure(sampleOrOrigin(minecraft), "missing-minecraft");
            return false;
        }
        if (minecraft.currentScreen instanceof ScreenBadJavaArch) {
            reportFailure(sampleOrOrigin(minecraft), "java-arch");
            return false;
        }
        if (!readySent
                && minecraft.thePlayer == null
                && minecraft.currentScreen instanceof ScreenMainMenu) {
            reportFailure(sampleOrOrigin(minecraft), "menu");
            return false;
        }
        if (minecraft.currentScreen != null) {
            return false;
        }
        PlayerLocal player = minecraft.thePlayer;
        int chunkX = Math.floorDiv(RouteBounds.block(player.x), 16);
        int chunkZ = Math.floorDiv(RouteBounds.block(player.z), 16);
        return world.isChunkLoaded(new ChunkPos(chunkX, chunkZ));
    }

    private static PlayerSample sample(Minecraft minecraft) {
        PlayerLocal player = minecraft.thePlayer;
        int dimension = minecraft.currentWorld == null ? Integer.MIN_VALUE : minecraft.currentWorld.dimension.id;
        return new PlayerSample(player.x, player.y, player.z, dimension);
    }

    private static PlayerSample sampleOrOrigin(Minecraft minecraft) {
        if (minecraft.thePlayer == null) {
            return lastSample == null ? new PlayerSample(0D, 0D, 0D, 0) : lastSample;
        }
        return sample(minecraft);
    }

    private static void reportFailure(PlayerSample sample, String reason) {
        if (failureSent) {
            return;
        }
        failureSent = true;
        machine.fail(reason);
        send("FAILED", sample, 0L, Map.of("reason", machine.failure()));
        movement = new Movement(true, 0F, 0F);
        TestKitClient.LOGGER.info("GABBRO_TESTKIT_FAILED reason={}", machine.failure());
    }

    private static void send(String type, PlayerSample sample, long ticks, Map<String, String> fields) {
        sendRaw(ControlLines.status(type, sample, ticks, fields));
    }

    private static void sendRaw(String line) {
        outbound.add(line);
    }

    private static void controlLoop() {
        String host = loopbackHost("gabbro.testkit.controlHost");
        int port = integerProperty("gabbro.testkit.controlPort");
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 10_000);
            InetAddress remote = socket.getInetAddress();
            if (remote == null || !remote.isLoopbackAddress()) {
                throw new IllegalStateException("control channel is not loopback");
            }
            socket.setTcpNoDelay(true);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
                write(writer, ControlLines.hello(token(), ProcessHandle.current().pid()));
                TestKitClient.LOGGER.info("GABBRO_TESTKIT_CONNECTED");
                while (!stopControl || !outbound.isEmpty()) {
                    String outgoing;
                    while ((outgoing = outbound.poll()) != null) {
                        write(writer, outgoing);
                    }
                    socket.setSoTimeout(50);
                    try {
                        String incoming = reader.readLine();
                        if (incoming == null) {
                            if (!stopControl) {
                                connectionLost = true;
                            }
                            break;
                        }
                        inbound.add(incoming);
                    } catch (java.net.SocketTimeoutException ignored) {
                        // The game thread owns the next command. This thread only polls.
                    }
                }
            }
        } catch (Exception exception) {
            if (!stopControl) {
                TestKitClient.LOGGER.error("GABBRO_TESTKIT_FAILED reason=control");
                System.exit(1);
            }
        }
    }

    private static void write(BufferedWriter writer, String line) throws java.io.IOException {
        writer.write(line);
        writer.write('\n');
        writer.flush();
    }

    private static String token() {
        String value = System.getProperty("gabbro.testkit.token", "").trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            ControlLines.requireToken(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("gabbro.testkit.token is not a session id");
        }
        return value;
    }

    private static String loopbackHost(String property) {
        String host = System.getProperty(property, "127.0.0.1").trim();
        if (!host.equals("127.0.0.1") && !host.equals("localhost")) {
            throw new IllegalStateException(property + " must be loopback");
        }
        return host.equals("localhost") ? "127.0.0.1" : host;
    }

    private static int integerProperty(String property) {
        String raw = System.getProperty(property, "").trim();
        if (!raw.matches("[0-9]{1,5}")) {
            throw new IllegalStateException(property + " is not a port");
        }
        int port = Integer.parseInt(raw);
        if (port < 1 || port > 65535) {
            throw new IllegalStateException(property + " is not a port");
        }
        return port;
    }

    public static final class Movement {
        public final boolean active;
        public final float forward;
        public final float yaw;

        Movement(boolean active, float forward, float yaw) {
            this.active = active;
            this.forward = forward;
            this.yaw = yaw;
        }

        static Movement inactive() {
            return new Movement(false, 0F, 0F);
        }
    }
}

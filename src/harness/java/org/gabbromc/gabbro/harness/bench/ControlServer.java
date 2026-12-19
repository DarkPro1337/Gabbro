package org.gabbromc.gabbro.harness.bench;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.gabbromc.gabbro.testkit.ControlLines;
import org.gabbromc.gabbro.testkit.PlayerSample;

/** Loopback acceptor for one TestKit client. A mismatched token closes the socket. */
final class ControlServer implements AutoCloseable {
    private final ServerSocket server;
    private final List<ControlLines.Message> messages = new ArrayList<>();
    private final Object monitor = new Object();
    private Socket socket;
    private BufferedWriter writer;
    private final java.util.LinkedHashMap<String, Long> arrivedAt = new java.util.LinkedHashMap<>();
    private volatile boolean closed;
    private long clientPid = -1L;

    private ControlServer(ServerSocket server) {
        this.server = server;
    }

    static ControlServer open() throws IOException {
        ServerSocket server = new ServerSocket();
        server.bind(new InetSocketAddress("127.0.0.1", 0));
        if (!server.getInetAddress().isLoopbackAddress()) {
            server.close();
            throw new IllegalStateException("control socket is not bound to loopback");
        }
        return new ControlServer(server);
    }

    int port() {
        return server.getLocalPort();
    }

    long clientPid() {
        return clientPid;
    }

    /** Nanoseconds from {@link System#nanoTime()} when this type was first read. {@code -1} if it never arrived. */
    long arrivedAt(String type) {
        synchronized (monitor) {
            Long value = arrivedAt.get(type);
            return value == null ? -1L : value;
        }
    }

    List<ControlLines.Message> messages() {
        synchronized (monitor) {
            return List.copyOf(messages);
        }
    }

    void acceptHello(String token, long timeoutMillis) throws IOException {
        acceptHello(token, timeoutMillis, () -> "");
    }

    void acceptHello(String token, long timeoutMillis, java.util.function.Supplier<String> abortReason)
            throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        Socket accepted = null;
        while (accepted == null) {
            String abort = abortReason == null ? "" : abortReason.get();
            if (abort != null && !abort.isBlank()) {
                throw new IllegalStateException(abort);
            }
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (remaining <= 0L) {
                throw new java.net.SocketTimeoutException("client hello timed out");
            }
            server.setSoTimeout(bounded(Math.min(500L, remaining)));
            try {
                accepted = server.accept();
            } catch (java.net.SocketTimeoutException ignored) {
                // Recheck the client process and crash markers before waiting again.
            }
        }
        InetAddress remote = accepted.getInetAddress();
        if (remote == null || !remote.isLoopbackAddress()) {
            accepted.close();
            throw new IllegalStateException("rejected a control connection that was not loopback");
        }
        accepted.setTcpNoDelay(true);
        socket = accepted;
        BufferedReader reader = new BufferedReader(new InputStreamReader(accepted.getInputStream(), StandardCharsets.UTF_8));
        writer = new BufferedWriter(new OutputStreamWriter(accepted.getOutputStream(), StandardCharsets.UTF_8));
        accepted.setSoTimeout(bounded(timeoutMillis));
        String line = reader.readLine();
        ControlLines.Message hello = parseOrNull(line);
        if (hello == null || !"HELLO".equals(hello.type) || !token.equals(hello.field("token"))) {
            reject();
            throw new IllegalStateException("client hello was rejected");
        }
        clientPid = Long.parseLong(hello.field("pid"));
        accepted.setSoTimeout(0);
        Thread thread = new Thread(() -> readLoop(reader), "gabbro-testkit-accept");
        thread.setDaemon(true);
        thread.start();
    }

    void send(String line) throws IOException {
        if (writer == null) {
            throw new IllegalStateException("control channel is not connected");
        }
        writer.write(line);
        writer.write('\n');
        writer.flush();
    }

    ControlLines.Message await(Predicate<ControlLines.Message> match, long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        int index = 0;
        while (System.nanoTime() < deadline) {
            synchronized (monitor) {
                while (index < messages.size()) {
                    ControlLines.Message message = messages.get(index++);
                    if ("FAILED".equals(message.type) || match.test(message)) {
                        return message;
                    }
                }
                monitor.wait(50L);
            }
        }
        return null;
    }

    private void readLoop(BufferedReader reader) {
        try {
            String line;
            while (!closed && (line = reader.readLine()) != null) {
                ControlLines.Message message = parseOrNull(line);
                if (message == null) {
                    message = failure("protocol");
                }
                synchronized (monitor) {
                    messages.add(message);
                    arrivedAt.putIfAbsent(message.type, System.nanoTime());
                    monitor.notifyAll();
                }
            }
        } catch (IOException exception) {
            if (!closed) {
                synchronized (monitor) {
                    messages.add(failure("connection"));
                    monitor.notifyAll();
                }
            }
        }
    }

    private static ControlLines.Message parseOrNull(String line) {
        try {
            return ControlLines.parse(line);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static ControlLines.Message failure(String reason) {
        return ControlLines.parse(ControlLines.status("FAILED", new PlayerSample(0D, 0D, 0D, 0), 0L, java.util.Map.of("reason", reason)));
    }

    private void reject() throws IOException {
        if (writer != null) {
            writer.write("REJECT\n");
            writer.flush();
        }
        close();
    }

    private static int bounded(long timeoutMillis) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, timeoutMillis));
    }

    @Override
    public void close() {
        closed = true;
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
            // The client process is stopped separately.
        }
        try {
            server.close();
        } catch (IOException ignored) {
            // The port is released when the socket closes.
        }
    }
}

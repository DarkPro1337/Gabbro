package org.gabbromc.gabbro.harness;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Opens a loopback TCP connection and writes one packet-id byte. The dedicated server's read
 * thread then calls {@code Packet.readPacket}, whose static initializer registers
 * {@code PacketBlockRegionUpdate}. That load applies the phase mixin when phases are enabled.
 * This is not a BTA client login.
 */
public final class PacketInitProbe {
    private PacketInitProbe() {
    }

    public static void touch(String host, String port) {
        int parsed;
        try {
            parsed = Integer.parseInt(port);
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("Packet initialization probe port is not a number: " + port);
        }
        IOException last = null;
        long deadline = System.nanoTime() + 15_000_000_000L;
        while (System.nanoTime() < deadline) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, parsed), 2_000);
                OutputStream output = socket.getOutputStream();
                output.write(2);
                output.flush();
                return;
            } catch (IOException exception) {
                last = exception;
                try {
                    Thread.sleep(200);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Packet initialization probe was interrupted", interrupted);
                }
            }
        }
        throw new IllegalStateException(
                "Packet initialization probe could not connect to " + host + ":" + port,
                last);
    }
}

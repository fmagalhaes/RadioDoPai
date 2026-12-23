package pt.radiodopai.spotify;

import android.net.LocalServerSocket;
import android.net.LocalSocket;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Use Android's configured system resolver for the local glibc process. */
public final class DnsBridge implements Closeable {
    public final String name = "radiodopai.soloist." + UUID.randomUUID();
    private final LocalServerSocket server;
    private final ExecutorService workers = Executors.newFixedThreadPool(4);
    private final Set<LocalSocket> connections = ConcurrentHashMap.newKeySet();
    private final File report;
    private final AtomicInteger resolved = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();

    public DnsBridge(File report) throws IOException {
        this.report = report;
        server = new LocalServerSocket(name);
        new Thread(() -> {
            while (!workers.isShutdown()) {
                try {
                    LocalSocket client = server.accept();
                    connections.add(client);
                    try { workers.execute(() -> lookup(client)); }
                    catch (java.util.concurrent.RejectedExecutionException e) {
                        connections.remove(client);
                        client.close();
                    }
                } catch (IOException e) {
                    break;
                }
            }
        }, "soloist-dns").start();
    }

    private void lookup(LocalSocket client) {
        try (LocalSocket connection = client) {
            if (connection.getPeerCredentials().getUid() != android.os.Process.myUid()) return;
            connection.setSoTimeout(10000);
            DataInputStream input = new DataInputStream(connection.getInputStream());
            DataOutputStream output = new DataOutputStream(connection.getOutputStream());
            int length = input.readUnsignedShort();
            if (length < 1 || length > 253) return;
            byte[] domain = new byte[length];
            input.readFully(domain);
            InetAddress[] addresses;
            try {
                addresses = InetAddress.getAllByName(new String(domain, StandardCharsets.US_ASCII));
                resolved.incrementAndGet();
            } catch (IOException e) {
                addresses = new InetAddress[0];
                failed.incrementAndGet();
            }
            int count = Math.min(addresses.length, 32);
            output.writeByte(count);
            for (int i = 0; i < count; i++) {
                byte[] address = addresses[i].getAddress();
                output.writeByte(address.length);
                output.write(address);
            }
            output.flush();
        } catch (IOException ignored) {
            failed.incrementAndGet();
        } finally {
            connections.remove(client);
            try {
                Files.write(report.toPath(), ("DNS Android: " + resolved.get() + " respostas, " + failed.get()
                        + " falhas\n").getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) { }
        }
    }

    @Override public void close() throws IOException {
        workers.shutdownNow();
        try {
            server.close();
        } finally {
            for (LocalSocket connection : connections) {
                try { connection.close(); } catch (IOException ignored) { }
            }
        }
    }
}

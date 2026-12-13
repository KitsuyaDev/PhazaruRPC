package dev.kitsuya.rpc;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static java.nio.charset.StandardCharsets.UTF_8;

// All transport operations run on daemon threads. Only the latest requested activity is retained.
final class Discord {
    private static final String APPLICATION_ID = "1581583350500696217";
    private record Desired(String app, JsonObject activity, long generation) {}
    private volatile Desired desired = new Desired("", null, 0);
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("Pharazu IPC").factory());
    private final AtomicLong sequence = new AtomicLong();
    private Link link;
    private Desired sent;
    private long retry, next;
    private int delay = 2;

    interface Connector { ByteChannel connect() throws IOException; }
    private final Connector connector;

    Discord() { this(Discord::open); }
    Discord(Connector connector) {
        this.connector = connector;
        worker.scheduleWithFixedDelay(this::pump, 0, 250, TimeUnit.MILLISECONDS);
    }

    void set(JsonObject activity, long generation) {
        desired = new Desired(APPLICATION_ID, activity, generation);
    }

    void shutdown() {
        desired = new Desired("", null, 0);
        try { worker.submit(this::pump).get(500, TimeUnit.MILLISECONDS); }
        catch (Exception ignored) { /* OS closes the pipe on exit */ }
        worker.shutdownNow();
    }

    private void pump() {
        long now = System.nanoTime();
        Desired target = desired;
        try {
            if (link != null && (target.activity == null || !link.app.equals(target.app))) {
                if (link.ready) link.activity(null);
                close();
                retry = 0;
            }
            if (target.activity == null) return;
            if (link == null) {
                if (now < retry) return;
                link = new Link(target);
                link.start();
            }
            if (link.failed || (!link.ready && now - link.started > 8_000_000_000L))
                throw new IOException();
            // Never clear or reconnect for a phase or privacy change. Replace the old activity in place.
            boolean urgent = sent != null && sent.generation != target.generation;
            if (link.ready && (now >= next || urgent) && !target.equals(sent) && target == desired) {
                link.activity(target.activity);
                sent = target;
                next = now + 5_000_000_000L;
                delay = 2;
            }
        } catch (Exception | LinkageError error) {
            close();
            retry = now + delay * 1_000_000_000L;
            delay = Math.min(60, delay * 2);
        }
    }

    private void close() {
        if (link != null) try { link.transport.close(); } catch (IOException ignored) {}
        link = null;
        sent = null;
    }

    private static ByteChannel open() throws IOException {
        boolean win = System.getProperty("os.name").startsWith("Windows");
        var dirs = new LinkedHashSet<String>();
        if (!win) for (String key : List.of("XDG_RUNTIME_DIR","TMPDIR","TMP","TEMP")) {
            String dir = System.getenv(key);
            if (dir != null) dirs.add(dir);
        }
        dirs.add("/tmp");
        for (String dir : dirs) for (int i = 0; i < 10; i++) {
            String name = "discord-ipc-" + i;
            try {
                if (win) return new WindowsPipe(name);
                return SocketChannel.open(UnixDomainSocketAddress.of(Path.of(dir, name)));
            } catch (IOException ignored) {}
        }
        throw new IOException("No local Discord");
    }

    private final class Link {
        final ByteChannel transport = connector.connect();
        final String app;
        final long started = System.nanoTime();
        volatile boolean ready, failed;

        Link(Desired target) throws IOException {
            app = target.app;

        }

        void start() throws IOException {
            JsonObject hello = new JsonObject();
            hello.addProperty("v", 1);
            hello.addProperty("client_id", app);
            frame(0, hello.toString().getBytes(UTF_8));
            Thread.ofPlatform().daemon().name("Pharazu Discord events").start(this::listen);
        }

        void activity(JsonObject value) throws IOException {
            JsonObject args = new JsonObject(), message = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            args.add("activity", value);
            message.addProperty("cmd", "SET_ACTIVITY");
            message.add("args", args);
            message.addProperty("nonce", Long.toString(sequence.incrementAndGet()));
            frame(1, message.toString().getBytes(UTF_8));
        }

        synchronized void frame(int opcode, byte[] data) throws IOException {
            ByteBuffer b = ByteBuffer.allocate(8 + data.length).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(opcode).putInt(data.length).put(data).flip();
            while (b.hasRemaining()) transport.write(b);
        }

        ByteBuffer read(int n) throws IOException {
            if (n < 0 || n > 1048576) throw new IOException();
            var b = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);
            while (b.hasRemaining()) if (transport.read(b) < 0) throw new EOFException();
            return b.flip();
        }

        void listen() {
            try {
                while (true) {
                    var header = read(8);
                    int op = header.getInt();
                    byte[] data = read(header.getInt()).array();
                    if (op == 2) break;
                    if (op == 3) frame(4, data);
                    if (op != 1) continue;
                    JsonElement event = JsonParser.parseString(new String(data, UTF_8)).getAsJsonObject().get("evt");
                    if (new JsonPrimitive("READY").equals(event)) ready = true;
                    if (new JsonPrimitive("ERROR").equals(event)) break;
                }
            } catch (Exception ignored) {
            } finally { failed = true; }
        }
    }
}








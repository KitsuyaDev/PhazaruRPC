package dev.kitsuya.rpc;

import java.net.*;
import java.util.UUID;
import java.util.concurrent.*;

final class Head {
    private UUID owner;
    private long expires;
    private CompletableFuture<String> result;

    String get(UUID id) {
        long now = System.currentTimeMillis();
        if (!id.equals(owner) || now >= expires) {
            owner = id;
            expires = now + 300_000;
            String url = "https://mc-heads.net/avatar/" + id.toString().replace("-", "") + "/128";
            result = CompletableFuture.supplyAsync(() -> check(url));
        }
        return result.getNow(null);
    }

    private static String check(String url) {
        try {
            var con = (HttpURLConnection) URI.create(url).toURL().openConnection();
            con.setConnectTimeout(3000);
            con.setReadTimeout(4000);
            con.setInstanceFollowRedirects(false);
            try (var in = new java.io.DataInputStream(con.getInputStream())) {
                return in.readLong() == 0x89504E470D0A1A0AL ? url : null;
            } finally { con.disconnect(); }
        } catch (Exception ignored) { return null; }
    }
}

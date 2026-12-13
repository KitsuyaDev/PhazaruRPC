package dev.kitsuya.rpc;

import com.google.gson.*;
import java.util.*;
import java.util.function.Function;

final class Activity {
    static final String INVITE = "https://discord.gg/H9cHaETnmw";
    static final String MENU = "✦ Awaiting Reincarnation";
    static final String CONNECT = "✦ Reincarnating...";
    static final String WAIT = "✦ Awakening...";

    static String playing(Settings s, String name) {
        return s.username ? "✦ Reincarnated as " + name : "✦ Reincarnated";
    }

    static String state(Settings s, Progress p, long seconds, Function<String,String> translate) {
        var parts = new ArrayList<String>();
        if (s.unique == Settings.Mode.Unknown) parts.add("Unknown Unique");
        if (s.unique == Settings.Mode.Visible && !p.unique().isEmpty()) {
            int index = Math.floorMod(seconds / s.interval, p.unique().size());
            String name = translate.apply(p.unique().get(index)).strip();
            if (name.codePointCount(0, name.length()) > 80)
                name = name.substring(0, name.offsetByCodePoints(0, 79)) + "…";
            if (!name.isEmpty()) parts.add(name);
        }
        if (s.ep && p.ep() >= 0) parts.add(String.format(Locale.US, "%,.0f EP", p.ep()));
        return String.join(" • ", parts);
    }
    static JsonObject create(Settings s, String details, String state, String username, String head, long start) {
        JsonObject activity = new JsonObject(), assets = new JsonObject();
        activity.addProperty("details", details);
        if (!state.isBlank()) activity.addProperty("state", state);
        if (!s.large.isBlank()) {
            assets.addProperty("large_image", s.large);
            assets.addProperty("large_text", "Pharazu | Tensura: Reincarnated");
        }
        if (username != null && s.skin) {
            String image = head == null ? s.small : head;
            if (!image.isBlank()) {
                assets.addProperty("small_image", image);
                if (s.username) assets.addProperty("small_text", username);
            }
        }
        activity.add("assets", assets);
        if (s.elapsed && start > 0) {
            JsonObject timestamps = new JsonObject();
            timestamps.addProperty("start", start);
            activity.add("timestamps", timestamps);
        }
        if (s.button) {
            JsonObject button = new JsonObject();
            button.addProperty("label", "Join Discord");
            button.addProperty("url", INVITE);
            JsonArray buttons = new JsonArray();
            buttons.add(button);
            activity.add("buttons", buttons);
        }
        return activity;
    }
}


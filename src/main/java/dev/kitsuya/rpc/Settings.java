package dev.kitsuya.rpc;

import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;
import java.nio.file.*;

final class Settings {
    enum Mode {
        Unknown, Visible, Hidden;
        Mode next() { return values()[(ordinal()+1)%3]; }
    }
    boolean enabled = true, username = true, skin = true, ep = true, elapsed = true, button = true;
    Mode unique = Mode.Unknown;
    int interval = 15;
    String large = "pharazu", small = "pharazu";

    int mask() {
        return (ep ? 1 : 0) | (unique == Mode.Visible ? 2 : 0);
    }

    boolean ready() { return enabled; }

    private static Path file() { return FMLPaths.CONFIGDIR.get().resolve("pharazurpc.json"); }
    private static final com.google.gson.Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    static Settings load() {
        try {
            var json = com.google.gson.JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            Settings s = JSON.fromJson(json, Settings.class);
            if (s.interval >= 5 && s.interval <= 3600 && s.unique != null
                    && s.large != null && s.small != null) {
                if (json.has("app")) s.save();
                return s;
            }
        } catch (Exception ignored) {}
        return new Settings();
    }

    boolean save() {
        try {
            Path temp = file().resolveSibling("pharazurpc.tmp");
            Files.writeString(temp, JSON.toJson(this));
            Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception error) { return false; }
    }
}




package dev.kitsuya.rpc;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.Locale;

@Mod(value="pharazurpc", dist=Dist.CLIENT)
public final class Client {
    private static Boolean attempt;
    public static void connectingTo(String host) { attempt = matches(host); }

    private boolean joining;
    private net.minecraft.network.Connection session;
    private int retryAt;
    private boolean greeted;
    private final Settings settings = Settings.load();
    private final Discord discord = new Discord();
    private final Head head = new Head();
    private ClientPacketListener listener;
    private Progress data = Progress.EMPTY;
    private int revision, mask = -1, ticks;
    private long start, generation;
    private boolean companion;
    private boolean dirty;
    private String phase = "";

    public Client(ModContainer mod) {
        mod.registerExtensionPoint(IConfigScreenFactory.class,
                (container, parent) -> new Options(parent, settings, this::changed));
        Pharazu.receive = (connection, reply) -> {
            if (session != null && session == connection && revision == reply.revision()
                    && companion) {
                data = reply.data();
                greeted = true;
                dirty = true;
            }
        };
        NeoForge.EVENT_BUS.addListener(this::tick);
        Runtime.getRuntime().addShutdownHook(new Thread(discord::shutdown, "Pharazu shutdown"));
    }

    public static boolean matches(String host) {
        return host.equalsIgnoreCase("pharazu.pyro.social") || host.equalsIgnoreCase("pharazu.pyro.social.");
    }

    private void changed() {
        dirty = true;
        generation++;
        updateSafely();
    }

    private void tick(ClientTickEvent.Post event) {
        ticks++;
        updateSafely();
    }

    private void reset(boolean pending) {
        joining = pending;
        session = null;
        listener = null;
        start = pending ? System.currentTimeMillis()/1000 : 0;
        mask = -1;
        data = Progress.EMPTY;
        companion = greeted = false;
        revision++;
        generation++;
        dirty = true;
    }

    private void updateSafely() {
        try { update(Minecraft.getInstance()); }
        catch (RuntimeException | LinkageError error) {
            if (ticks % 600 == 1)
                com.mojang.logging.LogUtils.getLogger().warn("Pharazu activity update failed", error);
            if (settings.ready() && (session != null || joining))
                discord.set(Activity.create(settings, Activity.WAIT, "", null, null, start), generation);
            else discord.set(null, generation);
        }
    }

    private void sync(ClientPacketListener current, Minecraft mc) {
        int requested = settings.ready() ? settings.mask() : 0;
        boolean changed = current != listener || mask != requested;
        if (!changed && ticks < retryAt) return;
        retryAt = ticks + 60;
        if (changed) {
            // Keep already verified fields across privacy changes, dropping hidden values immediately.
            if (data.available() && mask >= 0 && requested != 0) {
                data = new Progress((requested & 1) != 0 ? data.ep() : -1,
                        (requested & 2) != 0 ? data.unique() : java.util.List.of());
            } else data = Progress.EMPTY;
            listener = current;
            revision++;
            mask = requested;
            companion = greeted = false;
        }
        try {
            boolean available = current.hasChannel(Pharazu.Request.TYPE) && current.hasChannel(Pharazu.Reply.TYPE);
            if (available && (!companion || (!greeted && mask != 0))) {
                companion = true;
                PacketDistributor.sendToServer(new Pharazu.Request(revision, mask));
            }
            if (!available || (!changed && !greeted)) data = Progress.read(mc.player, mask);
        } catch (RuntimeException | LinkageError unavailable) {
            companion = false;
            data = Progress.read(mc.player, mask);
        }
    }

    private void update(Minecraft mc) {
        var current = mc.getConnection();
        var raw = current == null ? null : current.getConnection();
        if (attempt != null) {
            reset(attempt);
            attempt = null;
        }
        boolean title = mc.screen instanceof TitleScreen && mc.level == null;
        boolean browser = mc.screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
        boolean local = mc.hasSingleplayerServer();
        if (session != null && (!session.isConnected() || local || title || (raw != null && session != raw)))
            reset(false);
        if (joining && (title || browser || local || mc.screen instanceof DisconnectedScreen)) reset(false);

        // Bind once to the actual network connection. The player, level and play listener can be replaced.
        if (!local && !title && session == null && raw != null && raw.isConnected()) {
            var entry = current.getServerData();
            boolean valid = entry != null ? matches(ServerAddress.parseString(entry.ip).getHost()) : joining;
            if (valid) {
                session = raw;
                joining = false;
                if (start == 0) start = System.currentTimeMillis()/1000;
                dirty = true;
            } else if (joining) reset(false);
        }

        boolean playing = session != null && session == raw && mc.player != null;
        if (playing) sync(current, mc);
        String next = "";
        if (settings.ready() && !local) {
            if (session != null) {
                boolean ready = mask == 0 || (data.available() && (!settings.ep || data.ep() >= 0));
                next = playing && ready ? "play" : "wait";
            } else if (joining) next = "connect";
            else if (title || browser || (phase.equals("menu") && raw == null && mc.level == null
                    && !(mc.screen instanceof ConnectScreen))) next = "menu";
        }
        if (!next.equals(phase)) {
            phase = next;
            generation++;
        } else if (ticks % 10 != 0 && !dirty) return;
        dirty = false;

        JsonObject activity = switch (phase) {
            case "play" -> {
                var profile = mc.player.getGameProfile();
                String name = profile.getName();
                String image = settings.skin && profile.getId().equals(mc.getUser().getProfileId())
                        && profile.getId().version() == 4 ? head.get(profile.getId()) : null;
                yield Activity.create(settings, Activity.playing(settings,name),
                        Activity.state(settings, data, System.currentTimeMillis()/1000 - start, Client::translate),
                        name, image, start);
            }
            case "connect" -> Activity.create(settings, Activity.CONNECT, "", null, null, start);
            case "wait" -> Activity.create(settings, Activity.WAIT, "", null, null, start);
            case "menu" -> Activity.create(settings, Activity.MENU, "", null, null, 0);
            default -> null;
        };
        discord.set(activity, generation);
    }
    private static String translate(String id) {
        var key = ResourceLocation.parse(id);
        String translation = key.getNamespace() + ".skill." + key.getPath();
        if (I18n.exists(translation)) return I18n.get(translation);
        String name = key.getPath().replace('_',' ');
        return name.substring(0,1).toUpperCase(Locale.ROOT) + name.substring(1);
    }
}






package dev.kitsuya.rpc;

import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@Mod("pharazurpc")
public final class Pharazu {
    static BiConsumer<Object, Reply> receive = (connection, reply) -> {};
    private final Map<UUID, Subscription> watchers = new HashMap<>();

    public Pharazu(IEventBus bus) {
        bus.addListener(this::register);
        var events = NeoForge.EVENT_BUS;
        events.addListener(this::poll);
        events.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) watchers.remove(p.getUUID());
        });
        events.addListener((PlayerEvent.PlayerRespawnEvent e) -> refresh(e));
        events.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> refresh(e));
    }

    private void refresh(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            var sub = watchers.get(p.getUUID());
            if (sub != null) sub.last = null;
        }
    }

    record Request(int revision, int mask) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("pharazurpc:preferences_v2"));
        public Type<Request> type() { return TYPE; }
    }

    record Reply(int revision, Progress data) implements CustomPacketPayload {
        static final Type<Reply> TYPE = new Type<>(ResourceLocation.parse("pharazurpc:profile_v2"));
        public Type<Reply> type() { return TYPE; }

        static void write(FriendlyByteBuf buf, Reply packet) {
            buf.writeInt(packet.revision);
            buf.writeBoolean(packet.data.available());
            if (!packet.data.available()) return;
            buf.writeDouble(packet.data.ep());
            buf.writeByte(packet.data.unique().size());
            for (String id : packet.data.unique()) buf.writeUtf(id, 160);
        }

        static List<String> group(FriendlyByteBuf buf) {
            int count = buf.readUnsignedByte();
            if (count > Progress.LIMIT) throw new IllegalArgumentException("Oversized skill list");
            var result = new ArrayList<String>();
            for (int i = 0; i < count; i++) result.add(ResourceLocation.parse(buf.readUtf(160)).toString());
            return List.copyOf(result);
        }

        static Reply read(FriendlyByteBuf buf) {
            int revision = buf.readInt();
            if (!buf.readBoolean()) return new Reply(revision, Progress.EMPTY);
            double ep = buf.readDouble();
            if (!Double.isFinite(ep) || (ep < 0 && ep != -1)) ep = -1;
            return new Reply(revision, new Progress(ep, group(buf)));
        }
    }

    private void register(RegisterPayloadHandlersEvent event) {
        var protocol = event.registrar("2").optional();
        protocol.playToClient(Reply.TYPE, StreamCodec.of(Reply::write, Reply::read),
                (reply, ctx) -> receive.accept(ctx.connection(), reply));
        protocol.playToServer(Request.TYPE, StreamCodec.of(
                (buf, req) -> { buf.writeInt(req.revision); buf.writeByte(req.mask); },
                buf -> new Request(buf.readInt(), buf.readUnsignedByte())), (req, ctx) -> {
            if (req.mask > 3 || !(ctx.player() instanceof ServerPlayer player)) return;
            if (req.mask == 0) watchers.remove(player.getUUID());
            else watchers.put(player.getUUID(), new Subscription(req));
        });
    }

    private static final class Subscription {
        final Request request;
        Progress last;
        int next;
        Subscription(Request request) { this.request = request; }
    }

    private void poll(ServerTickEvent.Post event) {
        int now = event.getServer().getTickCount();
        if (now % 10 != 0 || watchers.isEmpty()) return;
        watchers.forEach((id, sub) -> {
            if (sub.last != null && now < sub.next) return;
            sub.next = now + 60;
            var p = event.getServer().getPlayerList().getPlayer(id);
            if (p == null || !p.connection.hasChannel(Reply.TYPE)) return;
            var current = Progress.read(p, sub.request.mask);
            if (!current.equals(sub.last)) {
                try {
                    PacketDistributor.sendToPlayer(p, new Reply(sub.request.revision, current));
                    sub.last = current;
                } catch (RuntimeException disconnected) { /* retry while subscribed */ }
            }
        });
    }
}




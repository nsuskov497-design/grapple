package dev.grapple.net;

import dev.grapple.Grapple;
import dev.grapple.client.ClientHooks;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

public final class Network {
    private static SimpleChannel channel;

    private Network() {}

    public static void init() {
        channel = ChannelBuilder
                .named(Identifier.fromNamespaceAndPath(Grapple.MODID, "main"))
                .networkProtocolVersion(1)
                .simpleChannel()
                    .play()
                        .clientbound()
                            .addMain(HookPacket.class, HookPacket.STREAM_CODEC,
                                    (packet, context) -> ClientHooks.handle(packet))
                .build();
    }

    public static void sendTracking(ServerPlayer player, HookPacket packet) {
        channel.send(packet, PacketDistributor.TRACKING_ENTITY_AND_SELF.with(player));
    }

    public static void sendTo(ServerPlayer player, HookPacket packet) {
        channel.send(packet, PacketDistributor.PLAYER.with(player));
    }
}

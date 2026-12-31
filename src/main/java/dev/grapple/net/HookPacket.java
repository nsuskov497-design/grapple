package dev.grapple.net;

import dev.grapple.physics.V3;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Sent only when a hook changes state; clients simulate everything in between. */
public record HookPacket(int playerId, int phase, V3 position, V3 velocity, double length) {
    public static final int FLYING = 0;
    public static final int ATTACHED = 1;
    public static final int RETRACT = 2;

    public static final StreamCodec<RegistryFriendlyByteBuf, HookPacket> STREAM_CODEC =
            StreamCodec.ofMember(HookPacket::write, HookPacket::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(playerId);
        buf.writeByte(phase);
        write(buf, position);
        write(buf, velocity);
        buf.writeDouble(length);
    }

    private static HookPacket read(RegistryFriendlyByteBuf buf) {
        return new HookPacket(buf.readVarInt(), buf.readByte(), readVec(buf), readVec(buf), buf.readDouble());
    }

    private static void write(RegistryFriendlyByteBuf buf, V3 v) {
        buf.writeDouble(v.x());
        buf.writeDouble(v.y());
        buf.writeDouble(v.z());
    }

    private static V3 readVec(RegistryFriendlyByteBuf buf) {
        return new V3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}

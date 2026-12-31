package dev.grapple.server;

import dev.grapple.Grapple;
import dev.grapple.net.HookPacket;
import dev.grapple.net.Network;
import dev.grapple.physics.HookFlight;
import dev.grapple.physics.RopePhysics;
import dev.grapple.physics.V3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server authority over every hook. At most one per player. Main server thread only. */
public final class HookManager {
    /** Held right click repeats every 4 ticks; a shorter gap is the same click. */
    private static final int REPEAT_GAP = 5;

    private static final String FLIGHT_MARK = "grapple_temporary_mayfly";

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Integer> LAST_USE = new HashMap<>();

    private static final class Session {
        ServerLevel level;
        V3 position;
        V3 velocity;
        double travelled;
        boolean attached;
        BlockPos block;
        BlockState state;
        double length;
        boolean hadMayfly;
        boolean tensionPlayed;
    }

    private HookManager() {}

    public static void register() {
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> tick(event.server()));
        LivingDeathEvent.BUS.addListener((LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) release(player);
        });
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(event -> {
            // Left over if the server crashed while the player was on a rope.
            if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().contains(FLIGHT_MARK)) {
                revokeFlight(player);
                player.onUpdateAbilities();
            }
        });
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> {
            if (event.getEntity() instanceof ServerPlayer player) release(player);
            LAST_USE.remove(event.getEntity().getUUID());
        });
        PlayerEvent.PlayerChangedDimensionEvent.BUS.addListener(event -> {
            if (event.getEntity() instanceof ServerPlayer player) release(player);
        });
        PlayerEvent.PlayerRespawnEvent.BUS.addListener(event -> {
            if (event.getEntity() instanceof ServerPlayer player) release(player);
        });
        PlayerEvent.StartTracking.BUS.addListener(event -> {
            // A player who comes into view must receive the rope that already exists.
            if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer target) {
                Session session = SESSIONS.get(target.getUUID());
                if (session != null) Network.sendTo(watcher, packet(target, session));
            }
        });
        ServerStoppingEvent.BUS.addListener(event -> {
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) release(player);
            SESSIONS.clear();
            LAST_USE.clear();
        });
    }

    public static void onUse(ServerPlayer player) {
        int now = player.level().getServer().getTickCount();
        Integer previous = LAST_USE.put(player.getUUID(), now);
        if (previous != null && now - previous >= 0 && now - previous <= REPEAT_GAP) return;

        if (SESSIONS.containsKey(player.getUUID())) {
            release(player);
        } else {
            fire(player);
        }
    }

    private static void fire(ServerPlayer player) {
        if (player.isSpectator() || player.isPassenger()) return;
        Session session = new Session();
        session.level = (ServerLevel) player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        session.position = new V3(eye.x, eye.y - 0.1, eye.z);
        session.velocity = new V3(look.x, look.y, look.z).scale(HookFlight.SPEED);
        SESSIONS.put(player.getUUID(), session);
        Network.sendTracking(player, packet(player, session));
        sound(session.level, session.position, SoundEvents.CROSSBOW_SHOOT, 0.8F, 1.3F);
    }

    public static void release(ServerPlayer player) {
        Session session = SESSIONS.remove(player.getUUID());
        if (session == null) return;
        if (session.attached && !session.hadMayfly) revokeFlight(player);
        Network.sendTracking(player, new HookPacket(player.getId(), HookPacket.RETRACT,
                session.position, V3.ZERO, 0));
        Vec3 at = player.position();
        sound(session.level, new V3(at.x, at.y + 1, at.z), SoundEvents.TRIPWIRE_DETACH, 0.7F, 1.2F);
    }

    private static void tick(net.minecraft.server.MinecraftServer server) {
        for (UUID id : SESSIONS.keySet().toArray(UUID[]::new)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                SESSIONS.remove(id);
                continue;
            }
            Session session = SESSIONS.get(id);
            if (!stillValid(player, session)) {
                release(player);
            } else if (session.attached) {
                tickRope(player, session);
            } else {
                tickFlight(player, session);
            }
        }
    }

    private static boolean stillValid(ServerPlayer player, Session session) {
        if (player.isDeadOrDying() || player.level() != session.level) return false;
        if (player.isSpectator() || player.isPassenger() || player.isFallFlying()) return false;
        if (!player.getMainHandItem().is(Grapple.HOOK.get()) && !player.getOffhandItem().is(Grapple.HOOK.get())) {
            return false;
        }
        if (!session.attached) return true;
        // Anchor destroyed, replaced, opened or unloaded.
        if (!session.level.isLoaded(session.block)) return false;
        BlockState state = session.level.getBlockState(session.block);
        return state.getBlock() == session.state.getBlock()
                && !state.getCollisionShape(session.level, session.block).isEmpty();
    }

    private static void tickFlight(ServerPlayer player, Session session) {
        V3 next = session.position.add(session.velocity);
        if (!session.level.isLoaded(BlockPos.containing(next.x(), next.y(), next.z()))) {
            release(player);
            return;
        }
        BlockHitResult hit = session.level.clip(new ClipContext(vec(session.position), vec(next),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            attach(player, session, hit);
            return;
        }
        session.travelled += session.position.distance(next);
        session.position = next;
        session.velocity = HookFlight.step(session.velocity);
        if (session.travelled >= HookFlight.MAX_RANGE) release(player);
    }

    private static void attach(ServerPlayer player, Session session, BlockHitResult hit) {
        Vec3 at = hit.getLocation();
        V3 anchor = new V3(at.x, at.y, at.z);
        double distance = anchor.distance(body(player));
        session.position = anchor;
        if (distance > HookFlight.MAX_RANGE) {
            release(player);
            return;
        }
        session.attached = true;
        session.block = hit.getBlockPos().immutable();
        session.state = session.level.getBlockState(session.block);
        session.length = Math.max(RopePhysics.MIN_LENGTH, distance);
        // Keeps the vanilla "flying is not enabled" check from kicking a hanging player.
        // Not synced to the client, so it grants no actual flight.
        session.hadMayfly = player.getAbilities().mayfly;
        if (!session.hadMayfly) player.getPersistentData().putBoolean(FLIGHT_MARK, true);
        player.getAbilities().mayfly = true;
        Network.sendTracking(player, packet(player, session));
        sound(session.level, anchor, SoundEvents.TRIDENT_HIT_GROUND, 0.8F, 1.4F);
        session.level.sendParticles(ParticleTypes.CRIT, anchor.x(), anchor.y(), anchor.z(), 6, 0.08, 0.08, 0.08, 0.1);
    }

    private static void tickRope(ServerPlayer player, Session session) {
        double distance = session.position.distance(body(player));
        // Teleports, pearls and impossible movement break the rope.
        if (distance > session.length + 8 || distance > HookFlight.MAX_RANGE + 8) {
            release(player);
            return;
        }
        player.getAbilities().mayfly = true; // a game mode change resets it
        session.length = RopePhysics.reel(session.length, distance);
        if (RopePhysics.isTaut(distance, session.length)) {
            player.resetFallDistance();
            if (!session.tensionPlayed) {
                session.tensionPlayed = true;
                sound(session.level, body(player), SoundEvents.TRIPWIRE_ATTACH, 0.6F, 0.7F);
            }
        }
    }

    private static void revokeFlight(ServerPlayer player) {
        player.getPersistentData().remove(FLIGHT_MARK);
        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = false;
        }
    }

    private static HookPacket packet(ServerPlayer player, Session session) {
        return session.attached
                ? new HookPacket(player.getId(), HookPacket.ATTACHED, session.position, V3.ZERO, session.length)
                : new HookPacket(player.getId(), HookPacket.FLYING, session.position, session.velocity, 0);
    }

    private static V3 body(ServerPlayer player) {
        Vec3 p = player.position();
        return new V3(p.x, p.y + player.getBbHeight() * 0.6, p.z);
    }

    private static Vec3 vec(V3 v) {
        return new Vec3(v.x(), v.y(), v.z());
    }

    private static void sound(ServerLevel level, V3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x(), at.y(), at.z(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}

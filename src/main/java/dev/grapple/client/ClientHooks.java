package dev.grapple.client;

import dev.grapple.net.HookPacket;
import dev.grapple.physics.HookFlight;
import dev.grapple.physics.RopePhysics;
import dev.grapple.physics.V3;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Client view of all visible hooks, plus movement of the local player. */
public final class ClientHooks {
    public static final int RETRACT_TICKS = 8;
    public static final int IMPACT_TICKS = 12;

    public static final class View {
        public int phase;
        public V3 position;
        public V3 previous;
        V3 velocity;
        public double length;
        public int age;
    }

    static final Map<Integer, View> HOOKS = new HashMap<>();

    private ClientHooks() {}

    public static void handle(HookPacket packet) {
        View view = HOOKS.get(packet.playerId());
        if (packet.phase() == HookPacket.RETRACT) {
            if (view == null) return;
            view.previous = view.position;
        } else {
            if (view == null) {
                view = new View();
                HOOKS.put(packet.playerId(), view);
            }
            view.previous = packet.phase() == HookPacket.ATTACHED && view.position != null
                    ? view.position : packet.position();
            view.position = packet.position();
            view.velocity = packet.velocity();
            view.length = packet.length();
        }
        view.phase = packet.phase();
        view.age = 0;
    }

    static void clear() {
        HOOKS.clear();
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        Iterator<Map.Entry<Integer, View>> it = HOOKS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            View view = entry.getValue();
            Entity owner = mc.level.getEntity(entry.getKey());
            view.age++;
            if (owner == null || !owner.isAlive()
                    || (view.phase == HookPacket.RETRACT && view.age > RETRACT_TICKS)) {
                it.remove();
                continue;
            }
            view.previous = view.position;
            if (view.phase == HookPacket.FLYING) {
                V3 next = view.position.add(view.velocity);
                var hit = mc.level.clip(new ClipContext(
                        new Vec3(view.position.x(), view.position.y(), view.position.z()),
                        new Vec3(next.x(), next.y(), next.z()),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
                if (hit.getType() == HitResult.Type.BLOCK) {
                    Vec3 at = hit.getLocation();
                    view.position = new V3(at.x, at.y, at.z);
                    view.velocity = V3.ZERO;
                } else {
                    view.position = next;
                    view.velocity = HookFlight.step(view.velocity);
                }
            } else if (view.phase == HookPacket.ATTACHED) {
                view.length = RopePhysics.reel(view.length, view.position.distance(body(owner)));
            }
        }
    }

    static void beforeMove(Player player) {
        View view = local(player);
        if (view == null) return;
        Vec3 v = player.getDeltaMovement();
        V3 result = RopePhysics.constrain(body(player), new V3(v.x, v.y, v.z), view.position, view.length);
        player.setDeltaMovement(result.x(), result.y(), result.z());
    }

    static void afterMove(Player player) {
        View view = local(player);
        if (view == null || player.onGround() || player.isInWater()) return;
        if (!RopePhysics.isTaut(view.position.distance(body(player)), view.length)) return;
        Vec3 v = player.getDeltaMovement();
        V3 result = RopePhysics.keepMomentum(new V3(v.x, v.y, v.z));
        player.setDeltaMovement(result.x(), result.y(), result.z());
    }

    private static View local(Player player) {
        if (player != Minecraft.getInstance().player || player.getAbilities().flying) return null;
        View view = HOOKS.get(player.getId());
        return view != null && view.phase == HookPacket.ATTACHED ? view : null;
    }

    private static V3 body(Entity entity) {
        Vec3 p = entity.position();
        return new V3(p.x, p.y + entity.getBbHeight() * 0.6, p.z);
    }
}

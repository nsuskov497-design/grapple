package dev.grapple.client;

import com.mojang.blaze3d.framegraph.FramePass;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.grapple.Grapple;
import dev.grapple.net.HookPacket;
import dev.grapple.physics.RopeCurve;
import dev.grapple.physics.V3;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.FramePassManager;

import java.util.ArrayList;
import java.util.List;

/** Draws ropes and hook heads as real tube geometry. */
public final class RopeRenderer implements FramePassManager.PassDefinition {
    private static final Identifier ROPE = texture("rope");
    private static final Identifier METAL = texture("metal");
    private static final int SEGMENTS = 24;
    private static final int SIDES = 6;

    private record Rope(V3 hand, V3 hook, V3 direction, double sag, double shake,
                        double spin, double spread) {}

    private final List<Rope> ropes = new ArrayList<>();

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath(Grapple.MODID, "textures/entity/" + name + ".png");
    }

    @Override
    public void extracts(LevelTargetBundle bundle, FramePass pass, DeltaTracker delta) {
        bundle.main = pass.readsAndWrites(bundle.main);
        ropes.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = delta.getGameTimeDeltaPartialTick(false);
        for (var entry : ClientHooks.HOOKS.entrySet()) {
            if (!(mc.level.getEntity(entry.getKey()) instanceof Player player)) continue;
            ClientHooks.View view = entry.getValue();
            V3 hand = hand(mc, player, partial);
            V3 hook = view.previous.add(view.position.sub(view.previous).scale(partial));
            double sag = 0;
            double shake = 0;
            double spin = 0;
            double spread = 1; // how far the claws are open
            if (view.phase == HookPacket.RETRACT) {
                double t = Math.min(1, (view.age + partial) / ClientHooks.RETRACT_TICKS);
                hook = view.position.add(hand.sub(view.position).scale(t * t));
                spin = (view.age + partial) * 0.9;
                spread = 1 - 0.7 * t; // claws fold on the way back
                shake = 0.3 * (1 - t);
            } else if (view.phase == HookPacket.ATTACHED) {
                Vec3 p = player.getPosition(partial);
                V3 body = new V3(p.x, p.y + player.getBbHeight() * 0.6, p.z);
                sag = RopeCurve.sag(hand.distance(hook), view.length + hand.distance(body));
                double time = view.age + partial;
                if (time < ClientHooks.IMPACT_TICKS) {
                    double fade = 1 - time / ClientHooks.IMPACT_TICKS;
                    shake = Math.sin(time * 2.5) * 0.4 * fade; // the line snaps tight
                    spread = 1 + 0.45 * fade; // claws bite
                }
            } else {
                double time = view.age + partial;
                spin = time * 1.6;
                spread = Math.min(1, 0.3 + time / 5); // claws unfold after launch
                shake = 0.35 * Math.max(0.15, 1 - time / 10) * Math.sin(time * 1.8);
            }
            ropes.add(new Rope(hand, hook, hook.sub(hand).normalize(), sag, shake, spin, spread));
        }
    }

    private static V3 hand(Minecraft mc, Player player, float partial) {
        boolean main = player.getMainHandItem().is(Grapple.HOOK.get());
        double side = (player.getMainArm() == HumanoidArm.RIGHT) == main ? 1 : -1;
        boolean firstPerson = player == mc.player && mc.options.getCameraType().isFirstPerson();
        float yaw = firstPerson ? player.getViewYRot(partial) : player.yBodyRot;
        double rad = Math.toRadians(yaw);
        V3 right = new V3(-Math.cos(rad), 0, -Math.sin(rad));
        if (firstPerson) {
            Vec3 eye = player.getEyePosition(partial);
            Vec3 look = player.getViewVector(partial);
            V3 forward = new V3(look.x, look.y, look.z);
            V3 up = new V3(
                    right.y() * forward.z() - right.z() * forward.y(),
                    right.z() * forward.x() - right.x() * forward.z(),
                    right.x() * forward.y() - right.y() * forward.x());
            return new V3(eye.x, eye.y, eye.z)
                    .add(forward.scale(0.6)).add(right.scale(0.3 * side)).add(up.scale(-0.25));
        }
        Vec3 p = player.getPosition(partial);
        V3 forward = new V3(-Math.sin(rad), 0, Math.cos(rad));
        double height = player.isCrouching() ? 0.65 : 0.85;
        return new V3(p.x, p.y + height, p.z).add(right.scale(0.36 * side)).add(forward.scale(0.15));
    }

    @Override
    public void executes(LevelRenderState state) {
        if (ropes.isEmpty()) return;
        Vec3 c = state.cameraRenderState.pos;
        V3 camera = new V3(c.x, c.y, c.z);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack.Pose pose = new PoseStack().last();

        RenderType ropeType = RenderTypes.entitySolid(ROPE);
        VertexConsumer consumer = buffers.getBuffer(ropeType);
        for (Rope rope : ropes) {
            V3 previous = rope.hand;
            for (int i = 1; i <= SEGMENTS; i++) {
                double t = (double) i / SEGMENTS;
                V3 point = RopeCurve.point(rope.hand, rope.hook, rope.sag, t);
                point = point.add(new V3(0, rope.shake * Math.sin(Math.PI * t) * Math.sin(5 * Math.PI * t), 0));
                tube(consumer, pose, camera, previous, point, 0.035);
                previous = point;
            }
        }
        buffers.endBatch(ropeType);

        RenderType metalType = RenderTypes.entitySolid(METAL);
        consumer = buffers.getBuffer(metalType);
        for (Rope rope : ropes) {
            head(consumer, pose, camera, rope.hook, rope.direction, rope.spin, rope.spread);
        }
        buffers.endBatch(metalType);
    }

    /** Shank with three claws curving back. */
    private static void head(VertexConsumer out, PoseStack.Pose pose, V3 camera, V3 tip, V3 forward,
                             double spin, double spread) {
        V3 reference = Math.abs(forward.y()) > 0.95 ? new V3(1, 0, 0) : new V3(0, 1, 0);
        V3 a = cross(forward, reference).normalize();
        V3 b = cross(forward, a);
        V3 base = tip.sub(forward.scale(0.32));
        tube(out, pose, camera, base, tip, 0.05);
        tube(out, pose, camera, base, base.add(forward.scale(0.08)), 0.09);
        for (int i = 0; i < 3; i++) {
            double angle = spin + i * Math.PI * 2 / 3;
            V3 out1 = a.scale(Math.cos(angle)).add(b.scale(Math.sin(angle)));
            V3 elbow = tip.add(out1.scale(0.15 * spread)).sub(forward.scale(0.02));
            V3 barb = tip.add(out1.scale(0.2 * spread)).sub(forward.scale(0.17));
            tube(out, pose, camera, tip, elbow, 0.03);
            tube(out, pose, camera, elbow, barb, 0.022);
        }
    }

    private static void tube(VertexConsumer out, PoseStack.Pose pose, V3 camera, V3 from, V3 to, double radius) {
        V3 axis = to.sub(from);
        double length = axis.length();
        if (length < 1.0E-5) return;
        axis = axis.normalize();
        V3 reference = Math.abs(axis.y()) > 0.95 ? new V3(1, 0, 0) : new V3(0, 1, 0);
        V3 a = cross(axis, reference).normalize();
        V3 b = cross(axis, a);
        // Slight overlap hides seams between segments.
        V3 start = from.sub(axis.scale(radius * 0.5));
        V3 end = to.add(axis.scale(radius * 0.5));
        int lightStart = light(start);
        int lightEnd = light(end);
        float v = (float) Math.min(1, length);
        for (int i = 0; i < SIDES; i++) {
            double a0 = Math.PI * 2 * i / SIDES;
            double a1 = Math.PI * 2 * (i + 1) / SIDES;
            V3 n0 = a.scale(Math.cos(a0)).add(b.scale(Math.sin(a0)));
            V3 n1 = a.scale(Math.cos(a1)).add(b.scale(Math.sin(a1)));
            float u0 = (float) i / SIDES;
            float u1 = (float) (i + 1) / SIDES;
            vertex(out, pose, camera, start.add(n0.scale(radius)), n0, u0, 0, lightStart);
            vertex(out, pose, camera, start.add(n1.scale(radius)), n1, u1, 0, lightStart);
            vertex(out, pose, camera, end.add(n1.scale(radius)), n1, u1, v, lightEnd);
            vertex(out, pose, camera, end.add(n0.scale(radius)), n0, u0, v, lightEnd);
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, V3 camera, V3 p, V3 n,
                               float u, float v, int light) {
        out.addVertex(pose, (float) (p.x() - camera.x()), (float) (p.y() - camera.y()), (float) (p.z() - camera.z()))
                .setColor(-1)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
    }

    private static int light(V3 p) {
        return LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(p.x(), p.y(), p.z()));
    }

    private static V3 cross(V3 a, V3 b) {
        return new V3(a.y() * b.z() - a.z() * b.y(), a.z() * b.x() - a.x() * b.z(), a.x() * b.y() - a.y() * b.x());
    }
}

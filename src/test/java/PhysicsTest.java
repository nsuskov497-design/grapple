import dev.grapple.physics.*;

public class PhysicsTest {
    static int checks;

    static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    /** Mimics the vanilla airborne tick: constrain, move, gravity and drag, momentum compensation. */
    static V3[] tick(V3 pos, V3 vel, V3 anchor, double length) {
        vel = RopePhysics.constrain(pos, vel, anchor, length);
        pos = pos.add(vel);
        vel = new V3(vel.x() * 0.91, (vel.y() - 0.08) * 0.98, vel.z() * 0.91);
        if (RopePhysics.isTaut(pos.distance(anchor), length)) vel = RopePhysics.keepMomentum(vel);
        return new V3[] {pos, vel};
    }

    public static void main(String[] args) {
        V3 anchor = new V3(0, 100, 0);

        // Swing without reeling: stays on the sphere, crosses to the other side, never blows up.
        V3 pos = new V3(15, 100 - 1, 0), vel = V3.ZERO;
        double minX = pos.x(), maxSpeed = 0, maxDist = 0;
        for (int i = 0; i < 400; i++) {
            V3[] s = tick(pos, vel, anchor, 15);
            pos = s[0];
            vel = s[1];
            minX = Math.min(minX, pos.x());
            maxSpeed = Math.max(maxSpeed, vel.length());
            maxDist = Math.max(maxDist, pos.distance(anchor));
        }
        check(minX < -7, "no swing, minX=" + minX);
        check(maxDist < 16.2, "rope stretched: " + maxDist);
        check(maxSpeed <= RopePhysics.MAX_SPEED + 1e-9, "speed " + maxSpeed);

        // Automatic reeling pulls the player up to the anchor without a jump in position.
        pos = new V3(10, 80, 0);
        vel = V3.ZERO;
        double length = pos.distance(anchor), maxStep = 0;
        for (int i = 0; i < 300; i++) {
            length = RopePhysics.reel(length, pos.distance(anchor));
            V3[] s = tick(pos, vel, anchor, length);
            maxStep = Math.max(maxStep, s[0].distance(pos));
            pos = s[0];
            vel = s[1];
        }
        check(length == RopePhysics.MIN_LENGTH, "length " + length);
        check(pos.distance(anchor) < 4, "not pulled in: " + pos.distance(anchor));
        check(maxStep <= RopePhysics.MAX_SPEED + 1e-9, "teleport-like step " + maxStep);

        // Stuck player (wall): rope must not reel far past the real distance.
        length = 20;
        for (int i = 0; i < 200; i++) length = RopePhysics.reel(length, 20);
        check(length == 19, "stuck length " + length);

        // Tangential velocity survives the constraint.
        V3 v = RopePhysics.constrain(new V3(0, 90, 0), new V3(0.8, 0, 0), anchor, 10);
        check(v.x() > 0.75, "tangential lost " + v);

        // Curve: straight when taut, sagging when slack, ends fixed.
        check(RopeCurve.sag(10, 10) == 0, "taut sag");
        check(RopeCurve.sag(10, 11) > 1, "slack sag");
        check(RopeCurve.point(V3.ZERO, new V3(4, 0, 0), 2, 1).equals(new V3(4, 0, 0)), "end point");

        System.out.println("Physics OK, checks: " + checks);
    }
}

package dev.grapple.physics;

/** Rope constraint. All units are blocks and ticks. */
public final class RopePhysics {
    public static final double MIN_LENGTH = 1.5;
    public static final double REEL_SPEED = 1.7;
    /** The rope never reels further than this below the real distance (player stuck behind a block). */
    public static final double MAX_STRETCH = 1.0;
    public static final double PULL_ACCEL = 0.45;
    public static final double MAX_CORRECTION = 2.4;
    public static final double MAX_SPEED = 5.0;
    /** Vanilla horizontal air drag, partly given back while swinging. */
    private static final double VANILLA_AIR_DRAG = 0.91;
    private static final double SWING_DRAG = 0.995;

    private RopePhysics() {}

    /** Rope length after one tick of automatic reeling. It never grows. */
    public static double reel(double length, double distance) {
        double next = Math.max(length - REEL_SPEED, distance - MAX_STRETCH);
        return Math.max(MIN_LENGTH, Math.min(length, next));
    }

    /**
     * Adjusts the velocity before the game moves the player. Only the radial part changes,
     * so tangential (swinging) speed survives. Position is never written: vanilla collision
     * performs the movement.
     */
    public static V3 constrain(V3 body, V3 velocity, V3 anchor, double length) {
        V3 rel = body.sub(anchor);
        double distance = rel.length();
        if (distance < MIN_LENGTH) {
            return velocity.scale(0.8); // arrived: hang quietly instead of orbiting the anchor
        }
        V3 outward = rel.normalize();
        V3 result = velocity;
        if (distance > length + 0.3) { // only while reeling, so it does not damp a swing
            result = result.sub(outward.scale(PULL_ACCEL));
        }
        V3 predicted = rel.add(result);
        if (predicted.length() > length) {
            V3 target = predicted.normalize().scale(length);
            result = result.add(target.sub(predicted).cap(MAX_CORRECTION));
        }
        // Brake on approach, otherwise the fast pull overshoots the anchor.
        double limit = Math.min(MAX_SPEED, Math.max(0.35, distance * 0.45));
        return result.cap(length <= distance ? limit : MAX_SPEED);
    }

    /** Applied after the vanilla movement step while airborne on a taut rope. */
    public static V3 keepMomentum(V3 velocity) {
        double factor = SWING_DRAG / VANILLA_AIR_DRAG;
        return new V3(velocity.x() * factor, velocity.y(), velocity.z() * factor).cap(MAX_SPEED);
    }

    public static boolean isTaut(double distance, double length) {
        return distance >= length - 0.25;
    }
}

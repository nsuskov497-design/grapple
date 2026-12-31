package dev.grapple.physics;

/** Ballistics of the flying hook, shared by the server (authority) and clients (visuals). */
public final class HookFlight {
    public static final double SPEED = 2.8;
    public static final double GRAVITY = 0.03;
    public static final double MAX_RANGE = 48;

    private HookFlight() {}

    public static V3 step(V3 velocity) {
        return new V3(velocity.x(), velocity.y() - GRAVITY, velocity.z());
    }
}

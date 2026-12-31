package dev.grapple.physics;

/** Cheap sag model: a parabola whose depth follows from the slack in the rope. */
public final class RopeCurve {
    private RopeCurve() {}

    public static double sag(double chord, double ropeLength) {
        double slack = Math.max(0, ropeLength - chord);
        // arc length of a shallow parabola: L ≈ d + 8s²/(3d)
        return Math.min(Math.sqrt(3 * chord * slack / 8), chord * 0.35);
    }

    public static V3 point(V3 from, V3 to, double sag, double t) {
        V3 p = from.add(to.sub(from).scale(t));
        return new V3(p.x(), p.y() - 4 * sag * t * (1 - t), p.z());
    }
}

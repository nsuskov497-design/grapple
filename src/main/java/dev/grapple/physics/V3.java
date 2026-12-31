package dev.grapple.physics;

/** Minimal immutable vector so the physics can be tested without Minecraft. */
public record V3(double x, double y, double z) {
    public static final V3 ZERO = new V3(0, 0, 0);

    public V3 add(V3 o) { return new V3(x + o.x, y + o.y, z + o.z); }
    public V3 sub(V3 o) { return new V3(x - o.x, y - o.y, z - o.z); }
    public V3 scale(double s) { return new V3(x * s, y * s, z * s); }
    public double dot(V3 o) { return x * o.x + y * o.y + z * o.z; }
    public double length() { return Math.sqrt(dot(this)); }
    public double distance(V3 o) { return sub(o).length(); }

    public V3 normalize() {
        double len = length();
        return len < 1.0E-8 ? ZERO : scale(1 / len);
    }

    public V3 cap(double max) {
        double len = length();
        return len > max ? scale(max / len) : this;
    }
}

package dev.rebirth.beyondvillagers.perception;

import java.util.ArrayList;
import java.util.List;

/** Experimental deterministic Fibonacci sphere. All vectors start at the eye, in world axes. */
public final class Directions {
    private Directions() {}
    public static final int MAX_RAYS = 2048;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));

    public record Ray(double x, double y, double z) {
        public Ray {
            double length = Math.hypot(Math.hypot(x, y), z);
            if (!Double.isFinite(length) || length < 1e-12) throw new IllegalArgumentException("direction");
            x /= length;
            y /= length;
            z /= length;
        }
    }

    public static List<Ray> sphere(int count, double rotation) {
        if (count < 1 || count > MAX_RAYS || !Double.isFinite(rotation))
            throw new IllegalArgumentException("sampling parameters");
        var directions = new ArrayList<Ray>(count);
        for (int i = 0; i < count; i++) {
            double y = 1 - (2.0*i + 1) / count;
            double r = Math.sqrt(1 - y*y);
            double angle = i*GOLDEN_ANGLE + rotation;
            directions.add(new Ray(Math.cos(angle)*r, y, Math.sin(angle)*r));
        }
        return List.copyOf(directions);
    }
}

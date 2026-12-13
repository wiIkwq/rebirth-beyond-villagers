package dev.rebirth.beyondvillagers.perception;

import java.util.ArrayList;
import java.util.List;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;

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

    // Reserve one quarter for jittered boundary rays, using only previously visible surfaces.
    public static List<Ray> refine(List<Ray> base, Pose pose, List<Observation> previous, int phase) {
        var targets=previous.stream().filter(o->o.occupied()==Truth.TRUE).map(Observation::cell).toList();
        if (targets.isEmpty()) return base;
        var result=new ArrayList<>(base);
        for (int i=3;i<base.size();i+=4) {
            var c=targets.get(Math.floorMod(i/4+phase,targets.size()));
            var d=base.get(i);
            double x=c.x()+.5-pose.eyeX()+.72*d.x();
            double y=c.y()+.5-pose.eyeY()+.72*d.y();
            double z=c.z()+.5-pose.eyeZ()+.72*d.z();
            if (x*x+y*y+z*z>.01) result.set(i,new Ray(x,y,z));
        }
        return List.copyOf(result);
    }
}

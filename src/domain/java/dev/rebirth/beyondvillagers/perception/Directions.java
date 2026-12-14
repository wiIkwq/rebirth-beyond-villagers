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

    public record Plan(List<Ray> rays,int passive,int novel,int focus,int revisit) {
        public Plan { rays=List.copyOf(rays); }
    }

    /** Prior observations guide sampling only. No cell survives as a current fact. */
    public static Plan adaptive(List<Ray> base,Pose eye,List<Observation> prior,Delta.Change delta,
                                Cell focus,int phase,boolean reduced) {
        var fresh=new ArrayList<Cell>();
        var known=new ArrayList<Cell>();
        for(var o:prior) if(o.occupied()==Truth.TRUE) {
            var c=o.cell();
            if(delta.dirty().containsKey(c) || o.surface()==Surface.PARTIAL) fresh.add(c);
            else known.add(c);
        }
        int n=base.size();
        int a=fresh.isEmpty()?0:n*(reduced?2:3)/10;
        int b=focus==null?0:n*(reduced?1:2)/10;
        int c=known.isEmpty()?0:n/10;
        int passive=n-a-b-c;
        if(passive==n) return new Plan(base,n,0,0,0);
        var out=new ArrayList<Ray>(n);
        for(int i=0;i<passive;i++) out.add(base.get(i*n/passive));
        for(int i=0;i<n-passive;i++) {
            var p=i<a?fresh.get((i+phase)%fresh.size()):i<a+b?focus:known.get((i+phase)%known.size());
            var jitter=base.get((i*31+phase)%n);
            double spread=i<a?.85:i<a+b?.45:.22;
            double x=p.x()+.5-eye.eyeX()+jitter.x*spread;
            double y=p.y()+.5-eye.eyeY()+jitter.y*spread;
            double z=p.z()+.5-eye.eyeZ()+jitter.z*spread;
            out.add(x*x+y*y+z*z<.01?base.get(i):new Ray(x,y,z));
        }
        return new Plan(out,passive,a,b,c);
    }
}

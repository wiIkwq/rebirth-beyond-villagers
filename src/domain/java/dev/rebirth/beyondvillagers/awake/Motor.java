package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import java.util.*;
import static dev.rebirth.beyondvillagers.awake.Actions.*;

/** Local geometry and steering in blocks and simulation ticks. Never queries the world. */
public final class Motor {
    private Motor() {}
    public record Body(double width,double height,boolean centered) {
        public Body {
            if(!(width>0 && width<=16 && height>0 && height<=16)) throw new IllegalArgumentException();
        }
    }
    public enum Mode { WALK }
    public record Control(Mode mode,double x,double z,double intensity) {
        public Control {
            Objects.requireNonNull(mode);
            double length=Math.hypot(x,z);
            if(!(length>0 && Double.isFinite(length) && intensity>=0 && intensity<=1))
                throw new IllegalArgumentException("motor input");
            x/=length;
            z/=length;
        }
        public double speed(double attribute) {
            return switch(mode) {
                case WALK -> intensity*Math.min(WALK_CAP,Math.max(0,attribute)*WALK_FACTOR);
            };
        }
    }
    public record Leg(double length,Cell exit) {
        public static final Leg UNIT=new Leg(1,null);
        public Leg {
            if(!(length>=1 && length<=MAX_LENGTH)) throw new IllegalArgumentException("leg");
        }
        public boolean ordinary() { return length==1 && exit==null; }
        public int baseline() {
            return length==1?Definition.MOVE_TO.ticks:1+(int)Math.ceil((length-ARRIVAL)/WALK_CAP);
        }
        public Control steer(double dx,double dz,Cell target) {
            if(exit!=null) {
                double x=exit.x()-target.x(),z=exit.z()-target.z();
                // A small look-ahead inside the arrival disc eases into a bend.
                double lead=Math.min(.09,Math.max(0,.42-Math.hypot(dx,dz))*.4);
                dx+=lead*x/Math.hypot(x,z);
                dz+=lead*z/Math.hypot(x,z);
            }
            return new Control(Mode.WALK,dx,dz,1);
        }
    }
    // Fits the 36-tick physical limit at nominal speed, including initial offset.
    public static final double MAX_LENGTH=4.5;

    /** For a flat shortcut, intersect the swept square with every candidate column.
     * Axis bounds follow from the cell centres. The third separating axis is the
     * segment normal. Pad by the waypoint tolerance, including turns. */
    static boolean clear(Cell a,Cell b,Set<Cell> stand,Set<Cell> slabs,Body body) {
        int dx=b.x()-a.x(),dz=b.z()-a.z();
        if(a.y()!=b.y() || dx==0 || dz==0 || Math.hypot(dx,dz)>MAX_LENGTH
                || body.height>2 || body.width/2+ARRIVAL>=.5) return false;
        double span=(.5+body.width/2+ARRIVAL)*(Math.abs(dx)+Math.abs(dz));
        for(int x=Math.min(a.x(),b.x());x<=Math.max(a.x(),b.x());x++)
            for(int z=Math.min(a.z(),b.z());z<=Math.max(a.z(),b.z());z++) {
                if(Math.abs((x-a.x())*dz-(z-a.z())*dx)>span) continue;
                var p=new Cell(x,a.y(),z);
                // The eye voxel is deliberately omitted by the sensor. The actor
                // already occupies a, which is never inferred free for re-entry.
                if((!p.equals(a) && !stand.contains(p)) || slabs.contains(p)) return false;
            }
        return true;
    }

    /** Pull a bounded A* path taut. Keep straight unit steps for their original
     * feedback semantics. The controller can hand them off without stopping. */
    static List<Cell> smooth(Cell start,List<Cell> path,Set<Cell> stand,Set<Cell> slabs,Body body) {
        if(path.size()<2) return path;
        var result=new ArrayList<Cell>();
        Cell from=start;
        int remaining=24;
        for(int i=0;i<path.size();i++) {
            if(i>0 || body.centered) {
                for(int j=path.size()-1;j>i && remaining>0;j--) {
                    remaining--;
                    if(clear(from,path.get(j),stand,slabs,body)) { i=j; break; }
                }
            }
            from=path.get(i);
            result.add(from);
        }
        return result;
    }
    public static Leg leg(Cell start,List<Cell> path,int i,Set<Cell> slabs) {
        var from=i==0?start:path.get(i-1);
        var to=path.get(i);
        int dx=to.x()-from.x(),dz=to.z()-from.z();
        Cell exit=null;
        if(i+1<path.size()) {
            var next=path.get(i+1);
            if(from.y()==to.y() && to.y()==next.y() && !slabs.contains(from)
                    && !slabs.contains(to) && !slabs.contains(next)
                    && dx*(next.z()-to.z())!=dz*(next.x()-to.x())) exit=next;
        }
        return new Leg(Math.hypot(dx,dz),exit);
    }
}

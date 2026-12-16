package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import java.util.*;

/** Comparison of two complete trajectories, without a claim about an isolated cause. */
public final class Routes {
    private Routes() {}
    public static final String RULE="route/1 flat-empty walk=.14 arrival=.15 sequential";
    public static final int MIN_GAIN=2, LIMIT=1600;
    public record Attempt(UUID id,boolean b,List<UUID> operations,int ticks,double distance,long end) {
        public Attempt {
            operations=List.copyOf(operations);
            if(operations.isEmpty() || operations.size()>6 || ticks<1 || ticks>216 ||
                    !(distance>0 && distance<32) || end<ticks) throw new IllegalArgumentException("trial");
        }
    }
    public record Utility(int preparation,int trials,int returns,int gain,int breakEven,boolean explore) {}
    public static Utility assess(Design d,long elapsed,int uses) {
        int a=d.a.ticks,b=d.b.ticks;
        int prepare=Math.toIntExact(elapsed)+4*(Actions.Definition.LOOK_AT.ticks+1);
        int trials=2*(a+b),back=4*a,price=prepare+trials+back,gain=a-b;
        // Unknown future demand. Permit a bounded information purchase only for
        // a meaningful predicted gain, with room for the reverse-order replication.
        boolean possible=gain>=MIN_GAIN && 2L*price+a<=LIMIT;
        boolean useful=gain*(long)uses>=price || gain>=2*MIN_GAIN;
        return new Utility(prepare,trials,back,gain,gain<=0?0:(price+gain-1)/gain,possible && useful);
    }
    public record Question(Cell start,Cell end) {}
    public record Prediction(List<Cell> path,double length,int turns,int ticks) {
        public Prediction { path=List.copyOf(path); }
        public String summary() {
            return String.format(Locale.ROOT,"%.2fb %d legs %d turns ~%dt ±?",length,path.size(),turns,ticks);
        }
    }
    public record Design(Question question,Prediction a,Prediction b,Motor.Body body) {
        public boolean comparable() { return b!=null; }
        public Prediction predict(boolean alternative) { return alternative?Objects.requireNonNull(b):a; }
        public List<Cell> back() {
            var points=new ArrayList<>(a.path);
            Collections.reverse(points);
            points.remove(0);
            points.add(question.start);
            return List.copyOf(points);
        }
    }
    // Ordered squared lengths alone would conflate distinct bends. Transform both
    // polylines together under each symmetry of a square and keep the least pair.
    public record Dependency(long a,long b,double width,double height) {}
    private static long shape(Cell from,List<Cell> path,int symmetry) {
        long value=0;
        for(var point:path) {
            int x=point.x()-from.x(),z=point.z()-from.z();
            if((symmetry&1)!=0) x=-x;
            if((symmetry&2)!=0) z=-z;
            value=value*81+40+((symmetry&4)==0?x*9+z:z*9+x);
            from=point;
        }
        return value;
    }
    public static Dependency dependency(Design d) {
        long a=Long.MAX_VALUE,b=Long.MAX_VALUE;
        for(int i=0;i<8;i++) {
            long x=shape(d.question.start,d.a.path,i),z=shape(d.question.start,d.b.path,i);
            if(x<a || x==a && z<b) { a=x; b=z; }
        }
        return new Dependency(a,b,d.body.width(),d.body.height());
    }
    static Design design(Cell start,List<Cell> a,List<Cell> b,Motor.Body body) {
        return new Design(new Question(start,a.get(a.size()-1)),predict(start,a),b.isEmpty()?null:predict(start,b),body);
    }
    static Prediction predict(Cell start,List<Cell> path) {
        double length=0;
        int turns=0,ticks=0;
        for(int i=0;i<path.size();i++) {
            var leg=Motor.leg(start,path,i,Set.of());
            length+=leg.length();
            if(leg.exit()!=null) turns++;
            ticks+=leg.baseline();
        }
        return new Prediction(path,length,turns,ticks);
    }
}

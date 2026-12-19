package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import java.util.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.MOVE_TO;

/** Individual evidence for one physical primitive. Only Estimate crosses into search. */
public final class Experience {
    private Experience() {}
    public enum Mode { OFF, ON, FROZEN }
    public enum Context { FLAT_EMPTY, OTHER }
    public enum Basis { OFF, INCOMPATIBLE, CONTEXT, SPARSE, STALE, DISPUTED, SUPPORTED, OBSERVED, REPORTED }
    // Stable semantic dependency, independent of the process-local catalog counter.
    public static final String RULE="move/1:ground:empty:cardinal:active_ticks:"+Actions.WALK_CAP+":"+Actions.WALK_FACTOR+":"+Actions.ARRIVAL+":"+MOVE_TO.ticks;
    public static final int WINDOW=12, FRESH=24000;
    public record Estimate(int ticks,int count,double spread,Basis basis) {
        public static Estimate prior(Basis reason) { return new Estimate(MOVE_TO.ticks,0,0,reason); }
    }
    public record Sample(UUID operation,UUID goal,int plan,long tick,int forecast,int ticks) {
        public Sample {
            Objects.requireNonNull(operation);
            Objects.requireNonNull(goal);
            if(plan<1 || plan>32 || tick<0 || ticks<1 || ticks>36 || forecast<1 || forecast>36)
                throw new IllegalArgumentException("measurement");
        }
    }
    public static boolean eligible(Definition action,Context context,State execution,ActionResult result,boolean uninterrupted) {
        return action==MOVE_TO && context==Context.FLAT_EMPTY && uninterrupted && execution==State.COMPLETED
                && result.effect()==Effect.CONFIRMED && result.detail()==Detail.OK;
    }

    // One serial action per resident per tick. The newest tick also fences old
    // deliveries after compaction. Extremes retain their original evidence.
    public record Memory(AgentId owner,long total,List<Sample> recent,Sample fastest,Sample slowest) {
        public Memory {
            Objects.requireNonNull(owner);
            recent=List.copyOf(recent);
            if(total<0 || recent.size()!=Math.min(total,WINDOW)
                    || (total==0)!=(fastest==null) || (total==0)!=(slowest==null))
                throw new IllegalArgumentException("size");
            long last=-1;
            var ids=new HashSet<UUID>();
            for(var s:recent) {
                if(!ids.add(s.operation) || s.tick<=last || s.ticks<fastest.ticks || s.ticks>slowest.ticks)
                    throw new IllegalArgumentException("history");
                last=s.tick;
            }
            if(total>0) for(var extreme:List.of(fastest,slowest))
                if(extreme.tick>last || extreme.tick>=recent.get(0).tick && !recent.contains(extreme))
                    throw new IllegalArgumentException("origin");
        }
        public static Memory empty(AgentId owner) { return new Memory(owner,0,List.of(),null,null); }
        public long latest() { return recent.isEmpty()?-1:recent.get(recent.size()-1).tick; }
        public Memory observe(AgentId author,Sample s) {
            if(!owner.equals(author) || s.tick<=latest() || total==Long.MAX_VALUE
                    || total>0 && (fastest.operation.equals(s.operation) || slowest.operation.equals(s.operation))
                    || recent.stream().anyMatch(old->old.operation.equals(s.operation))) return this;
            var next=new ArrayList<>(recent);
            if(next.size()==WINDOW) next.remove(0);
            next.add(s);
            return new Memory(owner,total+1,next,
                    fastest==null || s.ticks<fastest.ticks?s:fastest,
                    slowest==null || s.ticks>slowest.ticks?s:slowest);
        }
        public Estimate estimate(long now) {
            if(now<latest()) return Estimate.prior(Basis.INCOMPATIBLE);
            int n=0,sum=0,squares=0;
            for(var s:recent) if(now-s.tick<=FRESH) {
                n++;
                sum+=s.ticks;
                squares+=s.ticks*s.ticks;
            }
            double variance=n==0?0:(double)(squares*n-sum*sum)/(n*n);
            var basis=n<4?(n<recent.size()?Basis.STALE:Basis.SPARSE):
                    variance>1?Basis.DISPUTED:Basis.SUPPORTED;
            int ticks=basis==Basis.SUPPORTED?Math.round((sum+MOVE_TO.ticks)/(n+1f)):MOVE_TO.ticks;
            return new Estimate(ticks,n,Math.sqrt(variance),basis);
        }
    }
}

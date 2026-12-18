package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;

/** Evidence from consecutive cell crossings, never an internal duration or an identity. */
public final class ObservedMotion {
    private ObservedMotion() {}
    public static final int REST=12, LIMIT=12;
    public static final String RULE="crossing/1:creature2:opaque-floor:axis:rest="+REST+":ack=1:"+Experience.RULE;

    public record Episode(long first,long last,int dx,int dz) {
        public Episode {
            long blocks=Math.abs((long)dx)+Math.abs((long)dz);
            if(first<0 || last<=first || dx!=0 && dz!=0 || blocks<2 || blocks>6 ||
                    last-first<blocks || last-first>blocks*(REST-1)) throw new IllegalArgumentException("crossings");
        }
        public int blocks() { return Math.abs(dx)+Math.abs(dz); }
        public double pace() { return (double)(last-first)/blocks(); }
        public double uncertainty() { return 1.0/blocks(); }
        int direction() { return dx<0?1:dx>0?2:dz<0?4:8; }
    }

    /** One anonymous association. A break invalidates the entire unfinished segment. */
    public static final class Watch {
        private long tick=-1,track,first,last;
        private Cell at,begin;
        private int still,sx,sz;
        public void reset() { at=begin=null; still=0; tick=-1; }
        private void rest(Cell c) { at=c; begin=null; still=1; }
        public Optional<Episode> frame(long now,long association,Cell c) {
            if(now<=tick) return Optional.empty();
            if(now-tick!=1 || association!=track || c==null) { at=begin=null; still=0; }
            tick=now;
            track=association;
            if(c==null) return Optional.empty();
            if(at==null) rest(c);
            else if(c.equals(at)) {
                still=Math.min(REST,still+1);
                if(still==REST && begin!=null) {
                    var start=begin;
                    begin=null;
                    int dx=c.x()-start.x(),dz=c.z()-start.z();
                    if(Math.abs(dx)+Math.abs(dz)>=2)
                        return Optional.of(new Episode(first,last,dx,dz));
                }
            } else {
                int x=c.x()-at.x(),z=c.z()-at.z();
                if(at.y()!=c.y() || Math.abs(x)+Math.abs(z)!=1 || begin==null && still<REST
                        || begin!=null && (x!=sx || z!=sz || now-last>=REST ||
                            Math.abs(c.x()-begin.x())+Math.abs(c.z()-begin.z())>6)) {
                    rest(c);
                } else {
                    if(begin==null) { first=now; begin=c; sx=x; sz=z; }
                    at=c;
                    last=now;
                    still=1;
                }
            }
            return Optional.empty();
        }
    }

    /** Bounded source partition of IndividualMemory. The crossing time is the local origin key. */
    public record Evidence(AgentId owner,long total,List<Episode> recent) {
        public Evidence {
            Objects.requireNonNull(owner);
            recent=List.copyOf(recent);
            if(total<0 || recent.size()!=Math.min(total,LIMIT)) throw new IllegalArgumentException("size");
            long prior=-1;
            for(var e:recent) {
                if(prior>=0 && e.first-prior<=REST) throw new IllegalArgumentException("overlap");
                prior=e.last;
            }
        }
        public static Evidence empty(AgentId id) { return new Evidence(id,0,List.of()); }
        public long latest() { return recent.isEmpty()?-1:recent.get(recent.size()-1).last; }
        public Evidence add(AgentId id,Episode e,long now) {
            if(!owner.equals(id) || total==Long.MAX_VALUE || now<e.last || now-e.last<REST-1 ||
                    latest()>=0 && e.first-latest()<=REST) return this;
            var window=new ArrayList<>(recent);
            window.add(e);
            if(window.size()>LIMIT) {
                // Preserve the two actual witnesses of a disjoint pace interval
                // while both remain applicable. Keep chronological replay fencing.
                Episode low=null,high=null;
                for(var candidate:window) if(now-candidate.last<=Experience.FRESH) {
                    if(low==null || candidate.pace()+candidate.uncertainty()<=low.pace()+low.uncertainty()) low=candidate;
                    if(high==null || candidate.pace()-candidate.uncertainty()>=high.pace()-high.uncertainty()) high=candidate;
                }
                int evict=0;
                if(low!=null && high.pace()-high.uncertainty()>low.pace()+low.uncertainty())
                    while(window.get(evict)==low || window.get(evict)==high) evict++;
                window.remove(evict);
            }
            return new Evidence(id,total+1,window);
        }
        public Estimate estimate(long now) {
            if(now<latest()) return Estimate.prior(Basis.INCOMPATIBLE);
            int n=0,directions=0;
            double lower=0,upper=Double.POSITIVE_INFINITY,sum=0,error=0;
            boolean incompatible=false;
            for(var e:recent) {
                if(now-e.last>Experience.FRESH) continue;
                n++;
                directions|=e.direction();
                double pace=e.pace(),u=e.uncertainty();
                sum+=pace;
                error=Math.max(error,u);
                lower=Math.max(lower,pace-u);
                upper=Math.min(upper,pace+u);
                // Do not transfer motion faster than the body's cap or an unusually slow gait.
                if(pace+u<1/Actions.WALK_CAP || pace-u>1.25/Actions.WALK_CAP) incompatible=true;
            }
            var basis=lower>upper?Basis.DISPUTED:incompatible?Basis.INCOMPATIBLE:
                    n<3 || Integer.bitCount(directions)<2?(n<recent.size()?Basis.STALE:Basis.SPARSE):Basis.OBSERVED;
            // Conditional transfer to one own nominal block, plus own arrival acknowledgement.
            int ticks=basis==Basis.OBSERVED?(int)Math.round(sum/n)+1:Actions.Definition.MOVE_TO.ticks;
            return new Estimate(ticks,n,error,basis);
        }
    }
}

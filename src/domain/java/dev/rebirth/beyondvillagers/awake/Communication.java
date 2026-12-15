package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.MOVE_TO;

/** Typed turns. A conversation identifies two local roles, never a globally recognised person. */
public final class Communication {
    private Communication() {}
    public static final String RULE="direct/1:"+Experience.RULE;
    public static final int LIMIT=4, DURATION=4;
    public static final int MIN=(int)Math.ceil((1-Actions.ARRIVAL)/Actions.WALK_CAP)+1;
    public static final int MAX=MOVE_TO.ticks+2;
    public static final Ref WALK=new Ref(Kind.ACTION,"rebirth:move_to");
    public record Question(UUID conversation,long sent,Ref action,Context context,String semantics) {}
    public record Reply(UUID conversation,long sent,Question subject,Claim content) {}
    // Origin is a reference to the latest contributing operation, not its contents.
    public record Claim(UUID origin,long first,long last,int support,Quantity price,double spread) {
        public boolean valid(long now) {
            return origin!=null && first>=0 && last<=now && first<=last && now-first<=Experience.FRESH
                    && support>=4 && support<=Experience.WINDOW && last-first>=support-1
                    && price!=null && price.unit()==Unit.TICKS && price.value()>=MIN && price.value()<=MAX
                    && spread>=0 && spread<=1;
        }
    }
    public record Report(Claim claim,long learned) {}
    public static boolean needsPrice(boolean sensitive,Estimate estimate,Context context) {
        return sensitive && context==Context.FLAT_EMPTY && switch(estimate.basis()) {
            case OFF, SPARSE, STALE -> true;
            default -> false;
        };
    }
    public static Question ask(UUID id,long now) {
        return new Question(id,now,WALK,Context.FLAT_EMPTY,RULE);
    }
    private static boolean understood(Question q) {
        return q!=null && q.conversation!=null && q.sent>=0 && WALK.equals(q.action)
                && q.context==Context.FLAT_EMPTY && RULE.equals(q.semantics);
    }
    /** Called by the speaker on its own EL projection only. No forwarding. */
    public static Reply answer(Question q,Memory personal,long now) {
        if(!understood(q) || now-q.sent!=2) return null;
        var estimate=personal.estimate(now);
        if(estimate.basis()!=Basis.SUPPORTED) return null;
        var samples=personal.recent();
        var latest=samples.get(samples.size()-1);
        var first=samples.get(samples.size()-estimate.count());
        var claim=new Claim(latest.operation(),first.tick(),latest.tick(),estimate.count(),
                new Quantity(estimate.ticks(),Unit.TICKS),estimate.spread());
        return new Reply(q.conversation,now,q,claim);
    }
    /** Only low-risk ranking may use this unverified testimony. No inference of independent sources. */
    public record Evidence(List<Report> entries) {
        public Evidence {
            entries=List.copyOf(entries);
            if(entries.size()>LIMIT) throw new IllegalArgumentException("limit");
            var origins=new HashSet<UUID>();
            long previous=-1;
            for(var r:entries) {
                if(!r.claim.valid(r.learned) || r.learned<=previous || !origins.add(r.claim.origin))
                    throw new IllegalArgumentException("claim");
                previous=r.learned;
            }
        }
        public Evidence receive(Question q,Reply reply,long now) {
            if(!understood(q) || reply==null || !q.equals(reply.subject) || !q.conversation.equals(reply.conversation)
                    || now-q.sent!=DURATION || reply.sent-q.sent!=2 || reply.content==null
                    || !reply.content.valid(now) || reply.content.last>reply.sent) return this;
            var next=new ArrayList<Report>();
            for(var r:entries) {
                if(r.learned>=now || r.claim.origin.equals(reply.content.origin)) return this;
                if(r.claim.valid(now)) next.add(r);
            }
            if(next.size()==LIMIT) return this;
            next.add(new Report(reply.content,now));
            return new Evidence(next);
        }
        public Estimate estimate(long now) {
            Claim chosen=null;
            for(var r:entries) {
                if(r.learned>now) return Estimate.prior(Basis.INCOMPATIBLE);
                if(!r.claim.valid(now)) continue;
                if(chosen!=null && !chosen.price.equals(r.claim.price)) return Estimate.prior(Basis.DISPUTED);
                if(chosen==null || chosen.spread<r.claim.spread) chosen=r.claim;
            }
            if(chosen==null) return Estimate.prior(entries.isEmpty()?Basis.SPARSE:Basis.STALE);
            return new Estimate((int)chosen.price.value(),1,Math.max(1,chosen.spread),Basis.REPORTED);
        }
    }
}

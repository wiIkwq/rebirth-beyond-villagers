package dev.rebirth.beyondvillagers.awake;

import java.util.*;
import dev.rebirth.beyondvillagers.awake.Planning.Source;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;

/** One comparable function: acquire a unit on level ground with an empty hand. */
public final class Acquisition {
    private Acquisition() {}
    public static final int LIMIT=32, PACK=4, MAX_FACTS=LIMIT*PACK, MARGIN=2, SETTLE=12;
    public static final String RULE="acquire/1:empty-flat:items:active+settle="+SETTLE;
    public enum Outcome { VERIFIED, INCOMPLETE, UNCERTAIN, REJECTED }
    public record Context(Ref output,Ref block,int breakTicks) {
        public Context {
            output.require(Kind.ITEM);
            block.require(Kind.BLOCK);
            if(breakTicks<1 || breakTicks>240) throw new IllegalArgumentException("duration");
        }
        public boolean matches(Harvest h) {
            return h!=null && h.block().equals(block) && h.output().equals(output) && h.tool()==null && h.ticks()==breakTicks;
        }
    }
    public record Offer(Source mined,Source loose,Context context,int moveA,int moveB) {
        public int a() { return moveA+context.breakTicks+Actions.Definition.LOOK_AT.ticks+Actions.Definition.PICKUP_ITEM.ticks; }
        public int b() { return moveB+Actions.Definition.PICKUP_ITEM.ticks; }
        public int span() { return moveB-moveA; }
        public Utility utility(long deficit) {
            // No credit for hypothetical future goals. Both units must be useful now.
            return new Utility(a()+b()+SETTLE+40,Math.abs(a()-b()),Math.min(2,deficit),SETTLE);
        }
    }
    public record Utility(int reservedTicks,int priorGap,long usefulUnits,int unpricedDelay) {
        public boolean worthwhile() {
            return usefulUnits==2 && priorGap<=unpricedDelay && reservedTicks<Routes.LIMIT;
        }
    }
    public record Fact(UUID goal,UUID study,UUID attempt,UUID operation,UUID broken,Context context,
                       boolean mined,int span,int forecast,int handling,int movement,int guard,
                       int delta,long at,long revision,Outcome outcome) {
        public Fact {
            Objects.requireNonNull(goal);
            Objects.requireNonNull(attempt);
            Objects.requireNonNull(operation);
            if(at<0 || revision<1 || Math.abs((long)span)>1600 || forecast<1 || forecast>1600 ||
                    handling<0 || movement<0 || guard<0 || handling>1600 || movement>1600 || guard>1600 ||
                    outcome==Outcome.VERIFIED && (delta!=1 || handling<1 || mined!=(broken!=null)))
                throw new IllegalArgumentException("evidence");
        }
        public boolean usable(Context c,long now) {
            return context.equals(c) && outcome==Outcome.VERIFIED && at<=now && now-at<=Experience.FRESH;
        }
    }
    private record Group(Context context,boolean mined,Outcome outcome,long revision) {}
    public record Book(List<Fact> facts) {
        public static final Book EMPTY=new Book(List.of());
        public Book {
            facts=List.copyOf(facts);
            if(facts.size()>MAX_FACTS || slots(facts)>LIMIT) throw new IllegalArgumentException("capacity");
            var seen=new HashSet<UUID>();
            long last=-1;
            for(var f:facts) {
                if(f.at<=last || !seen.add(f.attempt) || !seen.add(f.operation) || f.broken!=null && !seen.add(f.broken))
                    throw new IllegalArgumentException("duplicate");
                last=f.at;
            }
        }
        private static int slots(List<Fact> facts) {
            var used=new HashMap<Group,Integer>();
            int slots=0;
            for(var f:facts) {
                var group=new Group(f.context,f.mined,f.outcome,f.revision);
                if((used.merge(group,1,Integer::sum)-1)%PACK==0) slots++;
            }
            return slots;
        }
        public int slots() { return slots(facts); }
        public Book append(List<Fact> batch) {
            if(batch.isEmpty() || facts.size()+batch.size()>MAX_FACTS) return this;
            var all=new ArrayList<>(facts);
            all.addAll(batch);
            try { return new Book(all); }
            catch(IllegalArgumentException duplicate) { return this; }
        }
        public int pairs(Context c,long now) {
            return pairs(c,now,null).size();
        }
        private List<List<Fact>> pairs(Context c,long now,Integer span) {
            var byGoal=new LinkedHashMap<UUID,List<Fact>>();
            for(var f:facts) if(f.study!=null && f.usable(c,now) && (span==null || span==f.span))
                byGoal.computeIfAbsent(f.goal,k->new ArrayList<>()).add(f);
            return byGoal.values().stream().filter(p->p.size()==2 && p.get(0).mined!=p.get(1).mined &&
                    p.get(0).study.equals(p.get(1).study) && p.get(0).span==p.get(1).span).toList();
        }
        public boolean disputed(Offer offer,long now) {
            var pairs=pairs(offer.context,now,offer.span());
            if(pairs.size()<2) return false;
            for(boolean method:new boolean[]{true,false}) {
                var range=pairs.stream().flatMap(List::stream).filter(f->f.mined==method)
                        .mapToInt(Fact::handling).summaryStatistics();
                for(var f:facts) if(f.study==null && f.mined==method && f.span==offer.span() && f.usable(offer.context,now)
                        && (f.handling>=range.getMax()+MARGIN || f.handling<=range.getMin()-MARGIN)) return true;
            }
            return false;
        }
        public Price experimental(Offer offer,long now) {
            if(disputed(offer,now)) return null;
            var pairs=pairs(offer.context,now,offer.span());
            if(pairs.size()<2) return null;
            int order=0,sign=0,a=0,b=0;
            var studies=new HashSet<UUID>();
            for(var pair:pairs) {
                var first=pair.get(0);
                if(!studies.add(first.study)) return null;
                order|=first.mined?1:2;
                int x=pair.get(first.mined?0:1).handling,y=pair.get(first.mined?1:0).handling;
                if(Math.abs(x-y)<MARGIN || sign!=0 && Integer.signum(x-y)!=sign) return null;
                sign=Integer.signum(x-y);
                a+=x; b+=y;
            }
            return order==3?new Price(a/pairs.size(),b/pairs.size(),"PAIRED"):null;
        }
    }
    public record Price(int a,int b,String basis) {
        public int cost(boolean mine,Offer o) { return mine?a+o.moveA:b+o.moveB; }
    }
    public record Policy(Book experiments,boolean explore,Source required,long now,Book concepts,
                         dev.rebirth.beyondvillagers.foundation.Identity.AgentId owner) {}
    public record Choice(Offer offer,Price price,boolean train,boolean firstMine,String reason) {}
    public static Choice choose(Offer o,Policy p,long deficit) {
        if(p.experiments.disputed(o,p.now)) return new Choice(o,null,false,false,"DISPUTED");
        var price=p.experiments.experimental(o,p.now);
        var definition=Concepts.derive(p.owner,p.concepts,o.context,p.now);
        if(definition.isPresent()) {
            var d=definition.get();
            if(d.status()==Concepts.Status.CONFLICT) return new Choice(o,null,false,false,"CONFLICT");
            var abstracted=Concepts.apply(d,o);
            if(abstracted!=null) {
                if(price!=null && Integer.compare(price.cost(true,o),price.cost(false,o))!=
                        Integer.compare(abstracted.cost(true,o),abstracted.cost(false,o)))
                    return new Choice(o,null,false,false,"DISAGREE");
                // Overlapping operations do not increase the support or discount twice.
                return new Choice(o,abstracted,false,false,price==null?"CONCEPT":"AGREEMENT");
            }
        }
        int n=p.experiments.pairs(o.context,p.now);
        // Two useful units, no speculative extra mining. With a wider cost gap
        // the known compulsory wait cannot affect the choice.
        boolean learn=price==null && p.explore && p.required==null && n<2 &&
                p.experiments.slots()<=LIMIT-2 && o.utility(deficit).worthwhile();
        return new Choice(o,price,learn,n%2==0,learn?"COMPARE":price!=null?"PAIRED":"PRIOR");
    }
}

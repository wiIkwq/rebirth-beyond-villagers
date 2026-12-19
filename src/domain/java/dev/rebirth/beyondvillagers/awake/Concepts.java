package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.awake.Acquisition.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Reversible projection. Definitions and links have no storage or execution authority. */
public final class Concepts {
    private Concepts() {}
    public enum Status { UNKNOWN, HYPOTHESIS, SUPPORTED, CONFLICT, STALE }
    public enum Label { UNIT_SOURCE, TRANSFORMED, DIRECT, LOWER_HANDLING }
    public record Band(int min,int max,int goals) {
        public Band {
            if(min<1 || min>max || goals<1) throw new IllegalArgumentException("band");
        }
        public boolean separates(Band other) { return max+Acquisition.MARGIN<=other.min; }
    }
    /** Scoped conjunction of observed input, effect, required operations and handling range. */
    public record Clause(UUID id,Ref input,Ref output,int delta,Set<Actions.Definition> requires,
                         Band handling,List<UUID> support) {
        public Clause {
            requires=Set.copyOf(requires);
            support=List.copyOf(support);
            output.require(Kind.ITEM);
            if(delta!=1 || support.size()<2 || support.size()>Acquisition.MAX_FACTS ||
                    !requires.contains(Actions.Definition.PICKUP_ITEM)) throw new IllegalArgumentException("predicate");
            input.require(requires.contains(Actions.Definition.BREAK_BLOCK)?Kind.BLOCK:Kind.ITEM);
        }
        public boolean sameEffect(Clause other) { return output.equals(other.output) && delta==other.delta; }
    }
    private static Clause induce(UUID parent,List<Fact> active,boolean broken,Band band) {
        var examples=active.stream().filter(f->(f.broken()!=null)==broken).toList();
        var first=examples.get(0);
        var effects=EnumSet.of(Actions.Definition.PICKUP_ITEM);
        if(broken) effects.add(Actions.Definition.BREAK_BLOCK);
        var input=broken?first.context().block():first.context().output();
        var id=UUID.nameUUIDFromBytes((parent+"/"+input).getBytes(StandardCharsets.UTF_8));
        return new Clause(id,input,first.context().output(),first.delta(),effects,band,
                examples.stream().map(Fact::operation).toList());
    }
    public record Definition(UUID id,AgentId owner,Context scope,int revision,long formed,long updated,
                             Status status,Band mined,Band loose,List<Fact> history,List<UUID> exceptions,List<Clause> clauses) {
        public Definition {
            clauses=List.copyOf(clauses);
            if(clauses.size()!=(status==Status.SUPPORTED?2:0)) throw new IllegalArgumentException("scope");
            history=List.copyOf(history);
            exceptions=List.copyOf(exceptions);
        }
        public Optional<Clause> match(Ref input,Context context,boolean complete) {
            if(!complete || !scope.equals(context)) return Optional.empty();
            return clauses.stream().filter(c->c.input.equals(input)).findFirst();
        }
        public Set<Label> classify(Ref seen,Context context,boolean complete) {
            if(match(seen,context,complete).isEmpty()) return Set.of();
            boolean block=seen.equals(scope.block());
            if(!block && !seen.equals(scope.output())) return Set.of();
            var method=block?Label.TRANSFORMED:Label.DIRECT;
            var labels=EnumSet.of(method);
            labels.addAll(ConceptGraph.project(this).parents(method,context));
            return Set.copyOf(labels);
        }
    }
    public enum Revision { EQUIVALENT, REFINED, REVALIDATE, UNSUPPORTED }
    public static Revision compare(Definition old,Definition next) {
        if(!old.owner.equals(next.owner) || !old.scope.equals(next.scope) || !old.id.equals(next.id))
            return Revision.UNSUPPORTED;
        if(old.equals(next)) return Revision.EQUIVALENT;
        if(old.revision>=next.revision || !next.history.subList(0,old.history.size()).equals(old.history)
                || next.status!=Status.SUPPORTED) return Revision.REVALIDATE;
        return Revision.REFINED;
    }
    /** The only safe merge here is a replay of the same lineage or an exact extension. */
    public static Optional<Definition> merge(Definition first,Definition second) {
        return switch(compare(first,second)) {
            case EQUIVALENT -> Optional.of(first);
            case REFINED -> Optional.of(second);
            default -> Optional.empty();
        };
    }
    public static Price apply(Definition d,Offer o) {
        var left=d.match(o.mined().form(),o.context(),true).orElse(null);
        var right=d.match(o.loose().form(),o.context(),true).orElse(null);
        if(left==null || right==null || left==right || !left.sameEffect(right) ||
                !left.requires.contains(Actions.Definition.BREAK_BLOCK)) return null;
        var x=left.handling;
        var y=right.handling;
        boolean a=x.max+o.moveA()+Acquisition.MARGIN<=y.min+o.moveB();
        boolean b=y.max+o.moveB()+Acquisition.MARGIN<=x.min+o.moveA();
        if(!a && !b) return null;
        return new Price(x.max,y.max,"CONCEPT");
    }
    private static Band band(List<Fact> verified,boolean mine) {
        var examples=verified.stream().filter(f->f.mined()==mine).toList();
        if(examples.isEmpty()) return null;
        var range=examples.stream().mapToInt(Fact::handling).summaryStatistics();
        return new Band(range.getMin(),range.getMax(),(int)examples.stream().map(Fact::goal).distinct().count());
    }
    public static Optional<Definition> derive(AgentId owner,Book book,Context scope,long now) {
        var history=book.facts().stream().filter(f->f.context().equals(scope)).toList();
        if(history.isEmpty()) return Optional.empty();
        var verified=history.stream().filter(f->f.usable(scope,now)).toList();
        var a=band(verified,true);
        var b=band(verified,false);
        var exceptions=new ArrayList<UUID>();
        // A new observation outside an established handling envelope invalidates
        // that abstraction, without removing earlier successes.
        for(boolean method:new boolean[]{true,false}) {
            var examples=history.stream().filter(f->f.mined()==method && f.outcome()==Outcome.VERIFIED).toList();
            if(examples.size()<3) continue;
            var first=examples.get(0);
            var next=examples.stream().filter(f->!first.goal().equals(f.goal())).findFirst().orElse(null);
            if(next==null) continue;
            for(var f:examples) if(f.at()>next.at() && (f.handling()>=Math.max(first.handling(),next.handling())+Acquisition.MARGIN ||
                    f.handling()<=Math.min(first.handling(),next.handling())-Acquisition.MARGIN)) exceptions.add(f.operation());
        }
        boolean sufficient=a!=null && b!=null && a.goals>=2 && b.goals>=2;
        var status=!exceptions.isEmpty()?Status.CONFLICT:verified.isEmpty()?
                history.stream().anyMatch(f->f.outcome()==Outcome.VERIFIED)?Status.STALE:Status.UNKNOWN:
                !sufficient?Status.HYPOTHESIS:a.separates(b) || b.separates(a)?Status.SUPPORTED:Status.CONFLICT;
        var first=history.get(0);
        var id=UUID.nameUUIDFromBytes((owner+"/"+first.operation()+"/"+Acquisition.RULE).getBytes(StandardCharsets.UTF_8));
        return Optional.of(new Definition(id,owner,scope,history.size(),first.at(),history.get(history.size()-1).at(),
                status,a,b,history,exceptions,status==Status.SUPPORTED?
                List.of(induce(id,verified,true,a),induce(id,verified,false,b)):List.of()));
    }
}

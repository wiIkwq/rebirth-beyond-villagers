package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Acquisition.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import java.util.*;
import net.minecraft.world.entity.item.ItemEntity;

/** Passive extension of Awakening. No action channel, world search or retries. */
final class Supply {
    private final Awakening goal;
    private final IndividualMemory memory;
    final long start;
    Experiment study;
    Choice choice;
    private UUID trial,broken;
    private ItemEntity original,emitted;
    private boolean mine;
    private int initial,handling,walk,guard;
    private long rules;
    final List<Fact> samples=new ArrayList<>();
    String reason="IDLE";
    boolean closed;
    long reasoningNs;

    Supply(Awakening goal) {
        this.goal=goal;
        memory=goal.owner.experience;
        start=WorldClock.of(goal.owner.body.getServer()).tick().value();
    }
    boolean waitingForDrop() { return !closed && broken!=null && emitted!=null; }
    Policy policy(WorkSight sight,long t) {
        if(closed || memory.experimental==Experience.Mode.OFF && memory.concept==Experience.Mode.OFF ||
                sight.limited() || sight.scene().hand()!=null || goal.failures!=0 && !waitingForDrop()) return null;
        Source required=null;
        if(choice!=null) {
            var offer=choice.offer();
            if(broken!=null && study!=null) {
                // Only a newly visible candidate can complete the conditional plan.
                var seen=sight.bindings().keySet().stream().filter(s->!s.equals(offer.loose())).toList();
                if(seen.size()==1) required=seen.get(0);
            } else if(study!=null) required=mine?offer.mined():offer.loose();
        }
        boolean available=memory.experimental!=Experience.Mode.OFF && memory.supply.error.isEmpty();
        return new Policy(available?memory.supply.book:Book.EMPTY,
                available && memory.experimental==Experience.Mode.ON && choice==null,required,t+20,
                memory.concept==Experience.Mode.OFF?Book.EMPTY:memory.concepts.book,goal.owner.id);
    }
    void accept(Choice proposal,Plan plan,WorkSight sight,long now) {
        if(closed) return;
        if(choice==null) {
            if(proposal==null) return;
            reason=proposal.reason();
            choice=proposal;
            var offer=proposal.offer();
            original=sight.bindings().get(offer.loose());
            rules=goal.rules;
            if(!proposal.train()) {
                if(memory.concept!=Experience.Mode.ON && !(memory.experimental==Experience.Mode.ON &&
                        memory.supply.book.experimental(offer,now)!=null)) { closed=true; return; }
                mine=offer.mined().equals(plan.source());
            } else {
                study=new Experiment(goal.owner.id,UUID.randomUUID(),goal.goalId,start,
                    new Experiment.Design(Experiment.Domain.STOCK,offer.a(),offer.b(),Acquisition.MARGIN,2));
                if(!study.admit(now,true,original!=null && goal.compatible() && goal.owner.journal.idle(),
                    offer.utility(goal.goal.desired().minimum().value()-goal.count()).reservedTicks())) { stop(study.reason()); return; }
                mine=proposal.firstMine();
            }
        }
        if(sight.limited() || rules!=goal.rules || plan.source()==null || sight.scene().hand()!=null ||
                !sight.scene().slabs().isEmpty() || now-start>=Routes.LIMIT) { stop("CONTEXT"); return; }
        var offer=choice.offer();
        if(broken!=null) {
            var item=sight.bindings().get(plan.source());
            if(item==null || item==original) stop("UNLINKED");
            return;
        }
        if(!plan.source().equals(mine?offer.mined():offer.loose()) ||
                !mine && sight.bindings().get(plan.source())!=original ||
                !offer.context().matches(RebirthBeyondVillagers.FKB.active(goal.owner.body.getServer()).harvest().get(offer.mined().form()))) {
            stop("CHANGED");
            return;
        }
        initial=goal.count();
        trial=study==null?UUID.randomUUID():study.begin(now);
        if(trial==null) stop(study.reason());
    }
    void stop(String why) {
        if(closed) return;
        closed=true;
        if(study!=null && study.phase()!=Experiment.Phase.INTEGRATED) study.stop(why);
        if(choice!=null) reason=why;
    }
    void feedback(Feedback f) {
        if(closed || choice==null || trial==null) return;
        var action=f.step().action();
        if(action==Definition.MOVE_TO) walk+=f.ticks();
        else handling+=f.ticks();
        guard+=f.guardWait();
        boolean ok=f.execution()==State.COMPLETED && f.uninterrupted() && f.hand()==null &&
                goal.count()==initial+f.delta() && f.revision()==rules && f.tick()-start<Routes.LIMIT;
        if(ok && action==Definition.BREAK_BLOCK && mine && broken==null) {
            emitted=goal.current.soleEmission();
            broken=f.operation();
            handling+=Acquisition.SETTLE;
            return;
        }
        if(ok && (action==Definition.LOOK_AT || action==Definition.MOVE_TO)) return;
        ok=ok && action==Definition.PICKUP_ITEM && f.delta()==1 && mine==(broken!=null) &&
                goal.current.loose!=null && goal.current.loose==(mine?emitted:original);
        var offer=choice.offer();
        var outcome=ok?Outcome.VERIFIED:f.execution()==State.OUTCOME_UNCERTAIN?Outcome.UNCERTAIN:
                f.execution()==State.FAILED?Outcome.REJECTED:Outcome.INCOMPLETE;
        var fact=new Fact(goal.goalId,study==null?null:study.id,trial,f.operation(),broken,offer.context(),mine,offer.span(),
                mine?offer.a():offer.b(),handling,walk,guard,f.delta(),f.tick(),rules,outcome);
        samples.add(fact);
        if(memory.concept==Experience.Mode.ON) memory.concepts.record(List.of(fact));
        if(study==null) {
            if(memory.experimental==Experience.Mode.ON && memory.supply.book.experimental(offer,f.tick())!=null) {
                if(!memory.supply.record(List.of(fact))) reason="REVIEW_FULL";
                else if(memory.supply.book.disputed(offer,f.tick())) reason="DISPUTED";
                else reason=ok?"CONSISTENT":"INCONCLUSIVE";
            }
            if(!ok || samples.size()>=2 || goal.satisfied()) { closed=true; return; }
            mine=!mine;
            trial=broken=null;
            handling=walk=guard=0;
            return;
        }
        if(!ok) {
            memory.supply.record(samples);
            stop(outcome.name());
            return;
        }
        if(!study.observe(trial,broken==null?List.of(f.operation()):List.of(broken,f.operation()),f.tick())) {
            stop(study.reason()); return;
        }
        if(samples.size()==2) {
            boolean applied=study.publish(f.tick(),goal.owner.id,()->memory.supply.record(samples));
            reason=applied?"INTEGRATED":study.reason();
            closed=true;
        } else {
            mine=!mine;
            trial=broken=null;
            handling=walk=guard=0;
        }
    }
}

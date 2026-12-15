package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Planning;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import dev.rebirth.beyondvillagers.foundation.ObservationJobs.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.*;

/** Mutable session owned by the logical server. All worker inputs are values. */
final class Awakening {
    enum Phase { PROPOSED, EVALUATED, COMMITTED, ACTIVE, SUSPENDED, COMPLETED, FAILED, ABANDONED }
    final Residents owner;
    final BodyAction.Area area;
    final Goal goal;
    final UUID goalId=UUID.randomUUID();
    final Set<Cell> visited=new HashSet<>();
    final Set<Source> avoid=new HashSet<>();
    final Deque<Plan> history=new ArrayDeque<>();
    Phase phase=Phase.PROPOSED;
    String reason="ready";
    long rules,next,workerNs,routeNs;
    int workTicks,elapsedTicks,queueTicks,communicationTicks,actionTicks;
    long serverNs;
    boolean waitingForInput() { return pending!=null || conversation.waiting(); }
    int attempts,failures,stock,index,nodes,paths;
    record Attempt(UUID goal,int number,long revision,long job,long generation) {}
    long planLatency,submittedAt;
    record Feedback(Identity.AgentId agent,UUID goal,int plan,UUID operation,Step step,Ref hand,
                    Experience.Context context,boolean uninterrupted,String semantics,int baseline,int prediction,
                    long planLatency,int guardWait,int ticks,double distance,State execution,
                    ActionResult result,int delta,boolean achieved,long tick,long revision) {}
    final Deque<Feedback> feedback=new ArrayDeque<>();
    final Deque<Scene> memory=new ArrayDeque<>();
    int actions,planNumber,stale;
    Attempt attempt;
    Job<Computation> pending;
    WorkSight sight,waitingOn;
    int wakes;
    Plan plan;
    BodyAction current;
    int baseline,forecast;
    Experience.Estimate submittedWalk,planWalk;
    long learningNs,motorNs;
    final Conversation conversation=new Conversation();
    Plan beforeQuestion;

    Awakening(Residents owner,BodyAction.Area area,Ref item,int count) {
        this.owner=owner;
        this.area=area;
        if(count<1 || count>64) throw new IllegalArgumentException();
        goal=new Goal(new Ref(Kind.GOAL,"rebirth:stock"),new HasAtLeast(item,new Quantity(count,Unit.ITEMS)));
    }
    static final String KEY=RebirthBeyondVillagers.ID+"_awakening";
    void persist(UUID operation,String result) {
        var data=owner.body.getPersistentData();
        var tag=data.getCompound(KEY);
        tag.putInt("schema",1);
        tag.putUUID("world",owner.id.world());
        tag.putUUID("agent",owner.id.id());
        tag.putLong("generation",owner.perception.generation);
        tag.putUUID("goal",goalId);
        tag.putInt("low",owner.demand==null?0:owner.demand.low);
        tag.putString("item",goal.desired().item().key());
        tag.putLong("target",goal.desired().minimum().value());
        tag.putLong("catalog",rules);
        tag.putString("phase",phase.name());
        tag.putInt("observed",count());
        if(operation!=null) {
            tag.putUUID("operation",operation);
            tag.putString("outcome",result);
        }
        data.put(KEY,tag);
    }
    boolean compatible() {
        var data=owner.body.getPersistentData();
        if(!data.contains(KEY)) return true;
        var tag=data.getCompound(KEY);
        return tag.getInt("schema")==1 && tag.hasUUID("world") && owner.id.world().equals(tag.getUUID("world"))
                && tag.hasUUID("agent") && owner.id.id().equals(tag.getUUID("agent"))
                && !tag.getString("outcome").equals("OUTCOME_UNCERTAIN");
    }
    private void recordFeedback(State state,long t) {
        if(feedback.size()==24) feedback.removeFirst();
        var step=current.step;
        var f=new Feedback(owner.id,goalId,planNumber,current.operation,step,current.initialHand,
                current.context,current.uninterrupted,Experience.RULE,baseline,forecast,
                planLatency,current.guardWait,current.age,current.distance(),state,
                ActionResult.classify(step.action(),state,current.rejection),current.gained,satisfied(),t,rules);
        feedback.addLast(f);
        long start=System.nanoTime();
        owner.experience.accept(f);
        learningNs+=System.nanoTime()-start;
    }
    void stop(Phase end,String why) {
        conversation.cancel();
        if(pending!=null) Residents.jobs.cancel(owner.id);
        if(current!=null) {
            current.cancel();
            if(feedback.isEmpty() || !feedback.peekLast().operation.equals(current.operation))
                recordFeedback(current.state,WorldClock.of(owner.body.getServer()).tick().value());
            if(current.guard!=null) current.guard.finish(current.state==State.OUTCOME_UNCERTAIN);
        }
        current=null;
        pending=null;
        plan=null;
        waitingOn=end==Phase.SUSPENDED?sight:null;
        sight=null;
        phase=end;
        reason=why;
        if(compatible()) persist(null,why);
    }
    private void retry(String why,long tick) {
        stop(++failures>=5?Phase.SUSPENDED:Phase.ACTIVE,why);
        next=tick+5;
    }
    int count() {
        var bag=owner.body.getInventory();
        int n=0;
        for(int i=0;i<bag.getContainerSize();i++) if(BodyAction.matches(bag.getItem(i),goal.desired().item()))
            n+=bag.getItem(i).getCount();
        return n;
    }
    boolean satisfied() {
        stock=count();
        return goal.desired().evaluate(new Quantity(stock,Unit.ITEMS),Evidence.OBSERVED,true)==Truth.TRUE;
    }
    private boolean unsafe() {
        var v=owner.body;
        return v.isOnFire() || v.getHealth()<=4 || v.isPassenger() || v.isBaby() || v.isInWater() || BodyAction.moving(v);
    }
    private String exhausted() {
        if(workTicks>=1600 || elapsedTicks>=1600) return "BUDGET_TIME";
        if(attempts>=32 && pending==null && plan==null) return "BUDGET_ATTEMPTS";
        if(failures>=8) return "BUDGET_FAILURES";
        return null;
    }
    boolean tick(SimulationTick now,boolean admission) {
        long t=now.value();
        if(phase==Phase.SUSPENDED) {
            var body=owner.body;
            if(reason.equals("NEEDS_RECONCILIATION") || reason.contains("OUTCOME_UNCERTAIN")
                    || reason.startsWith("BUDGET_")) return false;
            var limit=exhausted();
            if(limit!=null) { stop(Phase.SUSPENDED,limit); return false; }
            if(t<next || !admission || owner.perception.busy()) return false;
            next=t+40;
            if(!area.permits(body,body.blockPosition()) || body.isSleeping()) {
                stop(Phase.ABANDONED,"authority"); return false;
            }
            if(unsafe()) return false;
            if(!compatible()) { stop(Phase.SUSPENDED,"NEEDS_RECONCILIATION"); return false; }
            var book=RebirthBeyondVillagers.FKB.active(body.getServer());
            if(!book.stackLimits().containsKey(goal.desired().item())) return false;
            var fresh=WorkSight.read(owner,area,book,goal.desired().item());
            boolean changed=reason.equals("physical safety") || rules!=book.revision()
                    || waitingOn!=null && !waitingOn.equivalent(fresh);
            waitingOn=fresh;
            if(!changed) return true;
            wakes++;
            avoid.clear();
            visited.clear();
            waitingOn=null;
            phase=Phase.COMMITTED;
            rules=book.revision();
            next=t+1;
            return true;
        }
        if(phase!=Phase.ACTIVE && phase!=Phase.COMMITTED && phase!=Phase.PROPOSED && phase!=Phase.EVALUATED) return false;
        var v=owner.body;
        if(!area.permits(v,v.blockPosition()) || v.isSleeping()) {
            stop(Phase.ABANDONED,"authority"); return false;
        }
        if(unsafe()) {
            next=t+40;
            stop(Phase.SUSPENDED,"physical safety"); return false;
        }
        if(phase==Phase.ACTIVE && satisfied()) { stop(Phase.COMPLETED,"verified stock"); return false; }
        var limit=exhausted();
        if(limit!=null) { stop(Phase.SUSPENDED,limit); return false; }
        // Elapsed time remains the hard ceiling, including delays and communication.
        elapsedTicks++;
        if(conversation.waiting()) communicationTicks++;
        else if(plan!=null) actionTicks++;
        else if(phase==Phase.ACTIVE && (!admission || pending!=null && !pending.finished()
                || owner.perception.busy() || t<next)) queueTicks++;
        else workTicks++;
        if(phase==Phase.PROPOSED) {
            var catalog=RebirthBeyondVillagers.FKB.active(v.getServer());
            if(!catalog.stackLimits().containsKey(goal.desired().item())) {
                stop(Phase.FAILED,"UNSUPPORTED");
                return false;
            }
            stock=count();
            phase=Phase.EVALUATED;
            return false;
        }
        if(phase==Phase.EVALUATED) {
            phase=Phase.COMMITTED;
            return false;
        }
        if(phase==Phase.COMMITTED) {
            if(!compatible()) { stop(Phase.SUSPENDED,"NEEDS_RECONCILIATION"); return false; }
            persist(null,"begin");
        }
        if(phase==Phase.COMMITTED && satisfied()) { stop(Phase.COMPLETED,"verified stock"); return false; }
        phase=Phase.ACTIVE;
        var catalog=RebirthBeyondVillagers.FKB.active(v.getServer());
        if(!catalog.stackLimits().containsKey(goal.desired().item())) {
            stop(Phase.SUSPENDED,"UNSUPPORTED"); return false;
        }
        if(rules!=0 && rules!=catalog.revision()) {
            rules=catalog.revision();
            retry("STALE rules",t);
            return false;
        }
        rules=catalog.revision();

        if(conversation.waiting()) {
            conversation.advance(owner,t);
            if(conversation.waiting()) return false;
            reason="refresh after question";
        }
        if(plan!=null) return execute(now,catalog);
        if(pending!=null && t>pending.request.deadline().value()) {
            stale++;
            retry("STALE deadline",t);
            return false;
        }
        if(t<next || !admission || owner.perception.busy()) return false;
        var item=goal.desired().item();
        if(pending==null) {
            if(Residents.jobs.size()>=32) return false;
            var capture=WorkSight.read(owner,area,catalog,item);
            var last=feedback.peekLast();
            Source reposition=last!=null && last.step().action()==Definition.PICKUP_ITEM
                    && last.result().detail()==Detail.NO_EVIDENCE?
                    new Source(last.step().target(),last.step().object()):null;
            submittedWalk=owner.experience.snapshot(t,BodyAction.startContext(v));
            var input=new Input(goal,capture.scene(),catalog.harvest(),visited,avoid,512,reposition,submittedWalk);
            var req=new Request(capture.view(),owner.perception.generation,new Scope(6,346,4,false),
                    Priority.P3,input.budget(),new SimulationTick(t+20));
            pending=Residents.jobs.offer(req,input.budget(),view->Planning.measure(view,input));
            if(pending==null) return true; // capture consumed an admission
            submittedAt=t;
            attempts++;
            attempt=new Attempt(goalId,attempts,rules,pending.id,req.generation());
            if(memory.size()==8) memory.removeFirst();
            memory.addLast(capture.scene());
            sight=capture;
            reason="planning";
            return true;
        }
        if(!attempt.goal().equals(goalId) || attempt.job()!=pending.id || attempt.generation()!=owner.perception.generation
                || attempt.revision()!=rules || attempt.number()!=attempts) {
            retry("STALE job",t); return false;
        }
        var result=Residents.jobs.take(pending,pending.request,now);
        if(result.isEmpty()) return false;
        var answer=result.get();
        pending=null;
        workerNs+=answer.nanos();
        if(answer.state()!=Result.ACCEPTED) { retry(answer.state().name(),t); return false; }
        var latest=WorkSight.read(owner,area,catalog,item);
        if(!sight.equivalent(latest) || !submittedWalk.equals(owner.experience.snapshot(t,BodyAction.startContext(v)))) {
            stale++;
            retry("STALE observations",t); return true;
        }
        sight=latest;
        routeNs+=answer.value().routeNs();
        var proposal=answer.value().plan();
        paths+=proposal.paths();
        nodes+=proposal.expanded();
        if(conversation.start(owner,proposal,submittedWalk,goalId,t)) {
            beforeQuestion=proposal;
            reason="asking MOVE_TO active ticks";
            return true;
        }
        plan=proposal;
        planWalk=submittedWalk;
        planLatency=t-submittedAt;
        planNumber++;
        if(history.size()==12) history.removeFirst();
        history.addLast(plan);
        reason=plan.status().name();
        if(plan.steps().isEmpty()) {
            if(plan.status()==Status.NEEDS_INFORMATION && failures<2) retry("incomplete observation",t);
            else stop(Phase.SUSPENDED,reason);
            return true;
        }
        index=0;
        return true;
    }

    private boolean execute(SimulationTick now,Fundamentals.Catalog catalog) {
        long t=now.value();
        var v=owner.body;
        // A successful walk acknowledges arrival without moving. Only that
        // zero-displacement tick can also start one next locomotion primitive.
        for(int pass=0;pass<2;pass++) {
            var step=plan.steps().get(index);
            if(step.action()==Definition.BREAK_BLOCK) {
                var rule=catalog.harvest().get(step.object());
                var wanted=goal.desired().item();
                var bag=v.getInventory();
                boolean space=false;
                for(int i=0;i<bag.getContainerSize() && !space;i++) {
                    var slot=bag.getItem(i);
                    space=slot.isEmpty() || BodyAction.matches(slot,wanted) && !slot.hasTag()
                            && slot.getCount()<slot.getMaxStackSize();
                }
                if(!space || rule==null || rule.tool()!=null && !BodyAction.matches(v.getMainHandItem(),rule.tool())) {
                    retry("STALE equipment or capacity",t);
                    return false;
                }
            }
            if(current==null) {
                baseline=switch(step.action()) {
                    case BREAK_BLOCK -> catalog.harvest().get(step.object()).ticks();
                    case MOVE_TO -> step.leg().baseline();
                    default -> step.action().ticks;
                };
                forecast=step.action()==Definition.MOVE_TO && step.leg().ordinary()?plan.walkTicks():baseline;
                current=new BodyAction(owner,area,step,sight.bindings().get(plan.source()));
                if(step.action().material()) {
                    current.guard=OperationGuard.begin(current,now,rules,goalId);
                    if(current.guard==null) { retry("resource busy",t); return false; }
                }
            }
            if(current.guard!=null) {
                if(current.guard.waiting()) { current.guardWait++; return false; }
                if(!current.guard.ready(now)) { stop(Phase.SUSPENDED,"NEEDS_RECONCILIATION"); return false; }
            }
            var running=current;
            long motorStart=step.action()==Definition.MOVE_TO?System.nanoTime():0;
            var state=current.tick(t);
            if(step.action()==Definition.MOVE_TO) motorNs+=System.nanoTime()-motorStart;
            if(running!=current || state==State.EXECUTING) return false;
            if(step.action()==Definition.OBSERVE) visited.add(step.target());
            actions++;
            recordFeedback(state,t);
            if(current.guard!=null) {
                persist(current.operation,state.name());
                current.guard.finish(state==State.OUTCOME_UNCERTAIN);
            }
            reason=step.action()+" "+state;
            if(state==State.OUTCOME_UNCERTAIN) { stop(Phase.SUSPENDED,reason); return false; }
            if(state!=State.COMPLETED) {
                // A transient failure and a moving item do not condemn a cell for the entire goal.
                if(plan.source()!=null && step.action()==Definition.BREAK_BLOCK &&
                        (plan.alternatives()>1 || current.rejection==Detail.POLICY))
                    avoid.add(plan.source());
                retry(reason,t); return false;
            }
            current=null;
            if(++index==plan.steps().size()) {
                plan=null;
                sight=null;
                next=t+(step.action()==Definition.BREAK_BLOCK?12:1);
            } else if(step.action()==Definition.MOVE_TO && plan.steps().get(index).action()==Definition.MOVE_TO) {
                continue;
            }
            return false;
        }
        return false;
    }
}

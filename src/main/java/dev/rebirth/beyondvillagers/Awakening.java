package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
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
    Phase phase=Phase.COMMITTED;
    String reason="ready";
    long rules,next,started,workerNs;
    int attempts,failures,stock,index,nodes,paths;
    Job<Plan> pending;
    WorkSight sight;
    Plan plan;
    BodyAction current;

    Awakening(Residents owner,BodyAction.Area area,Ref item,int count) {
        this.owner=owner;
        this.area=area;
        if(count<1 || count>64) throw new IllegalArgumentException();
        goal=new Goal(new Ref(Kind.GOAL,"rebirth:stock"),new HasAtLeast(item,new Quantity(count,Unit.ITEMS)));
        started=owner.clock.active();
    }
    void stop(Phase end,String why) {
        if(pending!=null) Residents.jobs.cancel(owner.id);
        if(current!=null) current.cancel();
        current=null;
        pending=null;
        plan=null;
        sight=null;
        phase=end;
        reason=why;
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
    boolean tick(SimulationTick now,boolean admission) {
        long t=now.value();
        if(phase!=Phase.ACTIVE && phase!=Phase.COMMITTED) return false;
        var v=owner.body;
        if(!area.permits(v,v.blockPosition()) || v.isSleeping()) {
            stop(Phase.ABANDONED,"authority"); return false;
        }
        if(satisfied()) { stop(Phase.COMPLETED,"verified stock"); return false; }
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
        if(owner.clock.active()-started>1600 || attempts>=32 && pending==null && plan==null) {
            stop(Phase.SUSPENDED,"budget"); return false;
        }
        if(plan!=null) {
            var step=plan.steps().get(index);
            if(current==null) current=new BodyAction(owner,area,step,sight.bindings().get(plan.source()));
            var state=current.tick(t);
            if(state==State.EXECUTING) return false;
            reason=step.action()+" "+state;
            if(state==State.OUTCOME_UNCERTAIN) { stop(Phase.SUSPENDED,reason); return false; }
            if(state!=State.COMPLETED) {
                if(plan.source()!=null) avoid.add(plan.source());
                retry(reason,t); return false;
            }
            current=null;
            if(++index==plan.steps().size()) {
                visited.add(VoxelSensor.cell(v.blockPosition()));
                plan=null;
                sight=null;
                next=t+(step.action()==Definition.BREAK_BLOCK?12:1);
            }
            return false;
        }
        if(t<next || !admission || owner.perception.busy()) return pending!=null;
        var item=goal.desired().item();
        if(pending==null) {
            var capture=WorkSight.read(owner,area,catalog,item);
            var input=new Input(goal,capture.scene(),catalog.harvest(),visited,avoid,512);
            var req=new Request(capture.view(),owner.perception.generation,new Scope(6,243,2,false),
                    Priority.P1,input.budget(),new SimulationTick(t+20));
            pending=Residents.jobs.offer(req,input.budget(),view->Planning.solve(view,input));
            if(pending==null) return false;
            attempts++;
            sight=capture;
            reason="planning";
            return true;
        }
        var result=Residents.jobs.take(pending,pending.request,now);
        if(result.isEmpty()) return true;
        var answer=result.get();
        pending=null;
        workerNs+=answer.nanos();
        if(answer.state()!=Result.ACCEPTED) { retry(answer.state().name(),t); return false; }
        var latest=WorkSight.read(owner,area,catalog,item);
        if(!sight.scene().equals(latest.scene()) || !sight.view().samples().equals(latest.view().samples())) {
            retry("STALE observations",t); return false;
        }
        sight=latest;
        plan=answer.value();
        paths+=plan.paths();
        nodes+=plan.expanded();
        if(history.size()==12) history.removeFirst();
        history.addLast(plan);
        reason=plan.status().name();
        if(plan.steps().isEmpty()) { stop(Phase.SUSPENDED,reason); return false; }
        index=0;
        return false;
    }
}

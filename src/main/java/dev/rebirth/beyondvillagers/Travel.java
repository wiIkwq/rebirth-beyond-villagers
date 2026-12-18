package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Routes.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import dev.rebirth.beyondvillagers.foundation.ObservationJobs.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** One permission-scoped movement goal. All physical transitions use BodyAction. */
final class Travel {
    enum Phase { REVIEW, PREPARE, DISCOVER, ALIGN, CHECK, TRIAL, RETURN, APPLY, DONE, STOPPED }
    final UUID id=UUID.randomUUID();
    final Residents owner;
    final BodyAction.Area area;
    final Cell target;
    final long started,generation,rules;
    final float health;
    final double speed;
    final Experience.Mode mode;
    RouteEvidence.Status status=RouteEvidence.Status.UNKNOWN;
    long learningCost;
    boolean published;
    private CompletableFuture<GuardFile.Review> review;
    private WorkSight sight;
    Job<Optional<Design>> pending;
    Design design;
    Utility utility;
    Experiment study;
    Phase phase=Phase.REVIEW;
    String reason="review";
    long elapsed,jobWait,plannedAt,firstMotion,workerNs;
    long queueNs,publicationNs;
    int rejectedAdmission,readyBlocked;
    String jobCause="NONE";
    private void timing() {
        queueNs=pending.queueNs();
        publicationNs=pending.publishWaitNs();
    }
    int trialTicks,returnTicks,applicationTicks,preparation,waitingTicks;
    boolean chosenB;
    private int waited,index;
    private Vec3 expected;
    private Float yaw,pitch;
    private Cell from;
    private List<Cell> path;
    BodyAction action;
    final List<Attempt> runs=new ArrayList<>();
    private final List<UUID> operations=new ArrayList<>();
    private double measured;
    private int ticks;
    private boolean alternative;
    private UUID trialId;

    Travel(Residents a,BodyAction.Area area,Cell target) {
        this.owner=a;
        this.area=area;
        this.target=target;
        this.mode=a.experience.experimental;
        generation=a.perception.generation;
        started=WorldClock.of(a.body.getServer()).tick().value();
        rules=RebirthBeyondVillagers.FKB.active(a.body.getServer()).revision();
        expected=a.body.position();
        health=a.body.getHealth();
        speed=a.body.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }
    boolean terminal() { return phase==Phase.DONE || phase==Phase.STOPPED; }
    boolean waiting() { return pending!=null || phase==Phase.DISCOVER || phase==Phase.CHECK; }
    void stop(String why) {
        if(terminal()) return;
        if(pending!=null) {
            timing();
            if(jobCause.equals("NONE")) jobCause="CANCEL_"+why;
            Residents.jobs.cancel(owner.id);
        }
        if(action!=null) action.cancel();
        if(study!=null) study.stop(why);
        pending=null;
        action=null;
        sight=null;
        phase=Phase.STOPPED;
        reason=why;
    }
    private static BlockPos pos(Cell c) { return new BlockPos(c.x(),c.y(),c.z()); }
    private boolean safe() {
        var v=owner.body;
        return area.permits(v,pos(target)) && !v.isBaby() && v.isAlive() && !v.isSleeping() && !v.isTrading()
                && !v.isOnFire() && !v.isPassenger() && !v.isInWater() && health>4 && health==v.getHealth()
                && speed==v.getAttributeValue(Attributes.MOVEMENT_SPEED) && !BodyAction.moving(v)
                && v.position().distanceToSqr(expected)<1e-8 && v.getMainHandItem().isEmpty()
                && (phase==Phase.REVIEW || phase==Phase.PREPARE || BodyAction.walkingContext(v)==Experience.Context.FLAT_EMPTY);
    }
    private void waitTick() {
        waitingTicks++;
        if(++waited>=100) stop("WAIT_LIMIT");
    }
    boolean tick(SimulationTick now,boolean admit) {
        if(terminal()) return false;
        long t=now.value();
        long previous=elapsed;
        elapsed=t-started;
        if(elapsed>Routes.LIMIT) { stop("BUDGET"); return false; }
        if((previous>0 && elapsed!=previous+1) || generation!=owner.perception.generation ||
                rules!=RebirthBeyondVillagers.FKB.active(owner.body.getServer()).revision()) {
            stop("STALE"); return false;
        }
        if(!GoalCheckpoint.compatible(owner) || !owner.journal.idle()) { stop("NEEDS_RECONCILIATION"); return false; }
        if(mode!=owner.experience.experimental) { stop("MODE_CHANGED"); return false; }
        if(!safe()) { stop("INTERRUPTED"); return false; }
        switch(phase) {
            case REVIEW -> {
                if(!owner.journal.started()) {
                    if(review==null) {
                        if(!admit) { waitTick(); return false; }
                        review=OperationGuard.review(owner.body);
                        return true;
                    }
                    if(!review.isDone()) { waitTick(); return false; }
                    var proof=review.isCompletedExceptionally()?null:review.getNow(null);
                    if(proof==null || !proof.clean() && !proof.summary().equals("NO_JOURNAL")) {
                        stop("NEEDS_RECONCILIATION"); return false;
                    }
                }
                phase=Phase.PREPARE;
                waited=0;
            }
            case PREPARE -> {
                preparation++;
                if(action==null && BodyAction.startContext(owner.body)==Experience.Context.FLAT_EMPTY) phase=Phase.DISCOVER;
                else {
                    if(preparation>4 || owner.body.position().distanceToSqr(Vec3.atBottomCenterOf(owner.body.blockPosition()))
                            >=Actions.ARRIVAL*Actions.ARRIVAL) { stop("CONTEXT"); return false; }
                    if(perform(new Step(Definition.MOVE_TO,VoxelSensor.cell(owner.body.blockPosition()),null),t)) phase=Phase.DISCOVER;
                }
            }
            case DISCOVER -> { return discover(now,admit); }
            case ALIGN -> {
                preparation++;
                if(perform(new Step(Definition.LOOK_AT,target,null),t)) phase=Phase.CHECK;
            }
            case CHECK -> {
                if(!admit || owner.perception.busy()) { waitTick(); return false; }
                waited=0;
                var current=WorkSight.travel(owner,area);
                if(!controlled(current)) stop("CHANGED");
                else nextRun(t);
                return true;
            }
            case TRIAL, RETURN, APPLY -> move(t);
            default -> throw new IllegalStateException();
        }
        return false;
    }
    private boolean discover(SimulationTick now,boolean admit) {
        long t=now.value();
        if(pending!=null && t>pending.request.deadline().value()) {
            jobCause=pending.finished()?"DEADLINE_READY":pending.queueNs()<0?"DEADLINE_QUEUED":"DEADLINE_RUNNING";
            stop("STALE_JOB"); return false;
        }
        if(!admit || owner.perception.busy()) {
            if(!admit) rejectedAdmission++;
            if(pending!=null && pending.finished()) readyBlocked++;
            waitTick(); return false;
        }
        if(pending==null) {
            if(Residents.jobs.size()>=32) { waitTick(); return false; }
            sight=WorkSight.travel(owner,area);
            if(sight.limited()) { stop("COVERAGE"); return true; }
            var scene=sight.scene();
            var destination=target;
            boolean compare=mode!=Experience.Mode.OFF && owner.experience.routeError().isEmpty();
            var request=new Request(sight.view(),generation,new Scope(6,346,5,false),Priority.P4,512,new SimulationTick(t+20));
            pending=Residents.jobs.offer(request,512,v->Planning.travel(v,scene,destination,compare));
            if(pending==null) waitTick();
            return true;
        }
        var output=Residents.jobs.take(pending,pending.request,now);
        if(output.isEmpty()) { waitTick(); return false; }
        timing();
        jobWait=t-pending.request.input().observedAt().value();
        pending=null;
        var result=output.get();
        jobCause=result.state().name();
        workerNs=result.nanos();
        if(result.state()!=Result.ACCEPTED || result.value().isEmpty()) {
            stop(result.state()==Result.ACCEPTED?"NO_ROUTE":"STALE_JOB"); return false;
        }
        var latest=WorkSight.travel(owner,area);
        design=result.value().get();
        if(latest.limited() || !sight.equivalent(latest) || !Planning.stillClear(latest.view(),latest.scene(),design)) {
            stop("STALE_VIEW"); return true;
        }
        sight=null;
        plannedAt=t;
        waited=0;
        phase=Phase.ALIGN;
        reason="planned";
        return true;
    }
    private boolean controlled(WorkSight current) {
        var v=owner.body;
        if(yaw==null) { yaw=v.getYRot(); pitch=v.getXRot(); }
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(v.getYRot()-yaw))<=5 && Math.abs(v.getXRot()-pitch)<=5
                && BodyAction.startContext(v)==Experience.Context.FLAT_EMPTY && !current.limited()
                && Planning.stillClear(current.view(),current.scene(),design);
    }
    private void nextRun(long t) {
        int count=runs.size();
        if(design.comparable()) {
            var memory=owner.experience;
            var key=Routes.dependency(design);
            if(memory.disputed(key)) {
                status=RouteEvidence.Status.CONFLICT;
                begin(Phase.APPLY,design.question().start(),design.a().path());
                return;
            }
            if(utility==null) utility=Routes.assess(design,elapsed,1);
            var old=memory.routes().claim(key,t);
            status=old.status();
            if(mode==Experience.Mode.ON && utility.explore() && !old.resolved() && status!=RouteEvidence.Status.CONFLICT &&
                    old.count()<4 && memory.routes().pairs().stream().filter(p->t-p.first().end()<=RouteEvidence.FRESH).count()<=RouteEvidence.CAP-4) {
                if(study==null) {
                    study=new Experiment(owner.id,id,id,started,new Experiment.Design(Experiment.Domain.ROUTE,
                            design.a().ticks(),design.b().ticks(),Routes.MIN_GAIN,8));
                    if(!study.admit(t,true,safe(),utility.trials()+utility.returns()+design.a().ticks())) {
                        stop(study.reason()); return;
                    }
                }
                boolean enough=count==4 || count==8;
                if(enough) {
                    var batch=RouteEvidence.series(id,design,runs);
                    var prospective=memory.routes().append(batch,t).claim(key,t);
                    enough=count==8 || prospective.status()!=RouteEvidence.Status.INCONCLUSIVE ||
                            runs.stream().mapToInt(Attempt::ticks).distinct().count()==1;
                    if(enough) {
                        published=study.publish(t,owner.id,()->memory.remember(batch,t));
                        learningCost=elapsed;
                        status=memory.routes().claim(key,t).status();
                    }
                }
                if(!enough) {
                    alternative=count%4==1 || count%4==2;
                    begin(Phase.TRIAL,design.question().start(),design.predict(alternative).path());
                    return;
                }
            }
            chosenB=Planning.preferAlternative(design,memory.routes(),t);
        }
        begin(Phase.APPLY,design.question().start(),design.predict(chosenB).path());
    }
    private void begin(Phase next,Cell start,List<Cell> steps) {
        if(next==Phase.TRIAL) {
            trialId=study.begin(started+elapsed);
            if(trialId==null) { stop(study.reason()); return; }
        }
        phase=next;
        from=start;
        path=steps;
        index=ticks=0;
        operations.clear();
        measured=0;
    }
    private boolean perform(Step step,long t) {
        if(action==null) action=new BodyAction(owner,area,step,null);
        var result=action.tick(t);
        expected=owner.body.position();
        if(result==State.EXECUTING) return false;
        if(result!=State.COMPLETED) { stop(result+"/"+action.rejection); return false; }
        if(phase==Phase.TRIAL || phase==Phase.APPLY || phase==Phase.RETURN) {
            var center=Vec3.atBottomCenterOf(action.target);
            if(!action.uninterrupted || expected.distanceToSqr(center)>=Actions.ARRIVAL*Actions.ARRIVAL) {
                stop("UNVERIFIED"); return false;
            }
            operations.add(action.operation);
            measured+=action.distance();
        }
        action=null;
        return true;
    }
    private void move(long t) {
        if(firstMotion==0) firstMotion=t;
        ticks++;
        if(phase==Phase.TRIAL) trialTicks++;
        else if(phase==Phase.RETURN) returnTicks++;
        else applicationTicks++;
        var goal=path.get(index);
        if(!perform(new Step(Definition.MOVE_TO,goal,null,false,Motor.leg(from,path,index,Set.of())),t)) return;
        if(++index<path.size()) return;
        switch(phase) {
            case TRIAL -> {
                if(!study.observe(trialId,operations,t)) { stop(study.reason()); return; }
                runs.add(new Attempt(trialId,alternative,operations,ticks,measured,t));
                begin(Phase.RETURN,target,design.back());
            }
            case RETURN -> phase=Phase.ALIGN;
            case APPLY -> {
                if(chosenB && mode==Experience.Mode.ON && owner.experience.checkRoute(
                        Routes.dependency(design),operations.get(operations.size()-1),ticks,t))
                    status=RouteEvidence.Status.CONFLICT;
                phase=Phase.DONE;
                reason="ARRIVED";
            }
            default -> throw new IllegalStateException();
        }
    }
}

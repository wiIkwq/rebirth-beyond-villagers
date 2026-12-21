package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;

/** Session authority is transient. Only the bounded debt of an unmet stock episode survives. */
final class Demand {
    static final int PERIOD=20, COOLDOWN=80;
    final Ref item;
    final int low,target;
    final BodyAction.Area area;
    final String key;
    long next;
    int generated;
    double shortage;
    private String candidate;
    private long sampleAt;
    private CompletableFuture<GuardFile.Review> review;
    private boolean waitingForPermit;
    boolean waitingForPermit() { return waitingForPermit; }

    Demand(BodyAction.Area area,Ref item,int low,int target) {
        item.require(Kind.ITEM);
        if(low<1 || low>target || target>64) throw new IllegalArgumentException();
        this.area=area;
        this.item=item;
        this.low=low;
        this.target=target;
        key=RebirthBeyondVillagers.ID+"_maintenance_"+item.key();
    }
    private boolean safe(Residents a) {
        var v=a.body;
        return v.isAlive() && !v.isBaby() && !v.isSleeping() && !v.isTrading() && !v.isPassenger()
                && !v.isInWater() && !BodyAction.moving(v) && v.getHealth()>4 && !v.isOnFire()
                && GoalCheckpoint.compatible(a) && a.journal.idle();
    }
    private boolean checked(Residents a) {
        if(a.journal.started()) return a.journal.idle();
        if(review==null) review=OperationGuard.review(a.body);
        if(review.isCompletedExceptionally()) return false;
        var result=review.getNow(null);
        // A completed refusal owns no worker. Only the next scheduled evaluation
        // may submit again. Every other negative verdict remains latched.
        if(result!=null && result.summary().equals("BUSY")) {
            review=null;
            waitingForPermit=true;
            return false;
        }
        return result!=null && (result.clean() || result.summary().equals("NO_JOURNAL"));
    }
    void stopped(Awakening goal,String why) {
        var a=goal.owner;
        var data=a.body.getPersistentData();
        if(!data.contains(key,10)) return;
        var tag=data.getCompound(key);
        if(!tag.hasUUID("goal") || !goal.goalId.equals(tag.getUUID("goal"))) return;
        if(goal.phase==Awakening.Phase.COMPLETED && goal.count()>=tag.getInt("target")) {
            data.remove(key);
            return;
        }
        if(why.equals("NEEDS_RECONCILIATION") || why.contains("OUTCOME_UNCERTAIN")) {
            tag.putBoolean("blocked",true);
            return;
        }
        if(!why.startsWith("BUDGET_") || tag.getBoolean("exhausted")) return;
        tag.putBoolean("exhausted",true);
        tag.putInt("failures",tag.getInt("failures")+goal.failures);
        tag.putString("reason",why);
        tag.putLong("since",WorldClock.of(a.body.getServer()).tick().value());
        candidate=null;
    }
    // True charges a near-field capture to the same structural budget as planning.
    boolean evaluate(Residents a,long tick,boolean admit) {
        if(tick<next || a.demand!=this || Residents.active.get(a.id.id())!=a
                || !a.id.id().equals(a.body.getUUID()) || !a.body.isAddedToWorld()) return false;
        waitingForPermit=false;
        next=tick+PERIOD;
        var v=a.body;
        if(!area.permits(v,v.blockPosition())) {
            a.cancelGoal();
            return false;
        }
        var data=v.getPersistentData();
        var m=a.mind;
        if(!safe(a) || !checked(a)) { candidate=null; return false; }
        int stock=0;
        var bag=v.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) if(BodyAction.matches(bag.getItem(i),item))
            stock+=bag.getItem(i).getCount();
        shortage=Math.max(0,target-stock)/(double)target;
        var tag=data.getCompound(key);
        if(data.contains(key)) {
            if(tag.getInt("schema")!=1 || !tag.hasUUID("agent") || !tag.hasUUID("world")
                    || !tag.getUUID("agent").equals(a.id.id()) || !tag.getUUID("world").equals(a.id.world())
                    || !tag.hasUUID("goal") || !tag.contains("spent",1) || tag.getBoolean("blocked")
                    || tag.getInt("target")<1 || tag.getInt("target")>64) return false;
            if(stock>=tag.getInt("target")) {
                if(m!=null && m.phase==Awakening.Phase.SUSPENDED && m.reason.startsWith("BUDGET_"))
                    m.stop(Awakening.Phase.COMPLETED,"verified stock");
                if(m==null || m.phase==Awakening.Phase.COMPLETED) data.remove(key);
                return false;
            }
            if(m==null && !tag.getBoolean("exhausted") && !tag.getBoolean("spent")) {
                // Explicit re-authorization after an interrupted session retains the old debt.
                tag.putBoolean("exhausted",true);
                tag.putLong("since",tick);
                tag.putString("reason","interrupted");
            }
            if(tag.getBoolean("spent") || !tag.getBoolean("exhausted") || target!=tag.getInt("target")
                    || !tag.contains("since",4) || tag.getLong("since")<0 || tag.getLong("since")>tick
                    || m!=null && (m.phase!=Awakening.Phase.SUSPENDED || !m.reason.startsWith("BUDGET_")
                    || !m.goalId.equals(tag.getUUID("goal")) || m.current!=null || m.pending!=null)) return false;
            if(!admit || a.perception.busy()) { next=tick+1; return false; }
            var fresh=WorkSight.read(a,area,RebirthBeyondVillagers.FKB.active(v.getServer()),item);
            if(fresh.limited() || fresh.scene().capacity()==0) { candidate=null; return true; }
            // Persist only a bounded set of previously visible source signatures.
            var sources=fresh.scene().sources().stream().map(s->GuardFile.hash(s.toString())).toList();
            var approaches=fresh.approaches().stream().map(s->GuardFile.hash(s.toString())).toList();
            if(!tag.contains("baseline",10)) {
                var baseline=new CompoundTag();
                for(String source:sources) baseline.putBoolean(source,true);
                tag.put("baseline",baseline);
                var paths=new CompoundTag();
                for(String source:approaches) paths.putBoolean(source,true);
                tag.put("approaches",paths);
                tag.putString("origin",GuardFile.hash(fresh.scene().start().toString()));
                return true;
            }
            String signal=sources.stream().filter(s->!tag.getCompound("baseline").contains(s)).findFirst().orElse(null);
            if(signal==null && tag.contains("approaches",10) &&
                    tag.getString("origin").equals(GuardFile.hash(fresh.scene().start().toString()))) {
                signal=approaches.stream().filter(s->tag.getCompound("baseline").contains(s) &&
                        !tag.getCompound("approaches").contains(s)).sorted().map(s->"path/"+s).findFirst().orElse(null);
            }
            if(signal!=null && signal.equals(candidate) && tick-sampleAt==PERIOD && tick-tag.getLong("since")>=COOLDOWN) {
                tag.putBoolean("spent",true);
                tag.putBoolean("exhausted",false);
                assign(a,tag);
            }
            candidate=signal;
            sampleAt=tick;
            return true;
        }
        if(stock>=low || m!=null && m.phase!=Awakening.Phase.COMPLETED) return false;
        tag.putInt("schema",1);
        tag.putUUID("world",a.id.world());
        tag.putUUID("agent",a.id.id());
        tag.putInt("target",target);
        tag.putBoolean("spent",false);
        assign(a,tag);
        data.put(key,tag);
        return false;
    }
    private void assign(Residents a,CompoundTag tag) {
        a.mind=new Awakening(a,area,item,target);
        tag.putUUID("goal",a.mind.goalId);
        generated++;
        candidate=null;
    }
}

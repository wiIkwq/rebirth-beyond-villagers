package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import dev.rebirth.beyondvillagers.awake.Communication;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Server thread only. The villager remains the sole owner of all vanilla data. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class Residents {
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void verifyDrop(EntityJoinLevelEvent event) {
        if(!event.getLevel().isClientSide && event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item)
            BodyAction.joined(item);
    }
    static final Map<UUID,Residents> active=new LinkedHashMap<>();
    private static final String GUARD=RebirthBeyondVillagers.ID+"_temporary_pause";
    final Villager body;
    final AgentId id;
    boolean ticking,sleeping;
    private net.minecraft.world.phys.Vec3 position;
    AgentTime clock;
    final Map<AgentView.Cell,dev.rebirth.beyondvillagers.perception.Delta.Past> retired=new LinkedHashMap<>();
    Perception perception=new Perception();
    static int offset,backlog,served;
    static long elapsed,structuralNs,criticalNs,mindNs;
    private static int units,studyCursor;
    private static long rotateAt;
    private static final Set<Residents> window=new LinkedHashSet<>();
    private static void rotate(List<Residents> all,long tick) {
        window.removeIf(a->!eligible(a) || a.experience.observation()!=dev.rebirth.beyondvillagers.awake.Experience.Mode.ON);
        if(tick<rotateAt && !window.isEmpty()) return;
        window.clear();
        rotateAt=tick+80;
        int n=all.size(),first=studyCursor%n;
        for(int i=0;i<n && window.size()<4;i++) {
            var a=all.get((first+i)%n);
            if(eligible(a) && a.experience.observation()==dev.rebirth.beyondvillagers.awake.Experience.Mode.ON) {
                window.add(a);
                studyCursor=(first+i+1)%n;
            }
        }
    }

    final OperationGuard.Journal journal;
    final IndividualMemory experience;
    Travel travel;
    Awakening mind;
    Demand demand;
    long listeningUntil=-1;
    Communication.Reply answer(Communication.Question question,long tick) {
        return experience.reply(question,tick);
    }
    void cancelGoal() {
        if(travel!=null) travel.stop("CANCELLED");
        travel=null;
        if(mind!=null && mind.phase!=Awakening.Phase.COMPLETED)
            mind.stop(Awakening.Phase.ABANDONED,"session ended");
        demand=null;
        mind=null;
    }
    Hearing hearing=new Hearing();

    private static final String TIME=RebirthBeyondVillagers.ID+"_active_time";
    private final net.minecraft.nbt.CompoundTag time;
    // The old format contained no counter. The first actual tick establishes its epoch.
    private Residents(Villager v,AgentTime restored) {
        body=v;
        journal=OperationGuard.journal(v);
        clock=restored;
        time=new net.minecraft.nbt.CompoundTag();
        time.putInt("schema",1);
        time.putUUID("world",WorldClock.of(v.getServer()).world());
        time.putUUID("body",v.getUUID());
        perception.generation=++serial;
        id=new AgentId(WorldClock.of(v.getServer()).world(),v.getUUID());
        experience=new IndividualMemory(v.getPersistentData(),id,WorldClock.of(v.getServer()).tick().value());
    }

    static Residents enable(Villager v) {
        if (!(v.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || v.getType()!=EntityType.VILLAGER || v.getClass()!=Villager.class
                || !v.isAlive() || v.isRemoved() || !v.isAddedToWorld() || v.isTrading()
                || v.isSleeping() || v.isNoAi() || active.containsKey(v.getUUID()) || active.size()>=512) return null;
        if(!WorldClock.available(v.getServer()) || !OperationGuard.available(v)) return null;
        var world=WorldClock.of(v.getServer());
        var data=v.getPersistentData();
        if(!OperationGuard.validCustody(v,world.world())) return null;
        long activeTime=0;
        if(data.contains(TIME)) {
            var saved=data.getCompound(TIME);
            if(saved.getInt("schema")!=1 || !saved.hasUUID("world") || !saved.hasUUID("body")
                    || !world.world().equals(saved.getUUID("world")) || !v.getUUID().equals(saved.getUUID("body"))
                    || !saved.contains("active",4) || !saved.contains("last",4)
                    || saved.getLong("active")<0 || saved.getLong("active")>saved.getLong("last")
                    || saved.getLong("last")>world.tick().value()) return null;
            activeTime=saved.getLong("active");
        }
        var agent=new Residents(v,new AgentTime(activeTime,world.tick()));
        if(agent.experience.clockConflict()) return null;
        v.getNavigation().stop();
        active.put(v.getUUID(),agent);
        return agent;
    }

    static void release(Villager v) {
        if (v.getPersistentData().getBoolean(GUARD)) {
            v.setNoAi(false);
            v.getPersistentData().remove(GUARD);
        }
    }

    void disable() {
        if(active.get(id.id())!=this) return;
        cancel();
        release(body);
        active.remove(id.id(),this);
        window.remove(this);
    }

    // Suppress only the vanilla AI step. Restore before ordinary saves, including autosaves.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void before(LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel)) return;
        var resident=active.get(v.getUUID());
        if (resident==null || resident.body!=v) return;
        if (!v.isAlive() || v.isNoAi() || v.isTrading()) { resident.disable(); return; }
        v.getPersistentData().putBoolean(GUARD,true);
        v.setNoAi(true);
        resident.ticking=true;
    }

    @SubscribeEvent public static void end(TickEvent.LevelTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel)) return;
        for (var a:active.values()) if (a.ticking && a.body.level()==e.level) release(a.body);
    }

    static ObservationJobs jobs;
    static TickBudget budget=new TickBudget();
    static TickBudget.Limits limits;
    static long lag,serial,lastStart,starved,cancelled;
    static int fastCursor,fastCount;
    private static int recoveryCursor;
    static final long[] overdue=new long[5];
    private boolean yielded;
    long lateChecks,worstDelay,admissions;
    static long deniedQuota,deniedTime,deniedQueue;
    private static double cpu,tps=20;

    private static boolean eligible(Residents a) {
        return a.ticking && a.body.isAlive() && !a.body.isRemoved() && active.get(a.id.id())==a;
    }
    private void fail(RuntimeException ex) {
        disable();
        com.mojang.logging.LogUtils.getLogger().error("Rebirth stopped a debug session",ex);
    }
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void cycle(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        if(jobs!=null) jobs.reapCancelled();
        if(active.isEmpty()) { lastStart=elapsed=lag=backlog=served=0; return; }
        long start=System.nanoTime();
        if(jobs==null) jobs=new ObservationJobs(32,Math.min(2,Math.max(1,Runtime.getRuntime().availableProcessors()-1)));
        var now=WorldClock.of(e.getServer()).tick();
        long tick=now.value();
        var all=List.copyOf(active.values());
        int n=all.size();
        if(lastStart!=0) tps=.9*tps+.1*Math.min(20,1e9/Math.max(1,start-lastStart));
        lastStart=start;
        if(tick%40==0 && java.lang.management.ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.OperatingSystemMXBean os) cpu=os.getProcessCpuLoad();
        var vm=Runtime.getRuntime();
        limits=budget.next(n,e.getServer().getAverageTickTime(),tps,cpu,(vm.totalMemory()-vm.freeMemory())/(double)vm.maxMemory(),
                elapsed,units,jobs.size(),jobs.busy(),jobs.oldest(tick),lag,structuralNs);
        criticalNs=structuralNs=mindNs=units=0;
        lag=backlog=served=fastCount=0;
        // Detect discontinuities before publication, including a queued result after teleport.
        boolean custody=false,permitNeeded=false;
        // Release completed claims across all phases before considering any new one.
        for(var a:all) if(eligible(a)) {
            if(a.journal.delivering()) {
                try { OperationGuard.drain(a,now); }
                catch(RuntimeException failure) { a.fail(failure); continue; }
                if(!eligible(a)) continue;
            }
            custody|=OperationGuard.isolated(a.body);
            permitNeeded|=a.demand!=null && a.demand.waitingForPermit();
            // Recovery precedes execution. Leave room for a planned action
            // before the first attempt, even with no maintenance policy.
            permitNeeded|=a.mind!=null && a.mind.plan!=null && a.mind.current==null;
            var here=a.body.position();
            boolean relocated=a.position!=null && here.distanceToSqr(a.position)>4;
            if(relocated || a.body.isSleeping()!=a.sleeping) {
                a.cancel();
                a.perception.delta.retireInto(a.retired);
                a.perception=new Perception();
                a.perception.generation=++serial;
                if(relocated) a.hearing=new Hearing();
                Observer.resetFrame(a);
            }
            a.sleeping=a.body.isSleeping();
            a.position=here;
            a.clock=a.clock.step(now);
            a.time.putLong("active",a.clock.active());
            a.time.putLong("last",tick);
            a.body.getPersistentData().put(TIME,a.time);
        }
        if(custody) {
            // Freeze the round size so concurrent completions cannot skip an
            // earlier waiter. Rotate only after a real submission.
            int remaining=OperationGuard.recoveryBudget(tick,permitNeeded);
            int begin=recoveryCursor%n;
            for(int i=0;i<n && remaining>0;i++) {
                int index=(begin+i)%n;
                var a=all.get(index);
                if(!eligible(a) || !OperationGuard.isolated(a.body) || a.journal.delivering()) continue;
                try {
                    OperationGuard.considerRecovery(a,now);
                    if(a.journal.delivering()) {
                        remaining--;
                        recoveryCursor=index+1;
                    }
                } catch(RuntimeException failure) { a.fail(failure); }
            }
        }
        long criticalStart=System.nanoTime();
        rotate(all,tick);
        // Leave a fair turn for non-window residents even under pressure.
        int first=fastCursor%n;
        for(var a:List.copyOf(window)) {
            if(System.nanoTime()-start>limits.nanos()/4) break;
            try { a.perception.fast(a,tick,limits.radius()); fastCount++; }
            catch(RuntimeException ex) { a.fail(ex); }
        }
        for(int i=0;i<n && fastCount<limits.critical();i++) {
            if(fastCount>window.size() && System.nanoTime()-start>limits.nanos()*4/10) break;
            int index=(first+i)%n;
            var a=all.get(index);
            if(!eligible(a) || a.perception.criticalAt==tick) continue;
            fastCursor=index+1;
            try {
                a.perception.fast(a,tick,limits.radius());
                fastCount++;
            } catch(RuntimeException ex) { a.fail(ex); }
        }
        criticalNs=System.nanoTime()-criticalStart;
        first=offset%n;
        int submitted=0;
        // A ready stock or route plan still needs a fresh sight before its 20-tick deadline.
        // Spend at most half the structural tickets on these publications. Keep the
        // ordinary cursor independent and visit every physical owner exactly once.
        var readyPlans=new LinkedHashSet<Residents>();
        int reserve=limits.structural()/2;
        if(n>limits.structural()) for(int i=0;i<n && readyPlans.size()<reserve;i++) {
            var a=all.get((first+i)%n);
            if(!eligible(a)) continue;
            ObservationJobs.Job<?> plan=a.mind!=null?a.mind.pending:a.travel!=null?a.travel.pending:null;
            if(plan!=null && plan.finished() && tick<=plan.request.deadline().value()) readyPlans.add(a);
        }
        var urgent=readyPlans.iterator();
        for(int i=-readyPlans.size();i<n;i++) {
            int index=i<0?-1:(first+i)%n;
            var a=i<0?urgent.next():all.get(index);
            if(i>=0 && readyPlans.contains(a)) continue;
            boolean ready=eligible(a);
            a.ticking=false;
            if(!ready) { if(a.position!=null) a.cancel(); continue; }
            var p=a.perception;
            try {
                if(p.busy()) p.poll(a,now,jobs);
                boolean admit=submitted<limits.structural() && (submitted==0 || System.nanoTime()-start<limits.nanos());
                if(a.travel!=null && !a.travel.terminal()) {
                    if(a.mind!=null || a.demand!=null) a.travel.stop("CONFLICT");
                    else {
                        long began=System.nanoTime();
                        if(a.travel.tick(now,admit)) {
                            structuralNs+=System.nanoTime()-began;
                            units++;
                            submitted++;
                            if(index>=0) offset=index+1;
                        }
                        if(a.travel.waiting()) continue;
                    }
                }
                if(a.demand!=null) {
                    long began=System.nanoTime();
                    if(a.demand.evaluate(a,tick,admit)) {
                        structuralNs+=System.nanoTime()-began;
                        units++;
                        submitted++;
                        if(index>=0) offset=index+1;
                        continue;
                    }
                }
                if(a.mind!=null) {
                    // Only work actually admitted can move the round-robin cursor.
                    // Every owner still ticks its current physical action.
                    var mind=a.mind;
                    long began=System.nanoTime();
                    // A full planning cycle can otherwise take every turn of the same
                    // owner. Yield one admission to overdue perception, never two in a row.
                    boolean share=admit && !a.yielded && p.due>0 && tick-p.due>50 &&
                            mind.pending==null && !p.busy() && jobs.size()<32;
                    boolean charged=mind.tick(now,admit && !share);
                    long duration=System.nanoTime()-began;
                    mind.serverNs+=duration;
                    mindNs+=duration;
                    if(charged && admit) {
                        a.yielded=false;
                        structuralNs+=duration;
                        units++;
                        submitted++;
                        if(index>=0) offset=index+1;
                    }
                    if(charged || mind.waitingForInput()) continue;
                }
                if(p.busy() || tick<p.due) continue;
                if(p.due==0) p.due=tick;
                lag=Math.max(lag,tick-p.due);
                long delay=tick-p.due;
                overdue[delay==0?0:delay<=20?1:delay<=50?2:delay<=100?3:4]++;
                a.worstDelay=Math.max(a.worstDelay,delay);
                if(delay>100) { starved++; a.lateChecks++; }
                if(submitted>=limits.structural() || jobs.size()>=32 ||
                        (submitted>0 && System.nanoTime()-start>limits.nanos())) {
                    if(submitted>=limits.structural()) deniedQuota++;
                    else if(jobs.size()>=32) deniedQueue++;
                    else deniedTime++;
                    backlog++; continue;
                }
                if(index>=0) offset=index+1;
                submitted++;
                long began=System.nanoTime();
                if(p.submit(a,tick,limits,jobs)) { served++; a.admissions++; a.yielded=a.mind!=null; } else backlog++;
                structuralNs+=System.nanoTime()-began;
                units++;
            } catch(RuntimeException ex) { a.fail(ex); }
        }
        elapsed=System.nanoTime()-start;
        if(Observer.profile) Observer.sampleCycle(elapsed);
    }

    private void cancel() {
        OperationGuard.cancelDelivery(journal);
        cancelGoal();
        if(jobs!=null && perception.busy()) {
            jobs.cancel(id);
            perception.abandon();
            cancelled++;
        }
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel() instanceof ServerLevel && e.getEntity() instanceof Villager v) release(v);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getLevel() instanceof ServerLevel && e.getEntity() instanceof Villager v) {
            var a=active.get(v.getUUID());
            if (a!=null && a.body==v) a.disable();
            OperationGuard.retire(v);
        }
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent e) {
        reset();
        OperationGuard.checkpoint(e.getServer());
    }
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e) {
        OperationGuard.reset();
        // The exceptional server shutdown path can skip ServerStoppingEvent.
        reset();
    }
    private static void reset() {
        List.copyOf(active.values()).forEach(Residents::disable);
        if(jobs!=null) jobs.close();
        jobs=null;
        budget=new TickBudget();
        window.clear();
        MotorControl.broadcasts=MotorControl.payloadBytes=0;
        rotateAt=studyCursor=units=0;
        criticalNs=structuralNs=mindNs=0;
        fastCursor=fastCount=0;
        recoveryCursor=0;
        lag=starved=cancelled=lastStart=0;
        Arrays.fill(overdue,0);
        deniedQuota=deniedTime=deniedQueue=0;
        tps=20; cpu=0;
        elapsed=0;
        offset=backlog=served=0;
    }
}

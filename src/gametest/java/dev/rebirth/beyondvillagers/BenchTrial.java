package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Motor;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;

/** Dedicated fixed-seed workload. The small GameTest batch has a separate, unpaced profile. */
public final class BenchTrial {
    private static final List<Residents> agents=new ArrayList<>();
    private static final List<Villager> bodies=new ArrayList<>();
    private static final List<ItemEntity> drops=new ArrayList<>();
    private static final BlockPos base=new BlockPos(1590,-60,1590);
    private static final int n=Integer.getInteger("rebirth.population",0);
    private static final int seconds=Integer.getInteger("rebirth.seconds",0);
    private static final boolean paired=Lab.mode.equals("benchOff") || Lab.mode.equals("benchOn");
    private static final boolean field=Set.of("benchBare","benchTrial","benchClass","benchJoint").contains(Lab.mode);
    private static final boolean active=field || paired || Lab.mode.equals("benchActive");
    private static final int travelers=field || paired?Math.min(6,(n+24)/25):0;
    // Rotate physical work areas before a single resident reaches the stock ceiling.
    private static final int cohorts=field && n>=100 && seconds>1200?Math.min(3,(seconds+1199)/1200):1;
    private static final List<Travel> journeys=new ArrayList<>();
    private static String routeStats() {
        return " travel="+journeys.size()+" arrived="+journeys.stream().filter(x->x.phase==Travel.Phase.DONE).count()+
                " assigned="+journeys.stream().filter(x->x.mode==Mode.ON).count()+
                " began="+journeys.stream().filter(x->x.firstMotion>0 && x.trialTicks>0).count()+
                " studies="+journeys.stream().filter(x->x.published).count()+
                " trials="+journeys.stream().mapToInt(x->x.runs.size()).sum()+
                " learningTicks="+journeys.stream().mapToLong(x->x.learningCost).sum()+
                " trialTicks="+journeys.stream().mapToInt(x->x.trialTicks).sum()+
                " returnTicks="+journeys.stream().mapToInt(x->x.returnTicks).sum()+
                " travelElapsed="+journeys.stream().mapToLong(x->x.elapsed).sum()+
                " applyTicks="+journeys.stream().mapToInt(x->x.applicationTicks).sum()+
                " changed="+journeys.stream().filter(x->x.chosenB).count()+
                " maxPlanWait="+journeys.stream().mapToLong(x->x.jobWait).max().orElse(0)+
                " workerNs="+journeys.stream().mapToLong(x->x.workerNs).sum()+
                " travelWait="+journeys.stream().mapToInt(x->x.waitingTicks).sum()+
                " jobs="+journeys.stream().map(x->x.jobCause+":"+x.queueNs+":"+x.workerNs+":"+x.publicationNs+":"+x.readyBlocked+":"+x.rejectedAdmission)
                        .collect(java.util.stream.Collectors.joining(","))+
                " outcomes="+journeys.stream().map(x->x.phase+"-"+x.reason).collect(java.util.stream.Collectors.joining(","));
    }
    private static BenchMeter meter;
    private static BodyAction walk;
    private static int goals,completed,peakQueue,peakBacklog;
    private static long longest,lag,starved,memory0,frames,world0;
    private static long size() {
        try(var paths=Files.walk(Path.of("world"))) {
            return paths.filter(Files::isRegularFile).mapToLong(p->p.toFile().length()).sum();
        } catch(java.io.IOException e) { throw new IllegalStateException(e); }
    }
    private static long memory() {
        long bytes=0;
        for(var a:agents) {
            var tag=a.body.getPersistentData();
            bytes+=tag.getByteArray(a.experience.supply.key).length+tag.getByteArray(a.experience.concepts.key).length;
            for(String key:List.of(IndividualMemory.KEY,IndividualMemory.OBS_KEY,IndividualMemory.CL_KEY,IndividualMemory.ROUTE_KEY))
                bytes+=tag.getByteArray(key).length;
        }
        return bytes;
    }
    private static long cycleNs,criticalNs,planningNs,structuralNs;
    private static final long[] stages=new long[Perception.STAGES.length];
    private static final long[] pressures=new long[4];
    private static long spatialNs,publications,samplingNs;
    private static dev.rebirth.beyondvillagers.foundation.ObservationJobs.Profile profile;
    private static String service() {
        if(profile==null) return "";
        var f=profile;
        long late=0,affected=0,unserved=0;
        var rows=new StringJoiner(",");
        for(var a:agents) {
            late+=a.lateChecks;
            if(a.lateChecks>0) affected++;
            if(a.admissions==0) unserved++;
            rows.add(a.worstDelay+":"+a.lateChecks+":"+a.admissions);
        }
        Lab.require(late==Residents.starved-starved,"late count");
        return " affected="+affected+" unserved="+unserved+" service="+rows+
                " collected="+f.count+" collectedQueueNs="+f.queueNs+" collectedExecutionNs="+f.executionNs+
                " collectedPublicationNs="+f.publicationNs+" stale="+f.stale+" cancelled="+f.cancelled+
                " failed="+f.failed+" rejectedNs="+f.rejectedNs+" samplingNs="+samplingNs;
    }
    private static long[] seen;
    private static long journalBytes() {
        try(var paths=Files.walk(Path.of("world","data"))) {
            return paths.filter(p->p.toString().endsWith(".pending")).mapToLong(p->p.toFile().length()).sum();
        } catch(java.io.IOException e) { throw new IllegalStateException(e); }
    }
    private static String writes() {
        return " guardIntents="+agents.stream().mapToLong(a->a.journal.intents).sum()
                +" guardResults="+agents.stream().mapToLong(a->a.journal.results).sum()
                +" guardIntentNs="+agents.stream().mapToLong(a->a.journal.intentNs).sum()
                +" guardAdmissionNs="+agents.stream().mapToLong(a->a.journal.admissionNs).sum()
                +" guardFinishNs="+agents.stream().mapToLong(a->a.journal.finishNs).sum();
    }
    private static String costs() {
        return " cycleNs="+cycleNs+" criticalNs="+criticalNs+" planningNs="+planningNs+
                " structuralNs="+structuralNs+" pressures="+Arrays.toString(pressures).replace(" ","")+
                " spatialNs="+spatialNs+" publications="+publications+
                " stagesNs="+Arrays.toString(stages).replace(" ","");
    }
    private static void statistics(ServerLevel l) {
        if(agents.isEmpty()) return;
        long now=WorldClock.of(l.getServer()).tick().value();
        peakQueue=Math.max(peakQueue,Residents.jobs.size());
        peakBacklog=Math.max(peakBacklog,Residents.backlog);
        longest=Math.max(longest,Residents.jobs.oldest(now));
        lag=Math.max(lag,Residents.lag);
        cycleNs+=Residents.elapsed;
        criticalNs+=Residents.criticalNs;
        planningNs+=Residents.mindNs;
        structuralNs+=Residents.structuralNs;
        pressures[Residents.limits.pressure()]++;
        for(int iAgent=0;iAgent<agents.size();iAgent++) {
            var p=agents.get(iAgent).perception;
            if(p.criticalAt==now) frames++;
            if(p.published<0 || seen[iAgent]==p.published) continue;
            seen[iAgent]=p.published;
            publications++;
            spatialNs+=p.workerNs;
            for(int i=0;i<stages.length;i++) stages[i]+=p.ns[i];
        }
    }
    private static void spawn(ServerLevel l) {
        for(int x=1585;x<=1662;x++) for(int z=1585;z<=1662;z++)
            if(x==1585 || z==1585 || x==1662 || z==1662)
                for(int y=-60;y<-58;y++) l.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState());
        for(int i=0;i<n;i++) {
            var p=i==0?base:i==1?base.offset(-1,0,3):new BlockPos(1588+(i-2)%25*3,-60,1600+(i-2)/25*3);
            if(paired || field) p=i<travelers?base.offset(i*12,0,0):
                    new BlockPos(1588+(i-travelers)%25*3,-60,1600+(i-travelers)/25*3);
            if(cohorts>1) {
                int background=i-cohorts*travelers;
                p=background<0?base.offset((i%travelers)*12,0,(i/travelers)*9):
                        new BlockPos(1588+background%25*3,-60,1617+background/25*2);
            }
            var v=BoundaryTests.spawn(l,p);
            bodies.add(v);
            if(active) {
                var a=Residents.enable(v);
                Lab.require(a!=null,"missing agent");
                if(field) {
                    a.experience.experimental=Lab.mode.equals("benchJoint") || Lab.mode.equals("benchTrial")?Mode.ON:Mode.OFF;
                    a.experience.concept=Lab.mode.equals("benchJoint") || Lab.mode.equals("benchClass")?Mode.ON:Mode.OFF;
                } else if(paired) a.experience.experimental=Lab.mode.equals("benchOn")?Mode.ON:Mode.OFF;
                else a.experience.observation(Mode.ON);
                agents.add(a);
            }
        }
    }
    private static void work(ServerLevel l,int step) {
        if(paired && step==1) for(int i=0;i<travelers;i++) {
            var a=agents.get(i);
            var p=a.body.blockPosition();
            a.travel=new Travel(a,new BodyAction.Area(l,p,10,()->true),VoxelSensor.cell(p.offset(3,0,4)));
            journeys.add(a.travel);
        }
        if(field) {
            int current=(int)Math.min(cohorts-1,meter.elapsed()/1_200_000_000_000L);
            for(int group=0;group<=current;group++)
                FieldBench.work(agents.subList(travelers*group,travelers*(group+1)),step,group==current);
        }
        if(!field && !paired && agents.size()>=2) {
            var actor=agents.get(1);
            if(step%45==20 && walk==null) walk=new BodyAction(actor,AwakeTests.zone(actor),
                    new Step(Definition.MOVE_TO,VoxelSensor.cell(base.offset(step%90==20?2:-1,0,3)),null,false,
                            new Motor.Leg(3,null)),null);
            if(walk!=null) {
                var result=walk.tick(step);
                Lab.require(result==State.EXECUTING || result==State.COMPLETED,"walk "+result);
                if(result==State.COMPLETED) walk=null;
            }
        }
        for(int i=field || paired?travelers*cohorts:n==1?0:2;i<agents.size();i+=10) {
            var a=agents.get(i);
            if(a.mind!=null && a.mind.phase==Awakening.Phase.COMPLETED) {
                completed++;
                a.mind=null;
            }
            if(step%1200!=10 || a.mind!=null) continue;
            var v=a.body;
            int stock=v.getInventory().countItem(Items.DIRT);
            if(stock>=64) continue;
            var it=new ItemEntity(l,v.getX(),v.getY()+.03,v.getZ()+(field && step/1200%2==1?-1:1),new ItemStack(Items.DIRT));
            it.setDeltaMovement(0,0,0);
            Lab.require(l.addFreshEntity(it),"supply");
            drops.add(it);
            a.mind=new Awakening(a,AwakeTests.zone(a),AwakeTests.DIRT,stock+1);
            goals++;
        }
    }
    static void tick(ServerLevel l,int tick) {
        var server=l.getServer();
        if(tick==1) {
            Lab.require(Set.of(1,10,50,100,250,500).contains(n) && seconds>=5 && seconds<=3600,"profile");
            l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
            for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        }
        if(tick==60) spawn(l);
        if(tick<120) return;
        if(tick==120) {
            server.saveEverything(true,true,true);
            world0=size();
            memory0=memory();
            starved=Residents.starved;
            if(active) {
                profile=Residents.jobs.beginProfile();
                for(var a:agents) a.lateChecks=a.worstDelay=a.admissions=0;
            }
            Arrays.fill(Residents.overdue,0);
            Residents.deniedQuota=Residents.deniedTime=Residents.deniedQueue=0;
            seen=agents.stream().mapToLong(a->a.perception.published).toArray();
            meter=new BenchMeter();
            return;
        }
        // Sample only completed, post-flush server ticks.
        if(tick>121) meter.add(Lab.previousTick);
        if(active) {
            long samplingStart=System.nanoTime();
            statistics(l);
            samplingNs+=System.nanoTime()-samplingStart;
            work(l,tick-120);
        }
        if(field && seconds>=600 && (tick-120)%1200==0) {
            System.out.println("PROGRESS elapsed_ns="+meter.elapsed()+" step="+(tick-120)+
                    " heap="+(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())+
                    " backlog="+Residents.backlog+" lag="+Residents.lag+" queue="+Residents.jobs.size()+
                    " starved="+(Residents.starved-starved)+" goals="+goals+" completed="+completed+
                    " memory="+memory()+" journal="+journalBytes()+" affected="+agents.stream().filter(a->a.lateChecks>0).count()+
                    " unfinished="+agents.stream().filter(a->a.mind!=null).count()+
                    " simultaneous="+agents.stream().filter(a->a.mind!=null && a.mind.supply.study!=null &&
                            !a.mind.supply.closed).count()+
                    " pending="+agents.stream().filter(a->!a.journal.idle()).count()+FieldBench.summary(agents,WorldClock.of(server).tick().value()));
        }
        if(meter.elapsed()<seconds*1_000_000_000L) return;
        meter.print(field || paired?Lab.mode.substring(5).toLowerCase(Locale.ROOT):active?"active":"idle");
        Lab.require(bodies.size()==n && bodies.stream().allMatch(Villager::isAlive)
                && Residents.active.size()==agents.size(),"population changed");
        int stock=bodies.stream().mapToInt(v->v.getInventory().countItem(Items.DIRT)).sum();
        int loose=drops.stream().filter(ItemEntity::isAlive).mapToInt(it->it.getItem().getCount()).sum();
        int solid=0;
        if(field) {
            loose=l.getEntitiesOfClass(ItemEntity.class,new net.minecraft.world.phys.AABB(1584,-64,1584,1664,-50,1664)).stream()
                    .filter(it->it.getItem().is(Items.DIRT)).mapToInt(it->it.getItem().getCount()).sum();
            solid=(int)FieldBench.sites.stream().filter(p->l.getBlockState(p).is(Blocks.DIRT)).count();
        }
        var now=WorldClock.of(server).tick().value();
        long flush=System.nanoTime();
        server.saveEverything(true,true,true);
        flush=System.nanoTime()-flush;
        System.out.println("QUALITY cohorts="+cohorts+" n="+n+" active="+agents.size()+" goals="+goals+" completed="+completed+
                " stock="+stock+" loose="+loose+" solid="+solid+" balance="+(stock+loose+solid-goals-2*FieldBench.assigned)+" queue="+peakQueue+
                " backlog="+peakBacklog+" maxJobWait="+longest+" starvedAgentTicks="+(Residents.starved-starved)+
                " lag="+lag+" frames="+frames+" episodes="+agents.stream().mapToLong(a->a.experience.observed().total()).sum()+
                " applicable="+agents.stream().filter(a->a.experience.observationEstimate(now).basis()==Basis.OBSERVED).count()+
                " memory_start="+memory0+" memory_end="+memory()+" world_start="+world0+" world_end="+size()+(paired?routeStats():"")+
                " flushNs="+flush+" journalBytes="+journalBytes()+costs()+service()+writes()+
                " waits="+Arrays.toString(Residents.overdue).replace(" ","")+" quotaDenied="+Residents.deniedQuota+
                " timeDenied="+Residents.deniedTime+" queueDenied="+Residents.deniedQueue+
                (field?FieldBench.summary(agents,now):""));
        Lab.finish(l,"bench "+n);
    }
}

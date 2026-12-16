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
    private static final boolean active=Lab.mode.equals("benchActive");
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
            for(String key:List.of(IndividualMemory.KEY,IndividualMemory.OBS_KEY,IndividualMemory.CL_KEY))
                bytes+=tag.getByteArray(key).length;
        }
        return bytes;
    }
    private static void statistics(ServerLevel l) {
        if(agents.isEmpty()) return;
        long now=WorldClock.of(l.getServer()).tick().value();
        peakQueue=Math.max(peakQueue,Residents.jobs.size());
        peakBacklog=Math.max(peakBacklog,Residents.backlog);
        longest=Math.max(longest,Residents.jobs.oldest(now));
        lag=Math.max(lag,Residents.lag);
        for(var a:agents) if(a.perception.criticalAt==now) frames++;
    }
    private static void spawn(ServerLevel l) {
        for(int x=1585;x<=1662;x++) for(int z=1585;z<=1662;z++)
            if(x==1585 || z==1585 || x==1662 || z==1662)
                for(int y=-60;y<-58;y++) l.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState());
        for(int i=0;i<n;i++) {
            var p=i==0?base:i==1?base.offset(-1,0,3):new BlockPos(1588+(i-2)%25*3,-60,1600+(i-2)/25*3);
            var v=BoundaryTests.spawn(l,p);
            bodies.add(v);
            if(active) {
                var a=Residents.enable(v);
                Lab.require(a!=null,"missing agent");
                a.experience.observation(Mode.ON);
                agents.add(a);
            }
        }
    }
    private static void work(ServerLevel l,int step) {
        if(agents.size()>=2) {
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
        for(int i=n==1?0:2;i<agents.size();i+=10) {
            var a=agents.get(i);
            if(a.mind!=null && a.mind.phase==Awakening.Phase.COMPLETED) {
                completed++;
                a.mind=null;
            }
            if(step%1200!=10 || a.mind!=null) continue;
            var v=a.body;
            int stock=v.getInventory().countItem(Items.DIRT);
            if(stock>=64) continue;
            var it=new ItemEntity(l,v.getX(),v.getY()+.03,v.getZ()+1,new ItemStack(Items.DIRT));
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
            meter=new BenchMeter();
            return;
        }
        // Sample only completed, post-flush server ticks.
        if(tick>121) meter.add(Lab.previousTick);
        if(active) { statistics(l); work(l,tick-120); }
        if(meter.elapsed()<seconds*1_000_000_000L) return;
        meter.print(active?"active":"idle");
        Lab.require(bodies.size()==n && bodies.stream().allMatch(Villager::isAlive)
                && Residents.active.size()==agents.size(),"population changed");
        int stock=bodies.stream().mapToInt(v->v.getInventory().countItem(Items.DIRT)).sum();
        int loose=drops.stream().filter(ItemEntity::isAlive).mapToInt(it->it.getItem().getCount()).sum();
        var now=WorldClock.of(server).tick().value();
        server.saveEverything(true,true,true);
        System.out.println("QUALITY n="+n+" active="+agents.size()+" goals="+goals+" completed="+completed+
                " stock="+stock+" loose="+loose+" balance="+(stock+loose-goals)+" queue="+peakQueue+
                " backlog="+peakBacklog+" maxJobWait="+longest+" starvedAgentTicks="+(Residents.starved-starved)+
                " lag="+lag+" frames="+frames+" episodes="+agents.stream().mapToLong(a->a.experience.observed().total()).sum()+
                " applicable="+agents.stream().filter(a->a.experience.observationEstimate(now).basis()==Basis.OBSERVED).count()+
                " memory_start="+memory0+" memory_end="+memory()+" world_start="+world0+" world_end="+size());
        Lab.finish(l,"bench "+n);
    }
}

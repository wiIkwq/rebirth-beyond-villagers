package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Motor;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;

/** Matched dedicated trials. Only the test fixture knows the roles or supplies goals. */
final class ScheduleTrial {
    static final int LENGTH=Lab.mode.contains("Probe")?400:4000, PAIRS=8;
    static final boolean priority=Lab.mode.startsWith("need");
    static final int n=Lab.mode.endsWith("64")?64:100;
    static final List<Residents> agents=new ArrayList<>();
    static final BodyAction[] moves=new BodyAction[PAIRS];
    static final int[] signal=new int[n],first=new int[n],last=new int[n],visits=new int[n],
            longest=new int[n],miss=new int[n],outside=new int[n],applicable=new int[n],learned=new int[n];
    static final long[] whole=new long[LENGTH],cycle=new long[LENGTH],fast=new long[LENGTH];
    static int step,cursor,urgent,requests,assigned,completed,hot,selected;
    static long start,cpu,selectionNs,signalNs;

    @SuppressWarnings("unchecked")
    static Set<Residents> window() { return (Set<Residents>)WindowTrial.field("window"); }

    // Replace only the selected membership before Residents.cycle. No sensor, time or admission changes.
    static void before() {
        if(!priority || step%80!=1) return;
        var window=window();
        long begin=System.nanoTime();
        window.clear();
        for(int i=0;i<n && window.size()<2;i++) {
            int j=urgent;
            urgent=(urgent+1)%n;
            if(signal[j]>0 && step-signal[j]<=80) window.add(agents.get(j));
        }
        selected+=window.size();
        while(window.size()<4) {
            window.add(agents.get(cursor));
            cursor=(cursor+1)%n;
        }
        selectionNs+=System.nanoTime()-begin;
        try {
            var f=Residents.class.getDeclaredField("rotateAt");
            f.setAccessible(true);
            f.setLong(null,Long.MAX_VALUE);
        } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    static BlockPos base(int pair) { return new BlockPos(1590+18*(pair%4),-60,1590+14*(pair/4)); }

    static void tick(ServerLevel l,int tick) {
        if(tick==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(tick<60) return;
        if(step==0) {
            for(int i=0;i<n;i++) {
                BlockPos pos=i<PAIRS*2?base(i/2).offset(-i%2,0,i%2*3):
                        new BlockPos(1588+i%14*4,-60,1622+i/14*4);
                var a=Residents.enable(BoundaryTests.spawn(l,pos));
                Lab.require(a!=null,"activation");
                a.experience.observation(Mode.ON);
                agents.add(a);
            }
            step=1;
            cpu=LoadTrial.cpu.getProcessCpuTime();
            start=System.nanoTime();
            return;
        }
        whole[step-1]=System.nanoTime()-Lab.tickStart;
        cycle[step-1]=Residents.elapsed;
        fast[step-1]=Residents.criticalNs;
        if(Residents.limits.pressure()==3) hot++;
        long now=WorldClock.of(l.getServer()).tick().value();
        var w=window();
        Lab.require(w.size()==4 && Residents.active.size()==n,"membership");
        if(step%80==1) System.out.println("LAB_WINDOW "+Lab.mode+" "+step+" "+w.stream().map(agents::indexOf).toList());
        for(int i=0;i<n;i++) {
            var a=agents.get(i);
            var p=a.perception;
            boolean frame=p.criticalAt==now;
            if(w.contains(a)) {
                if(step%80==1) {
                    visits[i]++;
                    if(first[i]==0) first[i]=step;
                    longest[i]=Math.max(longest[i],step-last[i]-1);
                }
                last[i]=step;
                if(!frame) miss[i]++;
            } else if(frame) outside[i]++;
            if(priority && frame) {
                long begin=System.nanoTime();
                if(a.experience.observationEstimate(now).basis()==Basis.OBSERVED) signal[i]=0;
                else if(p.attention.study(p.tracks.recent(),now,p.critical.pose()).filter(t->t.moved()).isPresent())
                    signal[i]=step;
                signalNs+=System.nanoTime()-begin;
            }
            if(a.experience.snapshot(now,Context.FLAT_EMPTY).basis()==Basis.OBSERVED) {
                if(learned[i]==0) learned[i]=step;
                applicable[i]++;
            }
        }
        workload(l);
        if(step==LENGTH || LENGTH==400 && step%40==0) {
            var reasons=new TreeMap<String,Integer>();
            for(int i=PAIRS*2;i<n;i+=2) {
                var m=agents.get(i).mind;
                if(m==null) continue;
                String key=m.phase+"/"+m.reason+"/actions="+m.actions+"/stale="+m.stale
                        +"/sources="+(m.sight==null?"?":m.sight.scene().sources().size());
                reasons.merge(key,1,Integer::sum);
            }
            System.out.println("LAB_GOALS "+Lab.mode+" "+step+" offered="+requests+" assigned="+assigned+
                    " completed="+completed+" pending="+reasons);
        }
        if(step==LENGTH) report(l,now);
        else step++;
    }

    static void workload(ServerLevel l) {
        for(int i=0;i<PAIRS;i++) {
            var a=agents.get(2*i+1);
            if(step%45==20) {
                Lab.require(moves[i]==null,"unfinished walk");
                var target=base(i).offset(step%90==20?2:-1,0,3);
                moves[i]=new BodyAction(a,AwakeTests.zone(a),new Step(Definition.MOVE_TO,
                        VoxelSensor.cell(target),null,false,new Motor.Leg(3,null)),null);
            }
            if(moves[i]!=null) {
                var state=moves[i].tick(step);
                Lab.require(state==State.EXECUTING || state==State.COMPLETED,"movement "+state);
                if(state==State.COMPLETED) moves[i]=null;
            }
        }
        for(int i=PAIRS*2;i<n;i+=2) {
            var a=agents.get(i);
            if(a.mind!=null && a.mind.phase==Awakening.Phase.COMPLETED) {
                Lab.require(a.mind.count()==a.mind.goal.desired().minimum().value(),"stock");
                completed++;
                a.mind=null;
            }
            if(step%400!=30) continue;
            requests++;
            if(a.mind!=null) continue;
            assigned++;
            var v=a.body;
            var item=new ItemEntity(l,v.getX(),v.getY()+.1,v.getZ()+1,new ItemStack(Items.DIRT));
            item.setDeltaMovement(0,0,0);
            Lab.require(l.addFreshEntity(item),"supply");
            a.mind=new Awakening(a,AwakeTests.zone(a),AwakeTests.DIRT,step/400+1);
        }
    }
    static void report(ServerLevel l,long now) {
        long duration=System.nanoTime()-start,used=LoadTrial.cpu.getProcessCpuTime()-cpu;
        System.out.println("LAB_COST "+Lab.mode+" durationNs="+duration+" cpuNs="+used+" signalNs="+signalNs
                +" selectionNs="+selectionNs+" priority="+selected+" hot="+hot+" completed="+completed+" requests="+requests);
        for(var series:List.of(whole,cycle,fast)) {
            Arrays.sort(series);
            System.out.println("LAB_NS "+Lab.mode+" "+(series==whole?"tick":series==cycle?"cycle":"fast")+" "
                    +series[LENGTH*95/100-1]+" "+series[LENGTH*99/100-1]+" "+Arrays.stream(series).sum());
        }
        for(int i=0;i<n;i++) {
            var a=agents.get(i);
            System.out.println("LAB_AGENT "+Lab.mode+" "+i+" "+first[i]+" "+visits[i]+" "
                    +Math.max(longest[i],step-last[i])+" "+miss[i]+" "+outside[i]+" "+a.experience.observed().total()
                    +" "+learned[i]+" "+applicable[i]+" "+a.experience.snapshot(now,Context.FLAT_EMPTY).basis());
        }
        Lab.finish(l,Lab.mode+" "+step);
    }
}

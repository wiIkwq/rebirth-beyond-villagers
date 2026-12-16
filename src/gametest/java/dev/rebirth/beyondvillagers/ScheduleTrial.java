package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Motor;
import dev.rebirth.beyondvillagers.awake.Planning;
import net.minecraft.world.level.block.Blocks;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;

/** Matched dedicated trials. Only the test fixture knows the roles or supplies goals. */
final class ScheduleTrial {
    static final boolean hybrid=Lab.mode.startsWith("hybrid"), compare=hybrid || Lab.mode.startsWith("fair");
    static final int LENGTH=compare?(Lab.mode.endsWith("64")?1600:2400):Lab.mode.contains("Probe")?400:4000, PAIRS=8;
    static final boolean priority=hybrid || Lab.mode.startsWith("need");
    static final int n=Lab.mode.endsWith("64")?64:100;
    static final List<Residents> agents=new ArrayList<>();
    static final BodyAction[] moves=new BodyAction[PAIRS];
    static final int[] signal=new int[n],first=new int[n],last=new int[n],visits=new int[n],
            longest=new int[n],miss=new int[n],outside=new int[n],applicable=new int[n],learned=new int[n];
    static final long[] whole=new long[LENGTH],cycle=new long[LENGTH],fast=new long[LENGTH];
    static final int[] issued=new int[n],servedAt=new int[n],lastMiss=new int[n];
    static int degraded,overdue,peakWait;
    static int step,cursor,urgent,requests,assigned,completed,hot,selected;
    static long start,cpu,selectionNs,signalNs;

    @SuppressWarnings("unchecked")
    static Set<Residents> window() { return (Set<Residents>)WindowTrial.field("window"); }

    // Replace only the selected membership before Residents.cycle. No sensor, time or admission changes.
    static void before() {
        if(!priority || step>LENGTH || step%80!=1) return;
        var window=window();
        long begin=System.nanoTime();
        window.clear();
        if(hybrid) select(window);
        else for(int i=0;i<n && window.size()<2;i++) {
            int j=urgent;
            urgent=(urgent+1)%n;
            if(signal[j]>0 && step-signal[j]<=80) window.add(agents.get(j));
        }
        selected+=window.size();
        var request=hybrid && !window.isEmpty()?window.iterator().next():null;
        while(window.size()<4) {
            window.add(agents.get(cursor));
            cursor=(cursor+1)%n;
        }
        if(request!=null) { window.remove(request); window.add(request); }
        selectionNs+=System.nanoTime()-begin;
        try {
            var f=Residents.class.getDeclaredField("rotateAt");
            f.setAccessible(true);
            f.setLong(null,Long.MAX_VALUE);
        } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    // One optional slot. Three FIFO seats are always served first. A near-starved
    // general queue or pressure removes the extra request, never the fair service.
    static void select(Set<Residents> w) {
        int best=-1,score=-1,ageLimit=(n+3)/4*80;
        boolean degrade=step>1 && Residents.limits.pressure()>=2;
        for(int i=0;i<n;i++) {
            int age=step-last[i]-1;
            peakWait=Math.max(peakWait,age);
            if(age>=ageLimit) { overdue++; degrade=true; }
            if(issued[i]==0 || step-signal[i]>80 || step-issued[i]>320 || step-servedAt[i]<=80) continue;
            int cost=80+Math.min(80,lastMiss[i]);
            int rank=step-issued[i]+80-(step-signal[i])-cost/2;
            if(rank>score) { score=rank; best=i; }
        }
        if(degrade) degraded++;
        if(!degrade && best>=0) {
            w.add(agents.get(best));
            issued[best]=0;
            servedAt[best]=step;
        }
        Arrays.fill(lastMiss,0);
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
        if(step>LENGTH) { transfer(l); step++; return; }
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
                if(!frame) { miss[i]++; lastMiss[i]++; }
            } else if(frame) outside[i]++;
            if(priority && frame) {
                long begin=System.nanoTime();
                if(a.experience.observationEstimate(now).basis()==Basis.OBSERVED) signal[i]=0;
                else if(p.attention.study(p.tracks.recent(),now,p.critical.pose()).filter(t->t.moved()).isPresent())
                    signal[i]=step;
                if(hybrid) {
                    if(signal[i]==0 || step-signal[i]>80 || step-issued[i]>320) issued[i]=0;
                    if(signal[i]==step && issued[i]==0) issued[i]=step;
                }
                signalNs+=System.nanoTime()-begin;
            }
            if(a.experience.snapshot(now,Context.FLAT_EMPTY).basis()==Basis.OBSERVED) {
                if(learned[i]==0) learned[i]=step;
                applicable[i]++;
            }
        }
        workload(l);
        if(step==LENGTH || step%400==0 || step<=400 && step%40==0) {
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
        step++;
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
        if(!compare && !Lab.mode.equals("need64")) Lab.finish(l,Lab.mode+" "+step);
        else System.out.println("LAB_AGE "+Lab.mode+" peak="+peakWait+" overdue="+overdue+" degraded="+degraded);
    }

    static final int[] finish=new int[PAIRS];
    static final String[] prior=new String[PAIRS],actual=new String[PAIRS];
    private static String source(Planning.Plan p) {
        return p.source()==null?"NONE":p.source().form().kind().name();
    }
    // A physical follow-up, separate from timing. Same-view ablation cannot affect the resident.
    private static void transfer(ServerLevel l) {
        int t=step-LENGTH;
        for(int i=0;i<PAIRS;i++) {
            var a=agents.get(i*2);
            var p=base(i);
            if(t==1) {
                a.experience.observation(Mode.FROZEN);
                if(Lab.mode.equals("need64")) {
                    // After the historical stopping point. Paired contact control, same world and goal.
                    boolean before=a.body.onGround();
                    if(i%2==1) a.body.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(0,-.01,0));
                    System.out.println("LAB_CONTACT "+Lab.mode+" "+i+" "+before+" "+a.body.onGround()+" "+BodyAction.startContext(a.body));
                }
                l.setBlockAndUpdate(p.east(),Blocks.DIRT.defaultBlockState());
                var drop=new ItemEntity(l,p.getX()+.5,p.getY()+.03,p.getZ()-1.5,new ItemStack(Items.DIRT));
                drop.setDeltaMovement(0,0,0);
                Lab.require(l.addFreshEntity(drop),"test source");
                a.mind=new Awakening(a,AwakeTests.zone(a),AwakeTests.DIRT,1);
            }
            var m=a.mind;
            if(actual[i]==null && m.planNumber==1 && m.plan!=null && m.sight!=null) {
                var s=m.sight;
                var rules=RebirthBeyondVillagers.FKB.active(l.getServer()).harvest();
                var own=a.experience.ownEstimate(s.view().observedAt().value(),BodyAction.startContext(a.body));
                prior[i]=source(Planning.solve(s.view(),new Planning.Input(m.goal,s.scene(),rules,Set.of(),Set.of(),512,null,own)));
                actual[i]=source(m.plan);
                System.out.println("LAB_PRICE "+Lab.mode+" "+i+" "+m.planWalk.basis()+" "+m.plan.walkTicks()
                        +" alternatives="+m.plan.alternatives()+" sources="+s.scene().sources().size()+" cost="+m.plan.cost());
            }
            if(m.phase==Awakening.Phase.COMPLETED && finish[i]==0) finish[i]=t-1;
            if(t==201) {
                int block=l.getBlockState(p.east()).is(Blocks.DIRT)?1:0;
                int loose=l.getEntitiesOfClass(ItemEntity.class,new net.minecraft.world.phys.AABB(p).inflate(4))
                        .stream().filter(it->it.getItem().is(Items.DIRT)).mapToInt(it->it.getItem().getCount()).sum();
                System.out.println("LAB_USE "+Lab.mode+" "+i+" "+prior[i]+" "+actual[i]+" "+finish[i]+" "+m.count()+" "+block+" "+loose);
                Lab.require(m.count()+block+loose==2 && (finish[i]==0 || m.count()==1),"transfer balance");
            }
        }
        if(t==201) Lab.finish(l,Lab.mode+" "+LENGTH);
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;

/** Mixed physical/OL load. Consecutive samples measure opportunity, not learning success. */
final class StabilizationTrial {
    static final int[] sizes={1,10,50,64,100,128,250,500,64};
    static final List<Residents> agents=new ArrayList<>();
    static final int[] streak=new int[500],best=new int[500];
    static long[] ms,cycle;
    static int stage,step,peak,age;
    static long start,cpu,gc,packets,bytes,sensor,brain;
    static void tick(ServerLevel l,int tick) {
        if(tick==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(tick<60) return;
        int n=sizes[stage],duration=stage==sizes.length-1?1200:160;
        if(step==0) {
            for(var a:agents) { a.disable(); a.body.discard(); }
            agents.clear();
            l.getEntitiesOfClass(ItemEntity.class,new AABB(1584,-64,1584,1664,-54,1664)).forEach(ItemEntity::discard);
            for(int i=0;i<n;i++) {
                var p=new BlockPos(1587+i%23*3,-60,1587+i/23*3);
                var a=Residents.enable(BoundaryTests.spawn(l,p));
                Lab.require(a!=null,"activation");
                a.experience.observation(Mode.ON);
                agents.add(a);
            }
        }
        if(step==30) {
            ms=new long[duration];
            cycle=new long[duration];
            age=peak=0;
            sensor=brain=0;
            Arrays.fill(streak,0);
            Arrays.fill(best,0);
            for(int i=0;i<n;i+=2) {
                var a=agents.get(i);
                var v=a.body;
                var item=new ItemEntity(l,v.getX(),v.getY()+.1,v.getZ()+1,new ItemStack(Items.DIRT));
                item.setDeltaMovement(0,0,0);
                Lab.require(l.addFreshEntity(item),"supply");
                a.mind=new Awakening(a,AwakeTests.zone(a),AwakeTests.DIRT,1);
            }
            start=System.nanoTime();
            cpu=LoadTrial.cpu.getProcessCpuTime();
            gc=LoadTrial.collections();
            packets=MotorControl.broadcasts;
            bytes=MotorControl.payloadBytes;
        }
        if(step>30) {
            long now=WorldClock.of(l.getServer()).tick().value();
            peak=Math.max(peak,Residents.jobs.size());
            age=Math.max(age,(int)Residents.jobs.oldest(now));
            ms[step-31]=l.getServer().tickTimes[(tick-1)%100];
            cycle[step-31]=Residents.elapsed;
            sensor+=Residents.criticalNs;
            brain+=Residents.mindNs;
            for(int i=0;i<n;i++) {
                streak[i]=agents.get(i).perception.criticalAt==now?streak[i]+1:0;
                best[i]=Math.max(best[i],streak[i]);
            }
        }
        if(++step<=duration+30) return;
        step=0;
        long elapsed=System.nanoTime()-start;
        Arrays.sort(ms);
        Arrays.sort(cycle);
        var goals=agents.stream().map(a->a.mind).filter(Objects::nonNull).toList();
        long done=goals.stream().filter(m->m.phase==Awakening.Phase.COMPLETED && m.count()==1).count();
        var vm=Runtime.getRuntime();
        System.out.println("LOAD041,"+n+","+duration+","+(duration*1e9/elapsed)+","+
                (LoadTrial.cpu.getProcessCpuTime()-cpu)/(double)elapsed+","+(vm.totalMemory()-vm.freeMemory())+","+
                (LoadTrial.collections()-gc)+","+ms[(duration*95-1)/100]+","+ms[(duration*99-1)/100]+","+
                cycle[(duration*95-1)/100]+","+cycle[(duration*99-1)/100]+","+peak+","+age+","+done+","+goals.size()+","+
                Arrays.stream(best).filter(i->i>=48).count()+","+sensor+","+brain+","+
                goals.stream().mapToLong(m->m.workerNs).sum()+","+goals.stream().mapToLong(m->m.queueTicks).sum()+","+
                (MotorControl.broadcasts-packets)+","+(MotorControl.payloadBytes-bytes));
        if(++stage==sizes.length) Lab.finish(l,"mixed windows");
    }
}

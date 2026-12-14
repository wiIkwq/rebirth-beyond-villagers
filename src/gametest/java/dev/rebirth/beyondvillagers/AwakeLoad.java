package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;

final class AwakeLoad {
    static final int[] sizes={0,1,10,50,100};
    static int stage,round,step,peak,age,gap;
    static long start,cpu,gc,cancels,stale;
    static final List<Residents> all=new ArrayList<>();
    static final long[] ms=new long[200],total=new long[200];
    static final Map<Residents,Integer> done=new IdentityHashMap<>();
    static int size() { return stage==0?0:sizes[(stage-1)%4+1]; }
    static void tick(ServerLevel l,int t) {
        if(t==1) {
            for(int x=99;x<=102;x++) for(int z=99;z<=102;z++) l.setChunkForced(x,z,true);
            System.out.println("LAB_PID "+ProcessHandle.current().pid());
        }
        if(t<50) return;
        boolean full=stage>4;
        if(step==0) {
            for(var a:all) { a.disable(); a.body.discard(); }
            l.getEntitiesOfClass(ItemEntity.class,new AABB(1584,-64,1584,1632,-54,1632)).forEach(ItemEntity::discard);
            all.clear();
            done.clear();
            for(int i=0;i<size();i++) {
                var p=new BlockPos(1586+i%10*5,-60,1586+i/10*5);
                l.setBlockAndUpdate(p.south(2),Blocks.OAK_LOG.defaultBlockState());
                var a=Residents.enable(BoundaryTests.spawn(l,p));
                Lab.require(a!=null,"activate");
                all.add(a);
            }
        }
        if(step==40) {
            start=System.nanoTime();
            cpu=LoadTrial.cpu.getProcessCpuTime();
            gc=LoadTrial.collections();
            peak=age=gap=0;
            cancels=Residents.cancelled;
            stale=all.stream().mapToLong(a->a.perception.stale).sum();
            if(full) for(var a:all) a.mind=new Awakening(a,new BodyAction.Area(l,a.body.blockPosition(),3,()->true),AwakeTests.LOG,1);
        }
        if(step>40) {
            total[step-41]=System.nanoTime()-Lab.tickStart;
            ms[step-41]=l.getServer().tickTimes[(t-1)%100];
            if(!all.isEmpty()) {
                peak=Math.max(peak,Residents.jobs.size());
                age=Math.max(age,(int)Residents.jobs.oldest(WorldClock.of(l.getServer()).tick().value()));
                for(var a:all) {
                    gap=Math.max(gap,(int)a.perception.criticalGap);
                    if(full && a.mind.phase==Awakening.Phase.COMPLETED) done.putIfAbsent(a,step-40);
                }
            }
        }
        if(++step<=240) return;
        if(full) for(var a:all) if(!done.containsKey(a))
            System.out.println("MISS,"+round+","+size()+","+a.mind.phase+","+a.mind.reason+","+a.mind.attempts);
        long elapsed=System.nanoTime()-start;
        Arrays.sort(ms);
        Arrays.sort(total);
        var vm=Runtime.getRuntime();
        long invalid=all.stream().mapToLong(a->a.perception.stale).sum()-stale;
        long routeNs=0,nodes=0,paths=0,worker=0,actions=0,items=0,plans=0,failures=0;
        for(var a:all) if(full) {
            var m=a.mind;
            invalid+=m.stale;
            nodes+=m.nodes;
            paths+=m.paths;
            worker+=m.workerNs;
            routeNs+=m.routeNs;
            actions+=m.actions;
            items+=m.count();
            plans+=m.attempts;
            failures+=m.failures;
        }
        System.out.printf(Locale.ROOT,"AWAKE,%d,%s,%d,%.3f,%.3f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
                round+1,stage==0?"idle":full?"full":"rpe",size(),2e11/elapsed,(LoadTrial.cpu.getProcessCpuTime()-cpu)/(double)elapsed,
                vm.totalMemory()-vm.freeMemory(),LoadTrial.collections()-gc,ms[99],ms[189],ms[197],ms[199],peak,age,gap,
                Residents.cancelled-cancels,invalid,nodes,paths,worker,actions,items,plans,failures,done.size(),
                done.values().stream().mapToInt(Integer::intValue).max().orElse(0),routeNs,total[99],total[189],total[197],total[199]);
        step=0;
        if(++stage>8) {
            stage=0;
            if(++round==2) Lab.finish(l,"Awakening trials");
        }
    }
}

package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Lab-only ground truth. Never passes fixture measurements to an agent. */
final class ReliabilityTrial {
    static final int[] sizes={1,10,50,100};
    static final List<Residents> agents=new ArrayList<>();
    static final Map<Residents,Integer> completed=new IdentityHashMap<>();
    static final Map<BlockPos,ItemEntity> drops=new HashMap<>();
    static int stage,step,peak,oldest;
    static long start;
    static void spawned(ItemEntity item) {
        if(item.getItem().is(Items.OAK_LOG)) drops.put(item.blockPosition(),item);
    }
    static void tick(ServerLevel l,int t) {
        if(t==1) for(int x=99;x<=102;x++) for(int z=99;z<=102;z++) l.setChunkForced(x,z,true);
        if(t<50) return;
        int n=sizes[stage%4],radius=stage<4?3:6;
        if(step==0) {
            for(var a:agents) { a.disable(); a.body.discard(); }
            l.getEntitiesOfClass(ItemEntity.class,new AABB(1584,-64,1584,1638,-54,1638)).forEach(ItemEntity::discard);
            agents.clear();
            completed.clear();
            drops.clear();
            for(int i=0;i<100;i++) {
                var p=new BlockPos(1586+i%10*5,-60,1586+i/10*5);
                l.setBlockAndUpdate(p.south(2),(i<n?Blocks.OAK_LOG:Blocks.AIR).defaultBlockState());
                if(i<n) agents.add(Residents.enable(BoundaryTests.spawn(l,p)));
            }
        }
        if(step==40) {
            start=System.nanoTime();
            peak=oldest=0;
            for(var a:agents) a.mind=new Awakening(a,new BodyAction.Area(l,a.body.blockPosition(),radius,()->true),AwakeTests.LOG,1);
        }
        int elapsed=step-40;
        if(elapsed>0) {
            peak=Math.max(peak,Residents.jobs.size());
            oldest=Math.max(oldest,(int)Residents.jobs.oldest(WorldClock.of(l.getServer()).tick().value()));
            for(var a:agents) if(a.mind.phase==Awakening.Phase.COMPLETED) completed.putIfAbsent(a,elapsed);
            if(elapsed==200 || elapsed==400) {
                System.out.printf(Locale.ROOT,"WINDOW,%d,%d,%d,%d,%d,%d,%.3f%n",radius,n,elapsed,completed.size(),peak,oldest,
                        elapsed*1e9/(System.nanoTime()-start));
                int i=0;
                for(var a:agents) {
                    var m=a.mind;
                    var p=m.area.center().south(2);
                    var drop=drops.get(p);
                    String observed="unbroken";
                    if(drop!=null) {
                        if(drop.isRemoved()) observed="removed";
                        else if(!m.area.contains(drop.blockPosition())) observed="outside";
                        else if(!VoxelSensor.exposed(a.body,drop)) observed="unexposed";
                        else {
                            var scan=WorkSight.read(a,m.area,RebirthBeyondVillagers.FKB.active(l.getServer()),AwakeTests.LOG);
                            observed=scan.bindings().containsValue(drop)?"visible":"unbound";
                        }
                    }
                    System.out.printf("CASE,%d,%d,%d,%d,%s,%s,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",radius,n,elapsed,i++,m.phase,
                            m.reason,observed,drop==null?-1:drop.blockPosition().distManhattan(p),m.count(),m.attempts,m.failures,
                            m.stale,m.actions,completed.getOrDefault(a,0),m.visited.size(),m.avoid.size());
                }
            }
        }
        if(++step<=440) return;
        step=0;
        if(++stage==8) Lab.finish(l,"Reliability");
    }
}

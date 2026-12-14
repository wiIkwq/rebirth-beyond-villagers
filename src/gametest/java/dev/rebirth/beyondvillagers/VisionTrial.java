package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.Directions;
import java.util.*;
import dev.rebirth.beyondvillagers.perception.Delta;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Ground truth never enters Directions. Equal ray counts and equal hard visit ceilings. */
final class VisionTrial {
    static final Set<Cell> targets=new HashSet<>();
    static final Set<Cell> small=new HashSet<>();
    static ProbeMob actor;
    static BlockPos center;
    static void tick(ServerLevel level,int t) {
        if (t==1) for(int x=99;x<=101;x++) for(int z=99;z<=101;z++) level.setChunkForced(x,z,true);
        if (t==20) {
            actor=ProbeMob.type.create(level);
            actor.setNoGravity(true);
            actor.moveTo(1608.5,-38,1608.5,0,0);
            Lab.require(level.addFreshEntity(actor),"vision body");
            center=BlockPos.containing(actor.getEyePosition());
        }
        if (t<30) return;
        int i=t-30;
        if (i==3*45) { Lab.finish(level,"vision"); return; }
        int r=5*(1+i/45),step=i%45;
        if (step==0) {
            for(var cell:targets) level.removeBlock(new BlockPos(cell.x(),cell.y(),cell.z()),false);
            targets.clear();
            small.clear();
            for(int k=0;k<8;k++) {
                double a=k*Math.PI/4;
                var p=center.offset((int)Math.round((r-1.5)*Math.cos(a)),0,(int)Math.round((r-1.5)*Math.sin(a)));
                level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(p.above(),Blocks.OAK_SLAB.defaultBlockState());
                targets.add(VoxelSensor.cell(p));
                targets.add(VoxelSensor.cell(p.above()));
                small.add(VoxelSensor.cell(p.above()));
            }
        }
        if(step<5) return;
        int n=128<<((step-5)/10);
        if(n>128) n*=2;
        int phase=(step-5)%10;
        var a=VoxelSensor.scan(actor,actor.identity(),Directions.sphere(n,phase*.19),r,65536);
        var delta=new Delta().update(1,a.view().samples(),List.of());
        var focus=a.view().samples().stream().filter(o->o.occupied()==Truth.TRUE).findFirst().map(Observation::cell).orElse(null);
        for(int order=0;order<3;order++) {
            int mode=(order+phase)%3;
            long start=System.nanoTime();
            var rays=Directions.sphere(n,phase*.19+.11);
            if(mode==1) rays=Directions.refine(rays,a.view().pose(),a.view().samples(),phase);
            if(mode==2) rays=Directions.adaptive(rays,a.view().pose(),a.view().samples(),delta,focus,phase,false).rays();
            var b=VoxelSensor.scan(actor,actor.identity(),rays,r,65536);
            long ns=System.nanoTime()-start;
            System.out.printf("QUALITY,%d,%d,%d,%d,%d,%d,%d,%d%n",r,n,phase,mode,b.intersections(),
                    b.view().samples().size(),b.view().samples().stream().filter(o->o.occupied()==Truth.TRUE).count(),ns);
            if(mode==2 && n<=512) CacheTrial.measure(b.view().samples(),r,n,phase);
            Set<Cell> found=new HashSet<>();
            int wrong=0;
            for(var v:List.of(a,b)) {
                Lab.require(!v.truncated(),"budget");
                for(var o:v.view().samples()) {
                    boolean hit=o.occupied()==Truth.TRUE;
                    if(hit!=targets.contains(o.cell())) wrong++;
                    if(hit) found.add(o.cell());
                }
            }
            Lab.require(wrong==0,"false occupied/free");
            System.out.printf("VISION,%d,%d,%d,%s,%d,%d,%d,%d,%d,%d%n",r,n,phase,new String[]{"uniform","refine","adaptive"}[mode],
                a.view().samples().stream().filter(o->o.occupied()==Truth.TRUE).count(),
                found.size(),found.stream().filter(small::contains).count(),wrong,b.visits(),ns);
        }
    }
}

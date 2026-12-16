package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

final class RouteTrial {
    static final BlockPos base=new BlockPos(1590,-60,1590);
    static final List<Travel> all=new ArrayList<>();
    static void tick(ServerLevel l,int t) {
        if(t==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(t<60) return;
        if(t==60) for(int i=0;i<4;i++) {
            var p=base.offset(i*14,0,0);
            var a=Residents.enable(BoundaryTests.spawn(l,p));
            var goal=VoxelSensor.cell(i==3?p.offset(-4,0,3):p.offset(3,0,4));
            a.experience.experimental=i==0?Mode.OFF:Mode.ON;
            a.travel=new Travel(a,new BodyAction.Area(l,p,10,()->true),goal);
            all.add(a.travel);
        }
        if(t%10==0 || all.stream().allMatch(x->x.terminal())) for(var x:all) {
            System.out.println("LAB_R "+t+" "+all.indexOf(x)+" "+x.phase+" "+x.reason+" "+x.owner.body.position()+
                    " "+x.owner.body.onGround()+" "+x.runs.stream().map(r->r.ticks()).toList()+" "+x.design);
        }
        if(all.stream().allMatch(x->x.terminal())) Lab.finish(l,"probe");
    }
}

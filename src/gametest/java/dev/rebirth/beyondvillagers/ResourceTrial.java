package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;

final class ResourceTrial {
    static final List<Residents> agents=new ArrayList<>();
    static int stage;
    static void scene(Residents a,Direction dir,int distance,int deficit) {
        var p=a.body.blockPosition();
        var l=(ServerLevel)a.body.level();
        var b=p.relative(dir.getClockWise());
        var q=Vec3.atBottomCenterOf(p.relative(dir,distance));
        Lab.require(l.isEmptyBlock(b),"fixture occupied");
        l.setBlockAndUpdate(b,Blocks.DIRT.defaultBlockState());
        var item=new ItemEntity(l,q.x,q.y+.02,q.z,new ItemStack(Items.DIRT));
        item.setDeltaMovement(Vec3.ZERO);
        l.addFreshEntity(item);
        a.mind=new Awakening(a,new BodyAction.Area(l,p,10,()->true),AwakeTests.DIRT,
                a.body.getInventory().countItem(Items.DIRT)+deficit);
    }
    static void tick(ServerLevel l,int t) {
        if(t==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(t<60) return;
        if(t==60) for(int i=0;i<3;i++) {
            var a=Residents.enable(BoundaryTests.spawn(l,RouteStudy.base(i)));
            agents.add(a);
            a.experience.experimental=Mode.ON;
            scene(a,Direction.NORTH,2,2);
        }
        if(t<500 && agents.stream().anyMatch(a->a.mind.phase!=Awakening.Phase.COMPLETED)) return;
        for(var a:agents) {
            var m=a.mind;
            System.out.println("LAB_SUPPLY "+stage+" "+a.id.id()+" "+m.phase+" "+m.reason+" "+m.count()+" "+m.elapsedTicks+
                    " "+m.supply.reason+" "+m.supply.choice+" "+m.supply.samples+" "+m.history.stream().map(p->p.source()).toList());
        }
        if(t>=500 || stage==2) { Lab.finish(l,"resource"); return; }
        stage++;
        for(var a:agents) {
            if(stage==2) a.experience.experimental=Mode.FROZEN;
            scene(a,stage==1?Direction.WEST:Direction.SOUTH,2,stage==1?2:1);
        }
    }
}

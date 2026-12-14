package dev.rebirth.beyondvillagers;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;

/** Long-lived demand session. The fixture removes completed stock and supplies a real loose item. */
final class Soak {
    static Residents a;
    static int cycles,peak,oldest;
    static void tick(ServerLevel l,int t,BlockPos p) {
        if(t<50) return;
        if(a==null) {
            a=Residents.enable(BoundaryTests.spawn(l,p));
            a.demand=new Demand(AwakeTests.zone(a),AwakeTests.DIRT,1,1);
        }
        if((t-50)%100==0) {
            var bag=a.body.getInventory();
            Lab.require(a.demand!=null,"session lost");
            if(t>50) {
                Lab.require(a.mind!=null && a.mind.phase==Awakening.Phase.COMPLETED
                        && a.demand.generated==cycles+1 && bag.countItem(Items.DIRT)==1,"unverified cycle "+cycles);
                cycles++;
                Lab.require(bag.removeItem(0,1).is(Items.DIRT),"fixture withdrawal");
                var vm=Runtime.getRuntime();
                System.out.println("SOAK,"+cycles+","+peak+","+oldest+","+a.perception.delta.past().size()+","+
                        a.perception.structures.records().size()+","+(vm.totalMemory()-vm.freeMemory())+","+LoadTrial.collections());
                if(cycles==24) { Lab.finish(l,"24 stock cycles"); return; }
            }
            var drop=new ItemEntity(l,a.body.getX(),a.body.getY()+.1,a.body.getZ(),new ItemStack(Items.DIRT));
            drop.setDeltaMovement(0,0,0);
            Lab.require(l.addFreshEntity(drop),"supply");
        }
        if(Residents.jobs!=null) {
            peak=Math.max(peak,Residents.jobs.size());
            oldest=Math.max(oldest,(int)Residents.jobs.oldest(WorldClock.of(l.getServer()).tick().value()));
        }
    }
}

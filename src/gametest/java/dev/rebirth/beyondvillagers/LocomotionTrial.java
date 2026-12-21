package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

/** Real stock goals, one sampled position per server tick. No trace enters a job. */
@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class LocomotionTrial {
    @GameTest(template="lab",batch="locomotion",timeoutTicks=4100)
    public static void openFloor(GameTestHelper h) {
        var series=new Series(h);
        h.onEachTick(series::advance);
    }

    private static final class Series {
        final int[][] offsets={{3,2},{2,3},{3,1},{1,3},{2,2},{-2,3},{-3,-1},{0,3}};
        final GameTestHelper h;
        final BlockPos origin;
        final Villager v;
        Residents a;
        OperationGuard.Journal closing;
        ItemEntity drop;
        int row,direct;
        long started;
        Vec3 before,target;
        double distance,max;
        int first,last,moving;
        Series(GameTestHelper h) {
            this.h=h;
            origin=h.absolutePos(new BlockPos(4,2,4));
            v=BoundaryTests.spawn(h.getLevel(),origin);
            v.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,5000));
            System.out.println("NL,row,x,z,phase,reason,length,travel,stops,elapsed,peak,error,failures,workerNs,routeNs,motorNs,nodes,paths,stock");
        }
        void advance() {
            var offset=offsets[row%offsets.length];
            if(a==null) {
                if(closing!=null && !closing.idle()) return;
                v.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
                v.setDeltaMovement(Vec3.ZERO);
                v.move(MoverType.SELF,new Vec3(0,-.01,0));
                v.getInventory().clearContent();
                a=Residents.enable(v);
                h.assertTrue(a!=null,"reactivation after journal settlement");
                before=v.position();
                target=before.add(offset[0],0,offset[1]);
                drop=new ItemEntity(h.getLevel(),target.x,target.y+.03,target.z,new ItemStack(Items.DIRT));
                drop.setDeltaMovement(Vec3.ZERO);
                h.getLevel().addFreshEntity(drop);
                a.mind=new Awakening(a,zone(a),DIRT,1);
                started=h.getTick();
                first=last=moving=0;
                distance=max=0;
                return;
            }
            var m=a.mind;
            var pos=v.position();
            var delta=pos.subtract(before);
            int t=(int)(h.getTick()-started);
            double ds=delta.horizontalDistance();
            if(ds>1e-7) {
                if(first==0) first=t;
                moving++;
                last=t;
                distance+=ds;
                max=Math.max(max,ds);
            }
            if(row<offsets.length && first>0)
                System.out.printf(Locale.ROOT,"NL_POS,%d,%d,%.5f,%.5f,%.5f,%.2f%n",row,t,
                        pos.x-origin.getX()-.5,pos.z-origin.getZ()-.5,ds,v.getYRot());
            before=pos;
            if(m.phase!=Awakening.Phase.COMPLETED && t<160) return;
            int travel=first==0?0:last-first+1;
            System.out.printf(Locale.ROOT,"NL,%d,%d,%d,%s,%s,%.5f,%d,%d,%d,%.6f,%.5f,%d,%d,%d,%d,%d,%d,%d%n",
                    row,offset[0],offset[1],m.phase,m.reason,distance,travel,travel-moving,t,max,
                    pos.distanceTo(target),m.failures,m.workerNs,m.routeNs,m.motorNs,m.nodes,m.paths,m.count());
            h.assertTrue(!m.reason.contains("UNCERTAIN") && !m.reason.contains("RECONCILIATION"),"unsafe");
            h.assertTrue(max<=.140001,"speed");
            if(m.count()==1 && m.failures==0 && moving==travel && pos.distanceTo(target)<.15
                    && distance<=Math.hypot(offset[0],offset[1])+.001) direct++;
            closing=a.journal;
            a.disable();
            if(drop.isAlive()) drop.discard();
            a=null;
            if(++row==offsets.length*3) {
                h.assertTrue(direct>=offsets.length*2,"insufficient continuous direct approaches "+direct);
                h.succeed();
            }
        }
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.Directions;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import static dev.rebirth.beyondvillagers.BoundaryTests.spawn;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class IndexTests {
    private static List<Entity> query(GameTestHelper h,BlockPos p,int radius,long tick) {
        var list=new ArrayList<Entity>();
        SilhouetteIndex.candidates(h.getLevel(),p,radius,tick,list::add);
        return list;
    }

    @GameTest(template="lab")
    public static void denseCellAndRemoval(GameTestHelper h) {
        var l=h.getLevel();
        var p=h.absolutePos(new BlockPos(4,2,4));
        var crowd=new ArrayList<Entity>();
        for(int i=0;i<256;i++) {
            var e=new ItemEntity(l,p.getX()+.5,p.getY(),p.getZ()+.5,new ItemStack(Items.STONE));
            h.assertTrue(l.addFreshEntity(e),"insert");
            crowd.add(e);
        }
        var first=query(h,p,1,0);
        h.assertTrue(first.size()==4,"unbounded bucket");
        first.forEach(Entity::discard);
        var second=query(h,p,1,0);
        h.assertTrue(second.size()==4 && Collections.disjoint(first,second),"bucket did not advance");
        crowd.forEach(Entity::discard);
        h.assertTrue(query(h,p,1,0).isEmpty(),"retained item");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void movingCandidate(GameTestHelper h) {
        var eye=h.spawn(ProbeMob.type,4,2,4);
        PerceptionTests.geometryOnly(eye);
        eye.setNoGravity(true);
        eye.setNoAi(true);
        var l=h.getLevel();
        var p=eye.blockPosition();
        var target=h.spawnWithNoFreeWill(EntityType.VILLAGER,1,2,4);
        target.setNoGravity(true);
        var item=new ItemEntity(l,p.getX()-3,p.getY(),p.getZ(),new ItemStack(Items.STONE));
        item.setNoGravity(true);
        item.setDeltaMovement(0,0,0);
        h.assertTrue(l.addFreshEntity(item),"item");
        target.setPos(p.getX()+3.5,p.getY(),p.getZ()+.5);
        item.setPos(p.getX()+3.5,p.getY(),p.getZ()+.5);
        h.assertTrue(!query(h,p.west(3),1,0).contains(item),"stale item spent optical quota");
        h.runAfterDelay(3,()->{
            var now=query(h,p.east(3),1,0);
            h.assertTrue(now.containsAll(List.of(target,item)),"cross-cell move lost");
            h.assertTrue(query(h,p.west(3),1,0).isEmpty(),"stale origin");
            var far=new HashSet<Entity>();
            for(int phase=0;phase<16;phase++) far.addAll(query(h,p.west(11),15,phase));
            h.assertTrue(far.contains(target),"distant starvation");
            var rays=List.of(new Directions.Ray(0,0,1));
            var a=VoxelSensor.scan(eye,eye.identity(),rays,5,64).view();
            h.assertTrue(a.sightings().size()==2,"two visible targets");
            target.discard();
            item.discard();
            var b=VoxelSensor.scan(eye,eye.identity(),rays,5,64).view();
            h.assertTrue(b.sightings().isEmpty() && !b.reusableFor(a)
                    && b.silhouette(a.sightings().get(0).cell())==Truth.UNKNOWN,"absence inferred");
            h.succeed();
        });
    }
    // Spread the hidden population across 32 cells so a per-bucket cap alone
    // cannot keep the total number of raw candidates below the old cutoff.
    @GameTest(template="lab",timeoutTicks=150)
    public static void distributedCrowd(GameTestHelper h) {
        var l=h.getLevel();
        var p=h.absolutePos(new BlockPos(3,2,4));
        var v=spawn(l,p);
        v.setNoGravity(true);
        PerceptionTests.geometryOnly(v);
        var resident=Residents.enable(v);
        for(int z=-4;z<=4;z++) for(int y=-1;y<=3;y++)
            l.setBlockAndUpdate(p.offset(1,y,z),Blocks.STONE.defaultBlockState());
        var target=p.west(2);
        var control=spawn(l,target);
        control.setNoAi(true);
        control.setNoGravity(true);
        h.startSequence().thenWaitUntil(()->h.assertTrue(resident.perception.frame!=null,"missing frame"))
        .thenExecute(()->{
            var sensor=resident.perception;
            long tick=WorldClock.of(l.getServer()).tick().value();
            sensor.fast(resident,tick,5);
            var before=sensor.critical;
            var first=DebugFrame.project(resident);
            h.assertTrue(before.sightings().size()==1,"positive control");
            var crowd=new ArrayList<Villager>();
            for(int x=2;x<=3;x++) for(int y=0;y<=1;y++) for(int z=-4;z<=3;z++)
                for(int i=0;i<4;i++) crowd.add(spawn(l,p.offset(x,y,z)));
            var raw=new ArrayList<net.minecraft.world.entity.Entity>();
            SilhouetteIndex.candidates(l,p,5,0,raw::add);
            h.assertTrue(raw.containsAll(crowd),"distributed saturation fixture");
            sensor.fast(resident,tick,5);
            var second=DebugFrame.project(resident);
            h.assertTrue(before.equals(sensor.critical) && first.marks().equals(second.marks())
                    && first.hud().subList(0,5).equals(second.hud().subList(0,5)),"hidden Observer content");
            for(int z=-4;z<=4;z++) for(int y=-1;y<=3;y++) l.removeBlock(p.offset(1,y,z),false);
            sensor.fast(resident,tick,5);
            h.assertTrue(sensor.critical.sightings().size()==32,"visible output limit");
            h.assertTrue(!before.reusableFor(sensor.critical),"new candidates ignored");
            crowd.forEach(Villager::discard);
            resident.disable();
            h.succeed();
        });
    }
}

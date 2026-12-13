package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class VisibilityTests {
    @GameTest(template="lab")
    public static void hiddenAndCached(GameTestHelper h) {
        var l=h.getLevel();
        var v=h.spawn(ProbeMob.type,4,2,2);
        var pos=BlockPos.containing(v.getEyePosition()).south(3);
        l.setBlockAndUpdate(pos,Blocks.CHEST.defaultBlockState());
        var chest=(ChestBlockEntity)l.getBlockEntity(pos);
        var rays=Directions.sphere(512,0);
        var a=VoxelSensor.scan(v,v.identity(),rays,5,8192);
        var key=new GeometryCache.Key(a.view().samples());
        var cache=new GeometryCache(1200);
        var space=Spatial.join(Solid.build(Avs.segment(key.cells()),key.cells()),VoidGraph.build(key.cells()));
        var g=new GeometryCache.Geometry(space,Fingerprint.build(space));
        cache.put(key,g);
        chest.setItem(0,new ItemStack(Items.DIAMOND,3));
        var b=VoxelSensor.scan(v,v.identity(),rays,5,8192,true);
        var reuse=cache.get(new GeometryCache.Key(b.view().samples()));
        h.assertTrue(a.view().equals(b.view()) && reuse==g,"hidden slot leaked");
        h.assertTrue(new Semantics().infer(g.prints()).equals(new Semantics().infer(reuse.prints())),"semantic leak");
        l.setBlockAndUpdate(pos.north(),Blocks.STONE.defaultBlockState());
        var other=VoxelSensor.scan(v,v.identity(),rays,5,8192);
        h.assertTrue(cache.get(new GeometryCache.Key(other.view().samples()))==null,"mask ignored");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void silhouetteCoverage(GameTestHelper h) {
        var l=h.getLevel();
        var v=h.spawn(ProbeMob.type,4,2,2);
        var subject=h.spawnWithNoFreeWill(EntityType.CREEPER,4,2,6);
        var middle=BlockPos.containing(v.getEyePosition()).south(2);
        for(int n:new int[]{128,512,1024,2048}) {
            int found=0,hidden=0;
            for(int i=0;i<12;i++) {
                var rays=Directions.sphere(n,i*.11);
                for(int j=-2;j<=1;j++) l.removeBlock(middle.offset(0,j,0),false);
                // Live changes propagate lighting asynchronously. Night vision isolates geometric coverage.
                v.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,60));
                var open=VoxelSensor.scan(v,v.identity(),rays,5,65536);
                if(!open.view().sightings().isEmpty()) found++;
                for(int j=-2;j<=1;j++) l.setBlockAndUpdate(middle.offset(0,j,0),Blocks.STONE.defaultBlockState());
                var closed=VoxelSensor.scan(v,v.identity(),rays,5,65536);
                if(!closed.view().sightings().isEmpty()) hidden++;
            }
            System.out.printf("SILHOUETTE,%d,12,%d,%d%n",n,found,hidden);
            h.assertTrue(hidden==0,"silhouette behind wall");
            if(n==2048) h.assertTrue(found>0,"no visible positive control");
        }
        subject.discard();
        h.succeed();
    }
}

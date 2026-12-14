package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.Directions;
import dev.rebirth.beyondvillagers.perception.Directions.Ray;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class PerceptionTests {
    private static final List<Ray> SOUTH=List.of(new Ray(0,0,1));

    // Isolate shape/occlusion from asynchronous relighting. darkRoom and viewUpdate use natural vision.
    static void geometryOnly(net.minecraft.world.entity.LivingEntity actor) {
        actor.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,80));
    }

    private static Cell cell(BlockPos p) { return new Cell(p.getX(),p.getY(),p.getZ()); }
    private static VoxelSensor.Scan scan(ProbeMob mob) {
        return VoxelSensor.scan(mob,mob.identity(),SOUTH,5,16);
    }

    @GameTest(template="lab")
    public static void wallAndGlass(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,2);
        geometryOnly(mob);
        var wall=BlockPos.containing(mob.getEyePosition()).south(2);
        var goal=wall.south(2);
        var level=h.getLevel();
        level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        var a=scan(mob);
        level.setBlockAndUpdate(goal,Blocks.GOLD_BLOCK.defaultBlockState());
        var b=scan(mob);
        h.assertTrue(a.equals(b) && b.view().occupied(cell(wall))==Truth.TRUE,"wall leak");
        h.assertTrue(b.view().occupied(cell(goal))==Truth.UNKNOWN,"hidden block");
        level.setBlockAndUpdate(wall,Blocks.GLASS.defaultBlockState());
        var c=scan(mob);
        h.assertTrue(c.view().occupied(cell(wall))==Truth.TRUE && c.view().occupied(cell(goal))==Truth.TRUE,
                "glass should reveal the target behind it");
        level.setBlockAndUpdate(wall,Blocks.TINTED_GLASS.defaultBlockState());
        h.assertTrue(scan(mob).view().occupied(cell(goal))==Truth.UNKNOWN,"tinted glass policy");
        level.removeBlock(wall,false);
        h.assertTrue(scan(mob).view().occupied(cell(wall))==Truth.FALSE,"opening");
        h.assertTrue(a.view().occupied(cell(wall))==Truth.TRUE,"past changed");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void partialShape(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,2);
        geometryOnly(mob);
        var slab=BlockPos.containing(mob.getEyePosition()).south(2);
        var goal=slab.south();
        var level=h.getLevel();
        level.setBlockAndUpdate(goal,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(slab,Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.BOTTOM));
        var opening=scan(mob);
        h.assertTrue(opening.view().occupied(cell(slab))==Truth.UNKNOWN,"gap inferred air");
        h.assertTrue(opening.view().occupied(cell(goal))==Truth.TRUE,"gap occluded");
        level.setBlockAndUpdate(slab,Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        h.assertTrue(scan(mob).view().occupied(cell(goal))==Truth.UNKNOWN,"slab leak");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void budgetAndSleep(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,2);
        var partial=VoxelSensor.scan(mob,mob.identity(),Directions.sphere(128,0),5,1);
        h.assertTrue(partial.visits()==1 && partial.truncated() && partial.view().samples().isEmpty(),"budget");
        mob.startSleeping(mob.blockPosition());
        var asleep=scan(mob);
        h.assertTrue(asleep.visits()==0 && asleep.view().samples().isEmpty(),"sleep");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void coverage(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,4);
        geometryOnly(mob);
        var center=BlockPos.containing(mob.getEyePosition());
        var targets=new ArrayList<Cell>();
        var aimed=new ArrayList<Ray>();
        for (int x=-3;x<=3;x+=3) for (int z=-3;z<=3;z+=3) {
            if (x==0 && z==0) continue;
            var point=center.offset(x,0,z);
            targets.add(cell(point));
            h.getLevel().setBlockAndUpdate(point,Blocks.STONE.defaultBlockState());
            Vec3 v=Vec3.atCenterOf(point).subtract(mob.getEyePosition());
            aimed.add(new Ray(v.x,v.y,v.z));
        }
        // Ground truth is available to the scorer and the explicitly targeted control only.
        for (int trial=0;trial<3;trial++) {
            int n=trial;
            for (int i=0;i<4;i++) {
                int count=new int[]{128,512,1024,8}[i];
                var rays=count==8?List.copyOf(aimed):Directions.sphere(count,trial*0.31);
                h.runAfterDelay(4+trial*4+i,()->{
                    long start=System.nanoTime();
                    var result=VoxelSensor.scan(mob,mob.identity(),rays,5,32768);
                    long elapsed=System.nanoTime()-start;
                    long hits=targets.stream().filter(p -> result.view().occupied(p)==Truth.TRUE).count();
                    long invented=targets.stream().filter(p -> result.view().occupied(p)==Truth.FALSE).count();
                    h.assertTrue(invented==0 && !result.truncated(),"false free or truncated");
                    h.assertTrue(count!=8 || hits==8,"targeted control");
                    h.assertTrue(result.raysStarted()==count,"unscanned rays");
                    System.out.printf("RPE_SAMPLE %d %d %d %d %d %d %d%n",n+1,count,hits,invented,
                            result.visits(),result.view().samples().size(),elapsed);
                });
            }
        }
        h.runAfterDelay(18,h::succeed);
    }

    @GameTest(template="lab",timeoutTicks=300)
    public static void darkRoom(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,4);
        var level=h.getLevel();
        var center=BlockPos.containing(mob.getEyePosition());
        for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++) for (int y=-2;y<=2;y++) {
            if (Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.abs(z))==2)
                level.setBlockAndUpdate(center.offset(x,y,z),Blocks.STONE.defaultBlockState());
        }
        h.startSequence().thenIdle(10).thenWaitUntil(() ->
            h.assertTrue(level.getMaxLocalRawBrightness(center)==0,"room not dark")
        ).thenExecute(() -> {
            h.assertTrue(scan(mob).view().samples().isEmpty(),"blind vision");
            level.setBlockAndUpdate(center.above(2),Blocks.GLOWSTONE.defaultBlockState());
        }).thenWaitUntil(() -> {
            for (var pos:List.of(center,center.south()))
                h.assertTrue(level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,pos)>0,"lamp not propagated");
        }).thenExecute(() -> {
            h.assertTrue(scan(mob).view().occupied(cell(center.south(2)))==Truth.TRUE,"light ignored");
        }).thenSucceed();
    }

    @GameTest(template="lab",timeoutTicks=300)
    public static void viewUpdate(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,2);
        var level=h.getLevel();
        var front=BlockPos.containing(mob.getEyePosition()).south();
        level.setBlockAndUpdate(front,Blocks.STONE.defaultBlockState());
        h.startSequence().thenWaitUntil(() ->
            h.assertTrue(level.getMaxLocalRawBrightness(front.north())>0,"origin still dark")
        ).thenExecute(() -> {
            var original=scan(mob);
            h.assertTrue(original.view().occupied(cell(front))==Truth.TRUE,"initial wall");
            level.removeBlock(front,false);
            var immediate=scan(mob);
            h.assertTrue(immediate.view().occupied(cell(front))!=Truth.TRUE,"removed wall still detected");
            h.startSequence().thenIdle(1).thenWaitUntil(() ->
                h.assertTrue(level.getMaxLocalRawBrightness(front)>0,"test lighting not settled")
            ).thenExecute(() -> {
                var next=scan(mob);
                h.assertTrue(next.view().observedAt().value()>original.view().observedAt().value()
                        && next.view().observedAt().equals(WorldClock.of(level.getServer()).tick()),"timestamp");
                h.assertTrue(original.view().occupied(cell(front))==Truth.TRUE,"corrupted snapshot");
                h.assertTrue(next.view().occupied(cell(front))==Truth.FALSE,"stale observation");
                h.assertTrue(!next.view().reusableFor(original.view()),"cache collision");
            }).thenSucceed();
        });
    }

    @GameTest(template="lab")
    public static void attenuation(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,2);
        geometryOnly(mob);
        var p=BlockPos.containing(mob.getEyePosition()).south();
        var l=h.getLevel();
        l.setBlockAndUpdate(p.south(3),Blocks.GOLD_BLOCK.defaultBlockState());
        for (var b:List.of(Blocks.WATER,Blocks.OAK_LEAVES)) {
            l.setBlockAndUpdate(p,b.defaultBlockState());
            var v=scan(mob).view();
            h.assertTrue(v.occupied(cell(p))==Truth.TRUE && v.occupied(cell(p.south(3)))==Truth.UNKNOWN,"attenuation "+b);
        }
        l.setBlockAndUpdate(p,Blocks.OAK_FENCE.defaultBlockState());
        h.assertTrue(scan(mob).view().occupied(cell(p.south(3)))==Truth.UNKNOWN,"fence post");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void sightings(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,2);
        geometryOnly(mob);
        var p=BlockPos.containing(mob.getEyePosition()).south(2);
        var l=h.getLevel();
        var v=h.spawn(net.minecraft.world.entity.EntityType.VILLAGER,4,2,5);
        var rays=Directions.sphere(512,0);
        var open=VoxelSensor.scan(mob,mob.identity(),rays,5,12000);
        h.assertTrue(!open.view().sightings().isEmpty(),"missing resident");
        h.assertTrue(open.view().equals(VoxelSensor.scan(mob,mob.identity(),rays,5,12000,true).view()),"trace changed view");
        for (int i=-1;i<=1;i++) for(int j=-2;j<=2;j++)
            l.setBlockAndUpdate(p.offset(i,j,0),Blocks.STONE.defaultBlockState());
        var closed=VoxelSensor.scan(mob,mob.identity(),rays,5,12000);
        v.discard();
        h.assertTrue(closed.view().sightings().isEmpty() && closed.equals(VoxelSensor.scan(mob,mob.identity(),rays,5,12000)),"hidden entity");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void doorway(GameTestHelper h) {
        var v=h.spawn(ProbeMob.type,4,2,2);
        geometryOnly(v);
        var l=h.getLevel();
        var p=BlockPos.containing(v.getEyePosition()).south(2);
        var goal=p.south(2);
        l.setBlockAndUpdate(goal,Blocks.STONE.defaultBlockState());
        var door=Blocks.OAK_DOOR.defaultBlockState();
        for(boolean open:new boolean[]{false,true,false}) {
            var state=door.setValue(net.minecraft.world.level.block.DoorBlock.OPEN,open);
            l.setBlock(p.below(),state,2);
            l.setBlock(p,state.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER),2);
            var view=scan(v).view();
            h.assertTrue(view.occupied(cell(goal))==(open?Truth.TRUE:Truth.UNKNOWN),"door "+open);
            h.assertTrue(view.occupied(cell(p))!=Truth.FALSE,"door gap became passable");
        }
        l.removeBlock(p,false);
        l.setBlockAndUpdate(p,Blocks.OAK_STAIRS.defaultBlockState());
        var stairs=scan(v).view();
        h.assertTrue(stairs.occupied(cell(p))==Truth.TRUE && stairs.occupied(cell(goal))==Truth.UNKNOWN,"stair shape");
        h.succeed();
    }
}

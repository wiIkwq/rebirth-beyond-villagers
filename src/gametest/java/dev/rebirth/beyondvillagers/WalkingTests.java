package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.gametest.framework.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class WalkingTests {
    @GameTest(template="lab", timeoutTicks=200)
    public static void orientation(GameTestHelper h) {
        var a=AwakeTests.start(h);
        var v=a.body;
        var area=AwakeTests.zone(a);
        var origin=v.blockPosition();
        var wood=origin.south();
        h.getLevel().setBlockAndUpdate(wood,Blocks.OAK_LOG.defaultBlockState());
        var path=List.of(origin.north(),origin.north().west(),origin.west(),origin);
        var walks=path.stream().map(p->new BodyAction(a,area,new Step(MOVE_TO,VoxelSensor.cell(p),null),null)).toList();
        var block=new Ref(Kind.BLOCK,AwakeTests.LOG.key());
        var look=new BodyAction(a,area,new Step(LOOK_AT,VoxelSensor.cell(wood),block),null);
        var observe=new BodyAction(a,area,new Step(OBSERVE,VoxelSensor.cell(wood),block),null);
        var mine=new PhysicalProbe(a,area,new Step(BREAK_BLOCK,VoxelSensor.cell(wood),block),null);
        new Sequence(h, walks, look, observe, mine).start();
    }

    @GameTest(template="lab",timeoutTicks=110)
    public static void slowProgress(GameTestHelper h) {
        var a=AwakeTests.start(h);
        var v=a.body;
        v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(.05);
        var target=v.blockPosition().north();
        var walk=new BodyAction(a,AwakeTests.zone(a),new Step(MOVE_TO,VoxelSensor.cell(target),null),null);
        h.onEachTick(()->{
            if(h.getTick()<4) return;
            var result=walk.tick(h.getTick());
            if(result==State.EXECUTING) return;
            double gap=v.position().distanceTo(Vec3.atBottomCenterOf(target));
            System.out.println("SLOW_PROGRESS,"+result+","+walk.age+","+gap);
            h.assertTrue(result==State.COMPLETED && gap<.15,"progress "+walk.age+" gap "+gap);
            a.disable();
            h.succeed();
        });
    }

    private record Sequence(GameTestHelper h, List<BodyAction> walks, BodyAction look, BodyAction observe, BodyAction mine) {
        void start() {
            var v=look.body;
            var mismatches=new ArrayList<String>();
            var script=h.startSequence().thenExecuteAfter(4,()->v.setXRot(40));
            for(var walk:walks) {
                script.thenWaitUntil(()->{
                    var before=v.position();
                    var state=walk.tick(h.getTick());
                    var moved=v.position().subtract(before);
                    if(moved.horizontalDistanceSqr()>1e-8) {
                        float yaw=(float)Math.toDegrees(Math.atan2(-moved.x,moved.z));
                        String sample=String.format(Locale.ROOT,"%.2f,%.2f,%.2f,%.2f,%.2f",yaw,v.getYRot(),v.yBodyRot,v.getYHeadRot(),v.getXRot());
                        if(walk.age<=2) System.out.println("WALK_SERVER,"+walk.target+","+walk.age+","+sample);
                        if(angleError(v.getYRot(),yaw)>.1 || angleError(v.yBodyRot,yaw)>.1 ||
                                angleError(v.getYHeadRot(),yaw)>.1 || Math.abs(v.getXRot())>.1)
                            mismatches.add(sample);
                    }
                    h.assertTrue(state==State.COMPLETED,"walking "+state+" "+v.position());
                });
            }
            var stopped=new Vec3[1];
            var stoppedYaw=new float[1];
            script.thenExecute(()->{
                stopped[0]=v.position();
                stoppedYaw[0]=v.getYRot();
            }).thenExecuteAfter(12,()->{
                h.assertTrue(v.position().distanceToSqr(stopped[0])<1e-6,"idle drift");
                h.assertTrue(angleError(v.getYRot(),stoppedYaw[0])<.1,"idle yaw");
                System.out.println("WALK_STOP,"+v.getYRot()+","+v.yBodyRot+","+v.getYHeadRot()+","+v.getXRot());
            });
            script.thenExecute(()->{
                h.assertTrue(look.tick(h.getTick())==State.COMPLETED && v.getXRot()>20 && angleError(v.getYRot(),stoppedYaw[0])>60,
                        "look independently at block after walking");
                h.assertTrue(observe.tick(h.getTick())==State.COMPLETED,"observe uses the deliberate look");
                System.out.println("WALK_LOOK_OBSERVE,"+v.getYRot()+","+v.yBodyRot+","+v.getYHeadRot()+","+v.getXRot());
            }).thenWaitUntil(()->{
                var state=mine.tick(h.getTick());
                if(state==State.EXECUTING) h.fail("mining in progress");
                h.assertTrue(state==State.COMPLETED && h.getLevel().isEmptyBlock(mine.target),"mine "+state);
            }).thenExecute(()->{
                look.owner.disable();
                h.assertTrue(!v.isNoAi() && !Residents.active.containsKey(v.getUUID()),"restore vanilla AI");
                v.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET,
                        new net.minecraft.world.entity.ai.behavior.BlockPosTracker(v.blockPosition().north(3).above()));
            }).thenExecuteAfter(5,()->{
                h.assertTrue(angleError(v.getYHeadRot(),0)>10,"vanilla look updates after release");
                System.out.println("WALK_VANILLA,"+v.getYRot()+","+v.yBodyRot+","+v.getYHeadRot()+","+v.getXRot());
                h.assertTrue(mismatches.isEmpty(),"movement yaw, entity yaw, body yaw, head yaw, pitch "+mismatches);
            }).thenSucceed();
        }
    }

    private static float angleError(float first,float second) {
        return Math.abs(Mth.wrapDegrees(first-second));
    }
}

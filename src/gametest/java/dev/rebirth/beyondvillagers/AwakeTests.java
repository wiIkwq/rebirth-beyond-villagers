package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class AwakeTests {
    static final Ref LOG=new Ref(Kind.ITEM,"minecraft:oak_log");
    static Residents start(GameTestHelper h) {
        var v=BoundaryTests.spawn(h.getLevel(),h.absolutePos(new BlockPos(4,2,2)));
        v.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,800));
        return Residents.enable(v);
    }
    static BodyAction.Area zone(Residents a) {
        return new BodyAction.Area((net.minecraft.server.level.ServerLevel)a.body.level(),a.body.blockPosition(),6,()->true);
    }
    @GameTest(template="lab",timeoutTicks=190)
    public static void primitives(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        var area=zone(a);
        var origin=v.blockPosition();
        var p=origin.south(2);
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        var move=new BodyAction(a,area,new Step(MOVE_TO,VoxelSensor.cell(origin.south()),null),null);
        var approach=new BodyAction(a,area,new Step(MOVE_TO,VoxelSensor.cell(p),null),null);
        var look=new BodyAction(a,area,new Step(LOOK_AT,VoxelSensor.cell(p),null),null);
        var mine=new BodyAction(a,area,new Step(BREAK_BLOCK,VoxelSensor.cell(p),new Ref(Kind.BLOCK,LOG.key())),null);
        h.onEachTick(()->{
            long t=h.getTick();
            if(t<4) return;
            for(var action:java.util.List.of(move,look,mine,approach)) {
                var s=action.tick(t);
                if(s==State.EXECUTING) return;
                if(s!=State.COMPLETED) h.fail(action.step+" "+s+" age="+action.age+" "+v.position()+" "+v.getDeltaMovement());
            }
            h.assertTrue(mine.age>=60 && v.getInventory().isEmpty() && v.blockPosition().equals(p),"physical");
            var items=h.getLevel().getEntitiesOfClass(ItemEntity.class,v.getBoundingBox().inflate(2));
            if(items.isEmpty() || items.get(0).hasPickUpDelay()) return;
            var e=items.get(0);
            var pick=new BodyAction(a,area,new Step(PICKUP_ITEM,VoxelSensor.cell(e.blockPosition()),LOG),e);
            var result=pick.tick(t);
            h.assertTrue(result==State.COMPLETED && pick.gained==1 && v.getInventory().countItem(Items.OAK_LOG)==1,
                    "pickup "+result+" "+e.position()+" "+v.position());
            var wait=new BodyAction(a,area,new Step(WAIT,VoxelSensor.cell(p),null),null);
            wait.tick(t);
            wait.cancel();
            a.disable();
            h.assertTrue(!v.isNoAi() && wait.tick(t+1)==State.CANCELLED,"cancel");
            h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=320)
    public static void firstPlan(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(4);
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.COMPLETED) {
                h.assertTrue(m.stock==1 && h.getLevel().isEmptyBlock(p) && a.body.blockPosition().closerThan(p,2),"stock");
                System.out.println("FIRST_PLAN,"+h.getTick()+","+m.history);
                a.disable();
                h.succeed();
            } else if(m.phase==Awakening.Phase.SUSPENDED || h.getTick()>300)
                h.fail(m.phase+" "+m.reason+" "+a.body.position()+" "+m.history);
        });
    }
}

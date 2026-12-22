package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class PickupControls {
    private static ItemEntity drop(GameTestHelper h,Residents a,double x,double z) {
        var v=a.body;
        var item=new ItemEntity(h.getLevel(),v.getX()+x,v.getY()+.02,v.getZ()+z,new ItemStack(Items.OAK_LOG));
        item.setDeltaMovement(0,0,0);
        h.assertTrue(h.getLevel().addFreshEntity(item),"fixture drop");
        return item;
    }

    @GameTest(template="lab") public static void lostSight(GameTestHelper h) { negative(h,"hidden"); }
    @GameTest(template="lab") public static void lostReach(GameTestHelper h) { negative(h,"far"); }
    @GameTest(template="lab") public static void replacedItem(GameTestHelper h) { negative(h,"replaced"); }

    // Isolate the physical adapter. Change one condition after binding, before tick.
    private static void negative(GameTestHelper h,String mode) {
        var a=start(h);
        var v=a.body;
        h.runAfterDelay(5,()->{
            var area=zone(a);
            var item=drop(h,a,0,1);
            var book=RebirthBeyondVillagers.FKB.active(h.getLevel().getServer());
            var scan=WorkSight.read(a,area,book,LOG);
            var contact=v.getBoundingBox().inflate(1,.5,1);
            h.assertTrue(scan.bindings().containsValue(item) && contact.intersects(item.getBoundingBox())
                    && v.hasLineOfSight(item),"initial contact");
            var step=new Step(Definition.PICKUP_ITEM,VoxelSensor.cell(item.blockPosition()),LOG);
            var op=new PhysicalProbe(a,area,step,item);
            var remaining=item;
            var expected=Detail.NO_EVIDENCE;
            switch(mode) {
                case "hidden" -> item.setInvisible(true);
                case "far" -> item.setPos(v.getX(),item.getY(),v.getZ()+2);
                case "replaced" -> {
                    var player=h.makeMockSurvivalPlayer();
                    player.setPos(item.getX(),item.getY(),item.getZ());
                    item.playerTouch(player);
                    remaining=drop(h,a,0,1);
                    var fresh=WorkSight.read(a,area,book,LOG);
                    h.assertTrue(item.isRemoved() && player.getInventory().countItem(Items.OAK_LOG)==1
                            && fresh.bindings().containsValue(remaining) && scan.scene().equals(fresh.scene())
                            && !scan.equivalent(fresh),"same-cell substitution");
                    expected=Detail.TARGET_CHANGED;
                }
            }
            h.assertTrue(VoxelSensor.exposed(v,remaining)!=mode.equals("hidden")
                    && contact.intersects(remaining.getBoundingBox())!=mode.equals("far")
                    && v.hasLineOfSight(remaining),"isolated condition "+mode);
            var outcome=op.tick(WorldClock.of(v.getServer()).tick().value());
            System.out.println("FS02_CONTROL "+mode+" actor="+v.getUUID()+" "+outcome+" "+op.rejection);
            h.assertTrue(outcome==State.FAILED && op.rejection==expected && op.gained==0
                    && v.getInventory().isEmpty() && remaining.isAlive() && remaining.getItem().getCount()==1,
                    "no material effect "+mode);
            a.disable();
            h.succeed();
        });
    }

    // Synthetic corner under two logs. The unmodified planner picks its own approaches.
    @GameTest(template="lab",batch="corner",timeoutTicks=320)
    public static void corner(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south();
        h.getLevel().setBlockAndUpdate(p.above(),Blocks.OAK_LOG.defaultBlockState());
        h.getLevel().setBlockAndUpdate(p.above(2),Blocks.OAK_LOG.defaultBlockState());
        var item=drop(h,a,.24,1.24);
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        System.out.println("FS02_CORNER actor="+a.body.getUUID()+" item="+item.getUUID());
        h.onEachTick(()->{
            if(m.phase!=Awakening.Phase.COMPLETED && !m.reason.startsWith("BUDGET_") && h.getTick()<300) return;
            System.out.println("FS02_END "+m.phase+" "+m.reason+" failures="+m.failures+" stock="+m.count()
                    +" originalRemoved="+item.isRemoved()+" loose="+(item.isRemoved()?0:item.getItem().getCount())
                    +" lower="+h.getLevel().getBlockState(p.above())+" upper="+h.getLevel().getBlockState(p.above(2)));
            h.assertTrue(m.phase==Awakening.Phase.COMPLETED && m.count()==1 && item.isRemoved()
                    && h.getLevel().getBlockState(p.above()).is(Blocks.OAK_LOG)
                    && h.getLevel().getBlockState(p.above(2)).is(Blocks.OAK_LOG),"corner "+m.reason);
            a.disable();
            h.succeed();
        });
    }
}

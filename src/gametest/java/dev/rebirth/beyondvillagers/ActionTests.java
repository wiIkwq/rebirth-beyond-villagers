package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.ExecutionGateway.Feedback.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ActionTests {
    @GameTest(template="lab")
    public static void movement(GameTestHelper h) {
        var a=h.spawn(ProbeMob.type,3,2,2);
        var start=a.position();
        h.setBlock(3,2,4,Blocks.STONE);
        h.setBlock(3,3,4,Blocks.STONE);
        h.onEachTick(() -> a.getMoveControl().setWantedPosition(start.x,start.y,start.z+4,0.4));
        h.runAfterDelay(16, () -> {
            double distance=a.getZ()-start.z;
            h.assertTrue(distance>0.1 && distance<1.5 && a.horizontalCollision,"movement "+distance);
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void delayedMining(GameTestHelper h) {
        var a=h.spawn(ProbeMob.type,4,2,2);
        var pos=a.blockPosition().south(3);
        h.getLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_PICKAXE));
        var gateway=new ExecutionGateway(a,pos);
        h.onEachTick(() -> {
            if (h.getTick()<3) return;
            a.lookAt(Anchor.EYES,Vec3.atCenterOf(pos));
            var result=gateway.mineStep(pos);
            if (h.getTick()<10) h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.STONE),"instant break");
            if (result==OBSERVED) {
                h.assertTrue(a.getMainHandItem().getDamageValue()==1,"wear");
                h.assertItemEntityCountIs(Items.COBBLESTONE,new BlockPos(4,2,5),2,1);
                h.assertTrue(a.bag.stream().allMatch(ItemStack::isEmpty),"free pickup");
                h.succeed();
            }
            if (h.getTick()>25) h.fail("mining never finished "+result);
        });
    }

    @GameTest(template="lab")
    public static void permissionAndPlacement(GameTestHelper h) {
        var a=h.spawn(ProbeMob.type,4,2,2);
        var pos=a.blockPosition().south(3).above();
        h.getLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.COBBLESTONE,2));
        var gateway=new ExecutionGateway(a,pos);
        class Deny {
            boolean invoked;
            @SubscribeEvent public void cancel(BlockEvent.EntityPlaceEvent event) {
                if (event.getPos().equals(pos.north())) {
                    invoked=true;
                    event.setCanceled(true);
                    h.assertTrue(gateway.place(pos)==UNCONFIRMED,"reentry");
                }
            }
        }
        h.runAfterDelay(4, () -> {
            a.lookAt(Anchor.EYES,Vec3.atCenterOf(pos));
            var listener=new Deny();
            MinecraftForge.EVENT_BUS.register(listener);
            try {
                h.assertTrue(gateway.place(pos)==UNCONFIRMED && listener.invoked,"protection not invoked");
                h.assertTrue(h.getLevel().isEmptyBlock(pos.north()) && a.getMainHandItem().getCount()==2,"denial");
            } finally { MinecraftForge.EVENT_BUS.unregister(listener); }
            h.assertTrue(gateway.place(pos)==OBSERVED && a.getMainHandItem().getCount()==1,"placement");
            h.assertTrue(gateway.place(pos)==UNCONFIRMED,"wall bypass");
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void contestedPickup(GameTestHelper h) {
        var a=h.spawn(ProbeMob.type,4,2,2);
        var b=h.spawn(ProbeMob.type,4,2,2);
        var p=a.blockPosition();
        var drop=new ItemEntity(h.getLevel(),a.getX(),a.getY(),a.getZ(),new ItemStack(Items.DIAMOND));
        h.getLevel().addFreshEntity(drop);
        var first=new ExecutionGateway(a,p);
        var second=new ExecutionGateway(b,p);
        for (int i=0;i<a.bag.size();i++) a.bag.set(i,new ItemStack(Items.DIRT,64));
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.STONE,64));
        h.assertTrue(first.pickup(drop)==UNCONFIRMED && drop.isAlive(),"full");
        h.assertTrue(second.pickup(drop)==OBSERVED && !drop.isAlive(),"pickup");
        h.assertTrue(first.pickup(drop)==UNCONFIRMED && second.pickup(drop)==UNCONFIRMED,"duplicate");
        h.assertTrue(b.getMainHandItem().is(Items.DIAMOND) && b.getMainHandItem().getCount()==1,"ownership");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void physicalTransfer(GameTestHelper h) {
        var a=h.spawn(ProbeMob.type,4,2,2);
        var b=h.spawn(ProbeMob.type,4,2,3);
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.APPLE,2));
        a.setXRot(75);
        var out=new ExecutionGateway(a,a.blockPosition());
        var in=new ExecutionGateway(b,b.blockPosition());
        h.assertTrue(out.dropOne()==OBSERVED,"drop");
        h.assertTrue(a.getMainHandItem().getCount()==1,"debit");
        h.onEachTick(() -> {
            var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,b.getBoundingBox().inflate(3));
            for (var item:drops) {
                if (!item.getItem().is(Items.APPLE)) continue;
                if (item.hasPickUpDelay()) {
                    h.assertTrue(in.pickup(item)==UNCONFIRMED,"delay bypass");
                    continue;
                }
                b.getMoveControl().setWantedPosition(item.getX(),item.getY(),item.getZ(),0.4);
                if (in.pickup(item)==OBSERVED) {
                    h.assertTrue(b.getMainHandItem().is(Items.APPLE) && b.getMainHandItem().getCount()==1,"credit");
                    h.assertTrue(item.isRemoved(),"drop still present");
                    h.succeed();
                }
            }
        });
    }

    @GameTest(template="lab")
    public static void changedBlockAndReach(GameTestHelper h) {
        var a=h.spawn(ProbeMob.type,4,2,2);
        var pos=a.blockPosition().south(3);
        var far=pos.south(3);
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_PICKAXE));
        h.getLevel().setBlockAndUpdate(far,Blocks.STONE.defaultBlockState());
        var distant=new ExecutionGateway(a,far);
        var local=new ExecutionGateway(a,pos);
        h.runAfterDelay(3,()->{
            a.lookAt(Anchor.EYES,Vec3.atCenterOf(far));
            h.assertTrue(distant.mineStep(far)==UNCONFIRMED,"reach");
            h.getLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            a.lookAt(Anchor.EYES,Vec3.atCenterOf(pos));
            h.assertTrue(local.mineStep(pos)==UNCONFIRMED,"instant");
        });
        h.runAfterDelay(4,()->{
            h.getLevel().setBlockAndUpdate(pos,Blocks.GOLD_BLOCK.defaultBlockState());
            h.assertTrue(local.mineStep(pos)==UNCONFIRMED,"stale");
            h.assertTrue(h.getLevel().getBlockState(pos).is(Blocks.GOLD_BLOCK)
                    && a.getMainHandItem().getDamageValue()==0,"changed block damaged");
            h.succeed();
        });
    }
}

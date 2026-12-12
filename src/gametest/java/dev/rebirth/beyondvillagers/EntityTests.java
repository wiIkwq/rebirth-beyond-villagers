package dev.rebirth.beyondvillagers;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class EntityTests {
    @GameTest(template="lab")
    public static void compareBodies(GameTestHelper h) {
        var villager = h.spawn(EntityType.VILLAGER,2,2,2);
        var probe = h.spawn(ProbeMob.type,4,2,4);
        var player = new FakePlayer(h.getLevel(),new GameProfile(UUID.randomUUID(),"probe"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        h.assertTrue(villager.getInventory().getContainerSize()==8,"vanilla capacity");
        h.assertTrue(villager.getBrain().getActiveActivities().size()>0,"vanilla brain inactive");
        h.assertTrue(player.isInvulnerableTo(h.getLevel().damageSources().generic()),"fake damage");
        h.assertTrue(!player.isCreative() && !player.isSpectator(),"unexpected privileges");
        h.assertTrue(player.getInventory().getContainerSize()==41,"player slots");
        h.assertTrue(probe.bag.size()+EquipmentSlot.values().length==41,"probe slots");
        h.assertTrue(probe.hurt(h.getLevel().damageSources().generic(),1) && probe.getHealth()<probe.getMaxHealth(),"damage");
        long start=probe.active();
        h.runAfterDelay(6, () -> {
            h.assertTrue(probe.active()-start==6,"actual entity ticks "+probe.active());
            h.assertTrue(probe.onGround(),"physical contact");
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void reloadIdentity(GameTestHelper h) {
        var mob = h.spawn(ProbeMob.type,2,2,2);
        mob.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        mob.bag.set(34,new ItemStack(Items.APPLE,5));
        var data = mob.saveWithoutId(new CompoundTag());
        var id = mob.identity();
        mob.discard();
        var loaded = ProbeMob.type.create(h.getLevel());
        loaded.load(data);
        h.assertTrue(h.getLevel().addFreshEntity(loaded),"respawn");
        h.assertTrue(loaded.identity().equals(id) && loaded.getId()!=mob.getId(),"identity");
        h.assertTrue(loaded.bag.get(34).getCount()==5 && loaded.getMainHandItem().is(Items.IRON_AXE),"slots");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void conversionRequiresExplicitIdentityTransfer(GameTestHelper h) {
        var v = h.spawnWithNoFreeWill(EntityType.VILLAGER,4,2,3);
        var id = v.getUUID();
        var z = v.convertTo(EntityType.ZOMBIE_VILLAGER,false);
        h.assertTrue(z!=null && v.isRemoved() && !id.equals(z.getUUID()), "unexpected vanilla identity");
        var cured = z.convertTo(EntityType.VILLAGER,false);
        h.assertTrue(cured!=null && z.isRemoved() && !id.equals(cured.getUUID()), "unexpected cure identity");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void deathDrops(GameTestHelper h) {
        var mob = h.spawn(ProbeMob.type,4,2,4);
        mob.bag.set(3,new ItemStack(Items.APPLE,5));
        mob.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.EMERALD));
        mob.hurt(h.getLevel().damageSources().generic(),1000);
        var center = new net.minecraft.core.BlockPos(4,2,4);
        h.assertTrue(!mob.isAlive() && mob.bag.get(3).isEmpty(),"death");
        h.assertItemEntityCountIs(Items.APPLE,center,3,5);
        h.assertItemEntityCountIs(Items.EMERALD,center,3,1);
        h.succeed();
    }

    @GameTest(template="lab")
    public static void dimensionTransfer(GameTestHelper h) {
        var mob = h.spawn(ProbeMob.type,4,2,4);
        var nether = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        h.runAfterDelay(3, () -> {
            var moved = (ProbeMob)mob.changeDimension(nether,new net.minecraftforge.common.util.ITeleporter(){});
            h.assertTrue(moved!=null && mob.isRemoved() && moved.identity().equals(mob.identity()),"dimension ID");
            h.assertTrue(moved.active()==mob.active(),"clock changed in transit");
            moved.discard();
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void duplicateAndDeath(GameTestHelper h) {
        var mob=h.spawn(ProbeMob.type,4,2,4);
        var data=mob.saveWithoutId(new CompoundTag());
        var duplicate=ProbeMob.type.create(h.getLevel());
        duplicate.load(data);
        duplicate.setUUID(UUID.randomUUID());
        h.assertTrue(!h.getLevel().addFreshEntity(duplicate),"second identity");
        mob.hurt(h.getLevel().damageSources().generic(),1000);
        mob.discard();
        var resurrected=ProbeMob.type.create(h.getLevel());
        resurrected.load(data);
        h.assertTrue(!h.getLevel().addFreshEntity(resurrected),"historical resurrection");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void temporaryPlayerExperience(GameTestHelper h) {
        var profile=new GameProfile(UUID.randomUUID(),"probe");
        var first=new FakePlayer(h.getLevel(),profile);
        first.giveExperiencePoints(5);
        var next=new FakePlayer(h.getLevel(),profile);
        h.assertTrue(first.totalExperience==5 && next.totalExperience==0,"XP scope changed");
        h.succeed();
    }
}

package dev.rebirth.beyondvillagers;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ServerTests {
    @GameTest(template="lab")
    public static void serverThread(GameTestHelper h) {
        h.assertTrue(h.getLevel().getServer().isSameThread(), "wrong thread");
        h.assertBlockPresent(Blocks.STONE, 1, 1, 1);
        h.succeed();
    }

    @GameTest(template="lab")
    public static void oneClockAcrossDimensions(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var clock = WorldClock.of(server);
        long start = clock.tick().value();
        h.getLevel().setDayTime(6000);
        h.runAfterDelay(4, () -> {
            h.assertTrue(clock.tick().value() == start+4, "calendar advanced simulation");
            var copy = WorldClock.read(clock.save(new net.minecraft.nbt.CompoundTag()));
            h.assertTrue(copy.world().equals(clock.world()) && copy.tick().equals(clock.tick()), "save");
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void hiddenChange(GameTestHelper h) {
        var level = h.getLevel();
        var id = new dev.rebirth.beyondvillagers.foundation.Identity.AgentId(
                WorldClock.of(level.getServer()).world(),java.util.UUID.randomUUID());
        var mob = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.VILLAGER,4,2,2);
        mob.setYRot(0);
        var wall = net.minecraft.core.BlockPos.containing(mob.getEyePosition()).south(2);
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var a = PerceptionGateway.corridor(mob,id,1);
        h.assertTrue(a.samples().size()==2, "must actually see the wall");
        level.setBlockAndUpdate(wall.south(), Blocks.CHEST.defaultBlockState());
        var b = PerceptionGateway.corridor(mob,id,1);
        h.assertTrue(a.reusableFor(b), "hidden geometry leaked");
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity)level.getBlockEntity(wall.south());
        chest.setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        h.assertTrue(a.equals(PerceptionGateway.corridor(mob,id,1)), "hidden inventory leaked");
        level.removeBlock(wall,false);
        h.assertTrue(!a.equals(PerceptionGateway.corridor(mob,id,1)), "visible change ignored");
        h.succeed();
    }
}

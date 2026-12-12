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
}

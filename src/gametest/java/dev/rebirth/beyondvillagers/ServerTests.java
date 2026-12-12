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
}

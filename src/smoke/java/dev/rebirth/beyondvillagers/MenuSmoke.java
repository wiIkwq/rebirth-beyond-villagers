package dev.rebirth.beyondvillagers;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RebirthBeyondVillagers.ID, value = Dist.CLIENT)
public final class MenuSmoke {
    private static final String WORLD = "rebirth_smoke";
    private static boolean opened;
    private static int waiting;
    private static int joined;

    @SubscribeEvent
    public static void check(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft client = Minecraft.getInstance();
        if (++waiting > 2400) {
            client.stop();
            throw new IllegalStateException("Smoke test timed out");
        }
        if (!opened && client.screen instanceof TitleScreen && client.getOverlay() == null) {
            System.out.println("REBIRTH_MENU_READY");
            if (!Files.isRegularFile(Path.of("saves", WORLD, ".disposable"))) {
                client.stop();
                return;
            }
            opened = true;
            client.createWorldOpenFlows().loadLevel(client.screen, WORLD);
        }
        if (opened && client.getSingleplayerServer() != null && client.level != null
                && client.player != null && ++joined == 20) {
            System.out.println("REBIRTH_INTEGRATED_JOINED");
            client.stop();
        }
    }
}

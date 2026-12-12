package dev.rebirth.beyondvillagers;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RebirthBeyondVillagers.ID, value = Dist.CLIENT)
public final class MenuSmoke {
    @SubscribeEvent
    public static void ready(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof TitleScreen) {
            System.out.println("REBIRTH_MENU_READY");
            Minecraft.getInstance().stop();
        }
    }
}

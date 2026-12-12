package dev.rebirth.beyondvillagers;

import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RebirthBeyondVillagers.ID)
public final class Smoke {
    @SubscribeEvent
    public static void stop(ServerStartedEvent event) {
        event.getServer().halt(false);
    }
}

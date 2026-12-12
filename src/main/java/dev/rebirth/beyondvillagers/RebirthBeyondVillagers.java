package dev.rebirth.beyondvillagers;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(RebirthBeyondVillagers.ID)
public final class RebirthBeyondVillagers {
    public static final String ID = "rebirth_beyond_villagers";
    private static final Logger LOG = LogUtils.getLogger();

    public RebirthBeyondVillagers() {
        MinecraftForge.EVENT_BUS.addListener(this::started);
        MinecraftForge.EVENT_BUS.addListener(WorldClock::advance);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void started(ServerStartedEvent event) {
        LOG.info("{} started on logical server", ID);
    }

    private void stopped(ServerStoppedEvent event) {
        LOG.info("{} stopped", ID);
    }
}

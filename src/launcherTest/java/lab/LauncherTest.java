package lab;

import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("rebirth_local_driver")
public final class LauncherTest {
    private int stage,elapsed,wait;
    public LauncherTest() {
        if (!Files.isRegularFile(Path.of(".disposable")) || !"true".equals(System.getProperty("rebirth.test"))) {
            throw new IllegalStateException("Only use in an isolated test directory");
        }
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }
    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(elapsed%100==0) System.out.println("DRIVER_SCREEN "+mc.screen+" "+mc.getOverlay());
        if(++elapsed>2400) throw new IllegalStateException("Timeout at "+stage+" "+mc.screen);
        if(wait-->0 || mc.getOverlay()!=null) return;
        if(stage==0 && mc.screen instanceof TitleScreen title) {
            System.out.println("DRIVER_MENU");
            stage++;
            CreateWorldScreen.openFresh(mc,title);
        } else if(stage==1 && mc.screen instanceof CreateWorldScreen create) {
            var ui=create.getUiState();
            ui.setName("RebirthA");
            ui.setAllowCheats(true);
            ui.setSeed("23456");
            ui.setWorldType(ui.getNormalPresetList().stream().filter(t->t.preset().is(WorldPresets.FLAT)).findFirst().orElseThrow());
            System.out.println("DRIVER_NEW "+ui.getTargetFolder());
            stage++;
            create.keyPressed(257,0,0);
        } else if(stage==2 && mc.player!=null && mc.level!=null) {
            System.out.println("DRIVER_JOIN");
            mc.stop();
        }
    }
}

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
        if (!opened || client.getSingleplayerServer()==null || client.level==null || client.player==null) return;
        joined++;
        var server=client.getSingleplayerServer();
        var playerId=client.player.getUUID();
        if(joined==20) {
            System.out.println("REBIRTH_INTEGRATED_JOINED");
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(playerId);
                var l=server.overworld();
                if(player==null || !Files.isRegularFile(server.getWorldPath(
                        net.minecraft.world.level.storage.LevelResource.ROOT).resolve(".disposable"))) return;
                server.getPlayerList().setAllowCheatsForAllPlayers(true);
                server.getPlayerList().sendPlayerPermissionLevel(player);
                l.setDayTime(1000);
                var pos=player.blockPosition();
                int x=pos.getX(),z=pos.getZ();
                for(int i=-6;i<=6;i++) for(int j=-2;j<=10;j++)
                    l.setBlockAndUpdate(new net.minecraft.core.BlockPos(x+i,-61,z+j),
                            net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());
                for(int i=-2;i<=2;i++) for(int j=0;j<3;j++)
                    l.setBlockAndUpdate(new net.minecraft.core.BlockPos(x+i,-60+j,z+7),
                            net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
                player.teleportTo(l,x+.5,-60,z+.5,0,3);
                var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l);
                v.moveTo(x+.5,-60,z+4.5,180,0);
                l.addFreshEntity(v);
                System.out.println("REBIRTH_COMMAND "+player.hasPermissions(2));
                server.getCommands().performPrefixedCommand(player.createCommandSourceStack(),"rebirth on");
            });
        }
        if(joined==84) {
            var f=DebugFrame.received;
            System.out.println("REBIRTH_FRAME "+f.entity()+" "+f.marks().size()+" "+f.hud());
            if(f.entity()<0 || f.marks().isEmpty()) throw new IllegalStateException("missing observer frame");
            shot(client,"observer.png");
            net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(79));
        }
        if(joined==100) {
            System.out.println("REBIRTH_MENU "+client.screen);
            if(client.screen==null || client.screen.children().size()!=16) throw new IllegalStateException("layer menu");
            shot(client,"layers.png");
            for(int i=0;i<14;i++) {
                var button=(net.minecraft.client.gui.components.Button)client.screen.children().get(i);
                if(!button.getMessage().getString().contains("✓")) button.onPress();
            }
            client.setScreen(null);
        }
        if(joined==120) {
            shot(client,"all.png");
            client.player.connection.sendCommand("rebirth hide");
        }
        if(joined==150) {
            if(DebugFrame.received.entity()!=-1) throw new IllegalStateException("hide failed");
            client.player.connection.sendCommand("rebirth show");
        }
        if(joined==180) {
            if(DebugFrame.received.entity()<0) throw new IllegalStateException("show failed");
            client.player.connection.sendCommand("rebirth off");
        }
        if(joined==210) {
            if(DebugFrame.received.entity()!=-1) throw new IllegalStateException("off failed");
            System.out.println("REBIRTH_OBSERVER_OK");
            client.stop();
        }
    }
    private static void shot(Minecraft client,String name) {
        net.minecraft.client.Screenshot.grab(client.gameDirectory,name,client.getMainRenderTarget(),
                msg->System.out.println("REBIRTH_CAPTURE "+msg.getString()));
    }
}

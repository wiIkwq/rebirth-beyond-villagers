package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.network.*;

/** Tracking-only presentation hint. No coordinates, rotation, plans or client requests. */
public final class Stride extends Event {
    private static final net.minecraftforge.network.simple.SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryBuild(RebirthBeyondVillagers.ID,"stride"),()->"1","1"::equals,"1"::equals);
    public final int id;
    public final UUID body;
    private Stride(int id,UUID body) { this.id=id; this.body=body; }
    static void register() {
        CHANNEL.registerMessage(0,Stride.class,(hint,out)->out.writeVarInt(hint.id).writeUUID(hint.body),
                in->new Stride(in.readVarInt(),in.readUUID()),(hint,ctx)->{
                    var context=ctx.get();
                    context.enqueueWork(()->{
                        if(context.getNetworkManager().isConnected()) MinecraftForge.EVENT_BUS.post(hint);
                    });
                    context.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(Villager v) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(()->v),new Stride(v.getId(),v.getUUID()));
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.perception.Echo;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class Hearing {
    private final ArrayDeque<Echo> recent=new ArrayDeque<>();
    private long tick=-1;
    private int attempts,accepted;
    List<Echo> since(long now) {
        recent.removeIf(e->now-e.time().value()>40);
        return List.copyOf(recent);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sound(PlayLevelSoundEvent e) {
        if (!(e.getLevel() instanceof ServerLevel l) || !l.getServer().isSameThread()
                || Residents.active.isEmpty() || e.getSound()==null || e.getSource()==null) return;
        Vec3 point;
        if (e instanceof PlayLevelSoundEvent.AtPosition p) point=p.getPosition();
        else if (e instanceof PlayLevelSoundEvent.AtEntity p) point=p.getEntity().position();
        else return;
        double range=Math.min(RebirthBeyondVillagers.hearingRange.get(),16*e.getNewVolume());
        if (!(range>0)) return;
        for (var a:Residents.active.values()) if(a.body.level()==l && a.body.isAlive() && a.body.isAddedToWorld()
                && a.body.getEyePosition().closerThan(point,range)) {
            a.hearing.receive(l,a.body.getEyePosition(),point,range,e.getSource().getName());
        }
    }

    private void receive(ServerLevel l,Vec3 from,Vec3 to,double range,String type) {
        var now=WorldClock.of(l.getServer()).tick();
        if (tick!=now.value()) { tick=now.value(); attempts=accepted=0; }
        // Logical audibility and traversal cost have separate limits.
        if(accepted>=4 || attempts>=16 || from.distanceTo(to)>range*.92) return;
        attempts++;
        int[] walls={0};
        BlockGetter.traverseBlocks(from,to,l,(level,p)->{
            if (!level.hasChunkAt(p)) { walls[0]=8; return true; }
            if (level.getBlockState(p).isSolidRender(level,p) && ++walls[0]>=4) return true;
            return null;
        },s->false);
        var d=to.subtract(from);
        double strength=(1-d.length()/range)*Math.pow(.55,walls[0]);
        if (!Double.isFinite(strength) || strength<.08) return;
        accepted++;
        int sector=Math.floorMod((int)Math.round(Math.atan2(d.z,d.x)*4/Math.PI),8);
        int band=1+(int)(d.length()/4)+Math.min(2,walls[0]);
        if(recent.size()==8) recent.removeFirst();
        recent.addLast(new Echo(type,sector,band,(int)Math.ceil(4*strength),now,Math.round(strength*10)*.1));
    }
}

package dev.rebirth.beyondvillagers.client;

import dev.rebirth.beyondvillagers.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Render scope only. Vanilla retains its tracking position, aim and interpolation targets. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID,value=Dist.CLIENT)
public final class StrideRenderer {
    private static final Map<Villager,StrideRenderer> walkers=new WeakHashMap<>();
    private int until,step=-1,lastMotion=-1;
    private float from,heading,weight;
    private boolean drawing;
    private float oldYaw,yaw,oldHead,head,oldBody,body,oldPitch,pitch;

    @SubscribeEvent public static void hint(Stride hint) {
        var level=Minecraft.getInstance().level;
        if(level==null || !(level.getEntity(hint.id) instanceof Villager v) || !v.getUUID().equals(hint.body)) return;
        walkers.computeIfAbsent(v,k->new StrideRenderer()).until=v.tickCount+16;
    }
    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut e) { walkers.clear(); }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void before(RenderLivingEvent.Pre<?,?> e) {
        if(!(e.getEntity() instanceof Villager v)) return;
        var pose=walkers.get(v);
        if(pose==null || pose.drawing) return;
        if(v.tickCount>pose.until || v.isPassenger() || v.isSleeping() || !v.isAlive()) { walkers.remove(v); return; }
        pose.apply(v);
    }
    private void apply(Villager v) {
        if(step!=v.tickCount) {
            step=v.tickCount;
            double x=v.getX()-v.xOld,z=v.getZ()-v.zOld;
            double squared=x*x+z*z;
            if(squared>=1e-4 && squared<=1) {
                float target=(float)Math.toDegrees(Math.atan2(-x,z));
                // On first contact the interpolated body may still face the pre-tracking pose.
                // There is no prior stride to interpolate from until a second sample arrives.
                from=lastMotion<0?target:lastMotion==step-1?heading:v.yBodyRotO;
                heading=from+Mth.clamp(Mth.wrapDegrees(target-from),-100f,100f);
                lastMotion=step;
                weight=1;
            } else if(lastMotion>=0 && step-lastMotion<=2) {
                from=heading;
                weight=(3-(step-lastMotion))/3f;
            } else weight=0;
        }
        if(weight==0) return;
        drawing=true;
        oldYaw=v.yRotO; yaw=v.getYRot(); oldPitch=v.xRotO; pitch=v.getXRot();
        oldBody=v.yBodyRotO; body=v.yBodyRot; oldHead=v.yHeadRotO; head=v.yHeadRot;
        v.yRotO=v.yHeadRotO=v.yBodyRotO=Mth.rotLerp(weight,oldBody,from);
        float current=Mth.rotLerp(weight,body,heading);
        v.setYRot(current);
        v.yBodyRot=v.yHeadRot=current;
        v.xRotO=oldPitch*(1-weight);
        v.setXRot(pitch*(1-weight));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void after(RenderLivingEvent.Post<?,?> e) {
        if(e.getEntity() instanceof Villager v) {
            var pose=walkers.get(v);
            if(pose!=null && pose.drawing) pose.restore(v);
        }
    }
    private void restore(Villager v) {
        v.yRotO=oldYaw; v.setYRot(yaw); v.xRotO=oldPitch; v.setXRot(pitch);
        v.yBodyRotO=oldBody; v.yBodyRot=body; v.yHeadRotO=oldHead; v.yHeadRot=head;
        drawing=false;
    }
}

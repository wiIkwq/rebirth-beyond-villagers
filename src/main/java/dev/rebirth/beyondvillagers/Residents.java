package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** Server thread only. The villager remains the sole owner of all vanilla data. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class Residents {
    static final Map<UUID,Residents> active=new LinkedHashMap<>();
    private static final String GUARD=RebirthBeyondVillagers.ID+"_temporary_pause";
    final Villager body;
    final AgentId id;
    boolean ticking;
    final Hearing hearing=new Hearing();

    private Residents(Villager v) {
        body=v;
        id=new AgentId(WorldClock.of(v.getServer()).world(),v.getUUID());
    }

    static Residents enable(Villager v) {
        if (!(v.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || v.getType()!=EntityType.VILLAGER || v.getClass()!=Villager.class
                || !v.isAlive() || v.isRemoved() || !v.isAddedToWorld() || v.isTrading()
                || v.isSleeping() || v.isNoAi() || active.containsKey(v.getUUID()) || active.size()>=512) return null;
        var agent=new Residents(v);
        active.put(v.getUUID(),agent);
        v.getNavigation().stop();
        return agent;
    }

    static void release(Villager v) {
        if (v.getPersistentData().getBoolean(GUARD)) {
            v.setNoAi(false);
            v.getPersistentData().remove(GUARD);
        }
    }

    void disable() {
        release(body);
        active.remove(id.id(),this);
    }

    // Suppress only the vanilla AI step. Restore before ordinary saves, including autosaves.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void before(LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel)) return;
        var resident=active.get(v.getUUID());
        if (resident==null || resident.body!=v) return;
        if (!v.isAlive() || v.isNoAi() || v.isTrading()) { resident.disable(); return; }
        v.getPersistentData().putBoolean(GUARD,true);
        v.setNoAi(true);
        resident.ticking=true;
    }

    @SubscribeEvent public static void end(TickEvent.LevelTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel)) return;
        for (var a:active.values()) if (a.ticking && a.body.level()==e.level) release(a.body);
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel() instanceof ServerLevel && e.getEntity() instanceof Villager v) release(v);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getLevel() instanceof ServerLevel && e.getEntity() instanceof Villager v) {
            var a=active.get(v.getUUID());
            if (a!=null && a.body==v) a.disable();
        }
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent e) {
        List.copyOf(active.values()).forEach(Residents::disable);
    }
}

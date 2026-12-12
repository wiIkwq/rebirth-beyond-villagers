package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

/** World-local identity index for the finite test population. Only deaths are persisted. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class ProbeRoster extends SavedData {
    private final Map<AgentId, ProbeMob> active=new HashMap<>();
    private final Set<UUID> dead=new HashSet<>();

    private static ProbeRoster of(ProbeMob entity) {
        var server=((ServerLevel)entity.level()).getServer();
        return server.overworld().getDataStorage().computeIfAbsent(ProbeRoster::read, ProbeRoster::new,
                RebirthBeyondVillagers.ID+"_probe_deaths");
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent e) {
        if (!(e.getEntity() instanceof ProbeMob mob)) return;
        var index=of(mob);
        var id=mob.identity();
        var old=index.active.get(id);
        boolean transfer=old!=null && old.inTransit && old.getUUID().equals(mob.getUUID())
                && old.level()!=mob.level();
        if (index.dead.contains(id.id()) || (old!=null && !old.isRemoved() && !transfer)) {
            e.setCanceled(true);
            return;
        }
        index.active.put(id,mob);
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getEntity() instanceof ProbeMob mob) of(mob).active.remove(mob.identity(),mob);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ProbeMob mob) {
            var index=of(mob);
            index.dead.add(mob.identity().id());
            index.setDirty();
            Lab.locks.revoke(mob.identity());
        }
    }

    @Override public CompoundTag save(CompoundTag out) {
        ListTag history=new ListTag();
        for (var id:dead) history.add(NbtUtils.createUUID(id));
        out.putInt("schema",1);
        out.put("history",history);
        return out;
    }

    static ProbeRoster read(CompoundTag in) {
        if (in.getInt("schema")!=1 || !in.contains("history",Tag.TAG_LIST))
            throw new IllegalArgumentException("Invalid death record");
        var index=new ProbeRoster();
        for (var tag:in.getList("history",Tag.TAG_INT_ARRAY)) index.dead.add(NbtUtils.loadUUID(tag));
        return index;
    }
}

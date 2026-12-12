package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Clocks.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/** Disposable test entity. No spawn rules, renderer, autonomous goals or production registry entries. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ProbeMob extends PathfinderMob {
    static EntityType<ProbeMob> type;
    private static final String KEY = RebirthBeyondVillagers.ID;
    // Equipment supplies the selected hotbar slot, offhand and armor. 27 + 8 other slots.
    final NonNullList<ItemStack> bag = NonNullList.withSize(35,ItemStack.EMPTY);
    private AgentId identity;
    boolean executing, quarantined;
    private AgentTime time = new AgentTime(0,new SimulationTick(0));

    public ProbeMob(EntityType<? extends PathfinderMob> type, Level level) {
        super(type,level);
        setPersistenceRequired();
        for (var slot : EquipmentSlot.values()) setGuaranteedDrop(slot);
        if (level instanceof ServerLevel server)
            identity = new AgentId(WorldClock.of(server.getServer()).world(), UUID.randomUUID());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        var id = ResourceLocation.tryBuild(KEY,"probe");
        event.register(Registries.ENTITY_TYPE,id,() -> type = EntityType.Builder
                .<ProbeMob>of(ProbeMob::new, MobCategory.CREATURE).sized(0.6f,1.95f).build(id.toString()));
    }
    @SubscribeEvent public static void attributes(EntityAttributeCreationEvent event) {
        event.put(type, Mob.createMobAttributes().build());
    }

    AgentId identity() { return identity; }
    long active() { return time.active(); }

    @Override public void tick() {
        if (level() instanceof ServerLevel server && isAlive())
            time = time.step(WorldClock.of(server.getServer()).tick());
        super.tick();
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        var data = new CompoundTag();
        data.putInt("v",1);
        data.putUUID("world",identity.world());
        data.putUUID("id",identity.id());
        data.putLong("active",time.active());
        data.putLong("last",time.last().value());
        ContainerHelper.saveAllItems(data,bag);
        tag.put(KEY,data);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        var data = tag.getCompound(KEY);
        if (data.getInt("v") != 1 || !identity.world().equals(data.getUUID("world"))
                || !data.contains("active",Tag.TAG_LONG) || !data.contains("last",Tag.TAG_LONG)
                || !data.contains("Items",Tag.TAG_LIST)) throw new IllegalArgumentException("unsupported probe");
        identity = new AgentId(identity.world(),data.getUUID("id"));
        time = new AgentTime(data.getLong("active"),new SimulationTick(data.getLong("last")));
        bag.clear();
        ContainerHelper.loadAllItems(data,bag);
    }

    @Override protected void dropCustomDeathLoot(DamageSource cause,int looting,boolean byPlayer) {
        super.dropCustomDeathLoot(cause,looting,byPlayer);
        for (var item : bag) if (!item.isEmpty()) spawnAtLocation(item);
        bag.clear();
    }

    boolean inTransit;
    @Override public Entity changeDimension(ServerLevel dest,net.minecraftforge.common.util.ITeleporter portal) {
        if (inTransit || executing || !isAlive()) return null;
        inTransit=true;
        try { return super.changeDimension(dest,portal); }
        finally { inTransit=false; }
    }
}

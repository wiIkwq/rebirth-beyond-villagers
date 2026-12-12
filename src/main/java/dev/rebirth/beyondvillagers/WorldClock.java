package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;

public final class WorldClock extends SavedData {
    private static final String KEY = RebirthBeyondVillagers.ID + "_clock";
    private final UUID world;
    private SimulationTick tick;

    private WorldClock(UUID world, long count) {
        this.world = world;
        tick = new SimulationTick(count);
    }

    public UUID world() { return world; }
    public SimulationTick tick() { return tick; }

    public static WorldClock of(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("server thread required");
        return server.overworld().getDataStorage().computeIfAbsent(WorldClock::read,
                () -> new WorldClock(UUID.randomUUID(), 0), KEY);
    }

    static void advance(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var data = of(event.getServer());
        data.tick = data.tick.next();
        data.setDirty();
    }

    static WorldClock read(CompoundTag tag) {
        if (tag.getInt("schema") != 1 || !tag.hasUUID("world") || !tag.contains("tick", Tag.TAG_LONG))
            throw new IllegalStateException("Unsupported world clock");
        return new WorldClock(tag.getUUID("world"), tag.getLong("tick"));
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema", 1);
        tag.putUUID("world", world);
        tag.putLong("tick", tick.value());
        return tag;
    }
}

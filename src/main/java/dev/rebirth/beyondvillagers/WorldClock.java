package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.UUID;
import java.nio.file.Files;
import net.minecraft.world.level.storage.LevelResource;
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
        var clock=lookup(server);
        if (clock.world==null) throw new IllegalStateException("Clock quarantined");
        return clock;
    }

    private static WorldClock lookup(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("server thread required");
        // DimensionDataStorage can report a failed read as absent. Never overwrite that file.
        return server.overworld().getDataStorage().computeIfAbsent(WorldClock::read, () -> {
            var path=server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY+".dat");
            if (Files.notExists(path,java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    && Files.notExists(path.resolveSibling(RebirthBeyondVillagers.ID),java.nio.file.LinkOption.NOFOLLOW_LINKS)) return new WorldClock(UUID.randomUUID(),0);
            com.mojang.logging.LogUtils.getLogger().error("Rebirth clock disabled: unreadable {}",path);
            return new WorldClock(null,0);
        }, KEY);
    }

    static boolean available(MinecraftServer server) { return lookup(server).world!=null; }

    static void advance(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var data = lookup(event.getServer());
        if (data.world==null) return;
        data.tick = data.tick.next();
        data.setDirty();
    }

    static WorldClock read(CompoundTag tag) {
        if (tag.getInt("schema") != 1 || !tag.hasUUID("world") || !tag.contains("tick", Tag.TAG_LONG)
                || tag.getLong("tick")<0 || tag.getLong("tick")==Long.MAX_VALUE)
            throw new IllegalStateException("Unsupported world clock");
        return new WorldClock(tag.getUUID("world"), tag.getLong("tick"));
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (world==null) throw new IllegalStateException("Clock quarantined");
        tag.putInt("schema", 1);
        tag.putUUID("world", world);
        tag.putLong("tick", tick.value());
        return tag;
    }
}

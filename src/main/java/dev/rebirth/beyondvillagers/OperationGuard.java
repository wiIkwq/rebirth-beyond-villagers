package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Reservations.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.world.level.storage.LevelResource;

/** One outstanding file per agent. No interpretation of an old file can grant a retry. */
final class OperationGuard {
    private static final Reservations slots=new Reservations(2048);
    private static final java.util.concurrent.Semaphore capacity=new java.util.concurrent.Semaphore(64);
    private final Path file;
    private final Token lease;
    private final CompletableFuture<Boolean> written;
    private boolean closed;

    private OperationGuard(Path file,Token lease,String text) {
        this.file=file;
        this.lease=lease;
        written=CompletableFuture.supplyAsync(()->{
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file,text,StandardOpenOption.CREATE_NEW,StandardOpenOption.SYNC);
                return true;
            } catch(java.io.IOException ex) { return false; }
        },net.minecraft.Util.ioPool());
    }

    static OperationGuard begin(BodyAction action,SimulationTick now,long revision,UUID goal) {
        var owner=action.owner.id;
        var level=action.area.level();
        String name=level.dimension().location()+"/"+(action.loose==null?action.target.asLong():action.loose.getUUID());
        var key=new AgentId(owner.world(),UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)));
        var keys=Map.of(new Slot(owner,0),revision,new Slot(key,1),revision);
        if(!capacity.tryAcquire()) return null;
        var token=slots.acquire(owner,keys,now,280);
        if(token.isEmpty()) { capacity.release(); return null; }
        var path=level.getServer().getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve(RebirthBeyondVillagers.ID).resolve(owner.id()+".pending");
        String text="1 "+owner.world()+" "+owner.id()+" "+goal+" "+action.operation+" "+revision+" "+name+" "+action.step;
        return new OperationGuard(path,token.get(),text);
    }

    boolean waiting() { return !written.isDone(); }
    boolean ready(SimulationTick now) {
        return !closed && written.getNow(false) && now.value()<lease.deadline();
    }
    boolean consume(AgentId owner,SimulationTick now) {
        return ready(now) && lease.owner().equals(owner) && slots.consume(lease,lease.revisions(),now);
    }
    void finish(boolean uncertain) {
        if(closed) return;
        closed=true;
        slots.revoke(lease.owner());
        written.whenCompleteAsync((ok,error)->{
            try {
                if(!uncertain && Boolean.TRUE.equals(ok)) Files.delete(file);
            } catch(java.io.IOException ex) {
                com.mojang.logging.LogUtils.getLogger().error("Pending operation requires reconciliation",ex);
            } finally { capacity.release(); }
        },net.minecraft.Util.ioPool());
    }
}

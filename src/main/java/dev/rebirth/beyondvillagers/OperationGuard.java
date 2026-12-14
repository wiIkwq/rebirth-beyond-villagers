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
    // One writer per live activation. A new activation cannot adopt any prior file.
    static final class Journal {
        private CompletableFuture<Boolean> tail=CompletableFuture.completedFuture(true);
        private boolean started;
        CompletableFuture<Boolean> append(Path path,String record) {
            boolean first=!started;
            started=true;
            tail=tail.thenApplyAsync(ok->ok && write(path,first,record+"\n"),
                    net.minecraft.Util.ioPool()).exceptionally(error->false);
            return tail;
        }
        private static boolean write(Path path,boolean first,String line) {
            try {
                if(first) Files.createDirectories(path.getParent());
                else if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                        || Files.size(path)+line.getBytes(StandardCharsets.UTF_8).length>1048576) return false;
                Files.writeString(path,line,first?StandardOpenOption.CREATE_NEW:StandardOpenOption.APPEND,
                        StandardOpenOption.SYNC,LinkOption.NOFOLLOW_LINKS);
                return true;
            } catch(java.io.IOException | SecurityException ex) { return false; }
        }
    }
    private final Path file;
    private final Token lease;
    private final Journal journal;
    private final UUID operation;
    private final CompletableFuture<Boolean> written;
    private CompletableFuture<Boolean> closed;

    private OperationGuard(Journal journal,Path file,Token lease,UUID operation,String text) {
        this.file=file;
        this.lease=lease;
        this.journal=journal;
        this.operation=operation;
        written=journal.append(file,text);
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
        String text="2 INTENT "+owner.world()+" "+owner.id()+" "+goal+" "+action.operation+" "+revision+" "+name+" "+action.step;
        return new OperationGuard(action.owner.journal,path,token.get(),action.operation,text);
    }

    boolean waiting() { return !written.isDone(); }
    boolean ready(SimulationTick now) {
        return closed==null && written.getNow(false) && now.value()<lease.deadline();
    }
    boolean consume(AgentId owner,SimulationTick now) {
        return ready(now) && lease.owner().equals(owner) && slots.consume(lease,lease.revisions(),now);
    }
    CompletableFuture<Boolean> finish(boolean uncertain) {
        if(closed==null) {
            slots.revoke(lease.owner());
            closed=journal.append(file,(uncertain?"UNCERTAIN ":"CLOSED ")+operation);
            if(uncertain) journal.tail=CompletableFuture.completedFuture(false);
            closed.whenComplete((ok,error)->{
                capacity.release();
                if(!Boolean.TRUE.equals(ok)) com.mojang.logging.LogUtils.getLogger()
                        .warn("Journal unavailable or pre-existing. Reconciliation required.");
            });
        }
        return closed;
    }
}

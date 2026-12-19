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
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.server.MinecraftServer;
import dev.rebirth.beyondvillagers.GuardFile.Snapshot;

/** One outstanding file per agent. No interpretation of an old file can grant a retry. */
final class OperationGuard {
    private static Reservations slots=new Reservations(2048);
    private static final java.util.concurrent.Semaphore capacity=new java.util.concurrent.Semaphore(64);
    private static final String SEAL=RebirthBeyondVillagers.ID+"_checkpoint";
    // Disabled residents can still be saved. Never retain an unloaded body for this.
    private static final Map<Villager,Journal> journals=new WeakHashMap<>();
    // Lifetime of a body can be shorter than a world session. A worker already
    // inside publication retains the path until completion. Re-entry never waits.
    private static final Set<Path> writing=ConcurrentHashMap.newKeySet();
    static boolean available(Villager body) { return !writing.contains(file(body)); }
    static Journal journal(Villager body) {
        return journals.computeIfAbsent(body,k->new Journal(dependenciesMatch(k),k.getPersistentData().getCompound(GoalCheckpoint.KEY).hasUUID("operation")));
    }
    static void retire(Villager body) {
        Journal old=journals.remove(body);
        if(old!=null) old.retire();
    }

    private static final String DEPENDENCIES=SEAL+"_dependencies";
    private static String dependencies(Villager v,String nonce,long tick) {
        var data=v.getPersistentData();
        var text=new StringBuilder(nonce).append('|').append(tick).append('|').append(snapshot(v).owner());
        // Project only durable knowledge, commitment and debt. Never feed this
        // recovery proof to perception or rebuild a record from it.
        for(String key:new TreeSet<>(data.getAllKeys())) {
            if(key.equals(GoalCheckpoint.KEY) || key.startsWith(IndividualMemory.KEY)
                    || key.startsWith(RebirthBeyondVillagers.ID+"_maintenance_")
                    || key.equals(RebirthBeyondVillagers.ID+"_active_time"))
                text.append('|').append(key).append('=').append(data.get(key));
        }
        return "v4-"+GuardFile.hash(text.toString()).substring(0,33);
    }
    private static boolean dependenciesMatch(Villager v) {
        var data=v.getPersistentData();
        String token=data.getString(SEAL);
        if(!data.contains(DEPENDENCIES)) return !token.startsWith("v4-")
                && (!data.contains(SEAL) || !token.isEmpty());
        var proof=data.getCompound(DEPENDENCIES);
        long tick=proof.getLong("tick");
        return proof.getInt("schema")==1 && proof.hasUUID("nonce") && proof.contains("tick",4)
                && tick>=0 && tick<=WorldClock.of(v.getServer()).tick().value()
                && token.equals(dependencies(v,proof.getUUID("nonce").toString(),tick));
    }
    private static void seal(Villager v) {
        var proof=new net.minecraft.nbt.CompoundTag();
        var nonce=UUID.randomUUID();
        long tick=WorldClock.of(v.getServer()).tick().value();
        proof.putInt("schema",1);
        proof.putUUID("nonce",nonce);
        proof.putLong("tick",tick);
        v.getPersistentData().put(DEPENDENCIES,proof);
        v.getPersistentData().putString(SEAL,dependencies(v,nonce.toString(),tick));
    }
    // Rotate on server shutdown only. Workers hold a shared permit from
    // BEFORE opening the file through rename/fsync. Never wait in a tick.
    private static final java.util.concurrent.locks.ReentrantReadWriteLock io=
            new java.util.concurrent.locks.ReentrantReadWriteLock();
    private static volatile Object session=new Object();
    static void reset() {
        session=null;
        journals.clear();
        slots=new Reservations(2048);
        try {
            if(io.writeLock().tryLock(5,TimeUnit.SECONDS)) {
                try { session=new Object(); }
                finally { io.writeLock().unlock(); }
            } else com.mojang.logging.LogUtils.getLogger().error("Previous journal I/O still active. Writes disabled");
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static final String ESCROW=RebirthBeyondVillagers.ID+"_escrow";
    static boolean isolated(Villager v) { return v.getPersistentData().contains(ESCROW); }

    static boolean validCustody(Villager v,UUID world) {
        if(!isolated(v)) return true;
        var tag=v.getPersistentData().getCompound(ESCROW).copy();
        var digest=tag.getString("digest");
        tag.remove("digest");
        return tag.getInt("schema")==1 && tag.hasUUID("agent") && tag.getUUID("agent").equals(v.getUUID())
                && tag.hasUUID("world") && tag.getUUID("world").equals(world) && tag.hasUUID("operation")
                && tag.contains("stack",10) && digest.equals(GuardFile.hash(tag.toString()));
    }

    static void retain(BodyAction action,net.minecraft.world.item.ItemStack stack) {
        var v=action.body;
        if(stack.isEmpty()) throw new IllegalStateException("Empty escrow transfer");
        if(isolated(v)) {
            var existing=v.getPersistentData().getCompound(ESCROW).copy();
            if(!validCustody(v,action.owner.id.world()) || !action.operation.equals(existing.getUUID("operation")))
                throw new IllegalStateException("Invalid escrow transfer");
            var rest=existing.getList("additional",10);
            if(rest.size()>=40) throw new IllegalStateException("Proxy capacity");
            rest.add(stack.save(new net.minecraft.nbt.CompoundTag()));
            existing.put("additional",rest);
            existing.remove("digest");
            existing.putString("digest",GuardFile.hash(existing.toString()));
            v.getPersistentData().put(ESCROW,existing);
            stack.setCount(0);
            return;
        }
        var tag=new net.minecraft.nbt.CompoundTag();
        tag.putInt("schema",1);
        tag.putUUID("agent",v.getUUID());
        tag.putUUID("world",action.owner.id.world());
        tag.putUUID("operation",action.operation);
        tag.put("stack",stack.save(new net.minecraft.nbt.CompoundTag()));
        tag.putString("digest",GuardFile.hash(tag.toString()));
        v.getPersistentData().put(ESCROW,tag);
        stack.setCount(0); // sole durable owner is now the entity's quarantined NBT
    }
    private static Snapshot snapshot(Villager v) {
        var owner=WorldClock.of(v.getServer()).world()+"/"+v.getUUID()+"/"+v.level().dimension().location();
        var data=new StringBuilder();
        var bag=v.getInventory();
        for(int i=0;i<bag.getContainerSize();i++)
            data.append(bag.getItem(i).save(new net.minecraft.nbt.CompoundTag())).append('|');
        data.append(v.getMainHandItem().save(new net.minecraft.nbt.CompoundTag()));
        // Preserve the previous digest for an empty offhand. Include a tool returned there.
        if(!v.getOffhandItem().isEmpty())
            data.append("|offhand=").append(v.getOffhandItem().save(new net.minecraft.nbt.CompoundTag()));
        if(isolated(v)) data.append("|escrow=").append(v.getPersistentData().get(ESCROW));
        return new Snapshot(owner,v.getPersistentData().getString(SEAL),GuardFile.hash(data.toString()));
    }
    private static Path file(Villager v) {
        return v.getServer().getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve(RebirthBeyondVillagers.ID).resolve(v.getUUID()+".pending");
    }
    static CompletableFuture<GuardFile.Review> review(Villager v) {
        var path=file(v);
        var now=snapshot(v);
        var journal=journal(v);
        if(!journal.dependenciesValid)
            return CompletableFuture.completedFuture(new GuardFile.Review(false,"DEPENDENCY_MISMATCH"));
        if(!capacity.tryAcquire()) return CompletableFuture.completedFuture(new GuardFile.Review(false,"BUSY"));
        return CompletableFuture.supplyAsync(()->{
            try {
                var report=GuardFile.review(path,now);
                if(journal.historyExpected && report.summary().equals("NO_JOURNAL"))
                    return new GuardFile.Review(false,"MISSING_HISTORY");
                return journal.current()?report:new GuardFile.Review(false,"STALE_OWNER");
            } finally { capacity.release(); }
        },net.minecraft.Util.ioPool());
    }

    static final class Journal {
        private CompletableFuture<Boolean> tail=CompletableFuture.completedFuture(true);
        private final Object generation=session;
        private final boolean dependenciesValid;
        private volatile boolean retired;
        private final boolean historyExpected;
        Journal() { this(true,false); }
        private Journal(boolean valid,boolean expected) { dependenciesValid=valid; historyExpected=expected; }
        void retire() { retired=true; }
        boolean current() { return !retired && generation!=null && generation==session; }
        boolean valid() { return current() && dependenciesValid; }
        private boolean started,open;
        private boolean write(Path path,boolean first,String line,Snapshot proof) {
            io.readLock().lock();
            try {
                if(!writing.add(path)) return false;
                try {
                    synchronized(GuardFile.class) {
                        if(first && historyExpected && (proof==null || proof.token().isEmpty())) return false;
                        return valid() && cursor.append(path,first,line,proof);
                    }
                } finally { writing.remove(path); }
            }
            finally { io.readLock().unlock(); }
        }
        boolean started() { return started; }
        boolean idle() { return valid() && !open && tail.getNow(false); }
        private final GuardFile.Cursor cursor=new GuardFile.Cursor();
        private Path path;
        private Snapshot previous;
        CompletableFuture<Boolean> append(Path path,String record) {
            boolean first=!started;
            started=true;
            String line=record+"\n";
            var proof=previous;
            tail=tail.thenApplyAsync(ok->ok && write(path,first,line,proof),
                    net.minecraft.Util.ioPool()).exceptionally(error->false);
            return tail;
        }
    }
    // Only the normal stopping event, after all executors have been cancelled.
    // No waits in a game tick. An unsealed journal remains quarantined on restart.
    static void checkpoint(MinecraftServer server) {
        var saving=new LinkedHashMap<Journal,Snapshot>();
        try {
            var entries=new HashMap<>(journals);
            CompletableFuture.allOf(entries.values().stream().map(j->j.tail)
                    .toArray(CompletableFuture[]::new)).get(5,TimeUnit.SECONDS);
            entries.forEach((v,j)->{
                if(!j.valid() || isolated(v) || j.path==null || j.open || !j.tail.getNow(false) || !v.isAlive()
                        || !v.isAddedToWorld() || v.getServer()!=server || !j.path.equals(file(v))
                        || !j.previous.owner().equals(snapshot(v).owner())) return;
                seal(v);
                saving.put(j,snapshot(v));
            });
            if(saving.isEmpty() || !server.saveEverything(true,true,true)) return;
            saving.forEach((j,proof)->{
                if(!GuardFile.checkpoint(j.path,proof,j.cursor.fingerprint()))
                    com.mojang.logging.LogUtils.getLogger().warn("Unsealed operation journal, review required");
            });
        } catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch(ExecutionException | TimeoutException | RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Checkpoint incomplete, review required",ex);
        }
    }
    private final Path file;
    private final Token lease;
    private final Journal journal;
    private final UUID operation;
    private final Snapshot initial;
    private boolean consumed;
    private final BodyAction action;
    private final CompletableFuture<Boolean> written;
    private CompletableFuture<Boolean> closed;

    private OperationGuard(Journal journal,Path file,Token lease,BodyAction action,String text,Snapshot initial) {
        this.initial=initial;
        this.file=file;
        this.lease=lease;
        this.journal=journal;
        this.action=action;
        this.operation=action.operation;
        journal.open=true;
        journal.path=file;
        written=journal.append(file,text);
    }

    static OperationGuard begin(BodyAction action,SimulationTick now,long revision,UUID goal) {
        if(isolated(action.body) || session==null || !action.owner.journal.valid() || action.owner.journal.open || !action.valid()) return null;
        var owner=action.owner.id;
        var level=action.area.level();
        String name=level.dimension().location()+"/"+(action.loose==null?action.target.asLong():action.loose.getUUID());
        var key=new AgentId(owner.world(),UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)));
        var keys=Map.of(new Slot(owner,0),revision,new Slot(key,1),revision);
        var before=snapshot(action.body);
        if(!capacity.tryAcquire()) return null;
        var token=slots.acquire(owner,keys,now,280);
        if(token.isEmpty()) { capacity.release(); return null; }
        var journal=action.owner.journal;
        if(!journal.started) journal.previous=before;
        String text="3 INTENT "+before.owner()+" "+goal+" "+action.operation+" "+revision+" "+name
                +" "+action.target.asLong()+" "+before.inventory()+" "+action.step.action()+" "+action.step.object().key();
        return new OperationGuard(journal,file(action.body),token.get(),action,text,before);
    }

    boolean waiting() { return !written.isDone(); }
    boolean ready(SimulationTick now) {
        return closed==null && !consumed && journal.valid()
                && written.getNow(false) && slots.current(lease,lease.revisions(),now);
    }
    boolean admit(BodyAction step,SimulationTick now) {
        return action==step && ready(now) && initial.equals(snapshot(action.body));
    }
    boolean consume(AgentId owner,SimulationTick now) {
        if(!ready(now) || !lease.owner().equals(owner)) return false;
        consumed=true; // Keep both physical locks until the callback has returned.
        return true;
    }
    CompletableFuture<Boolean> finish(boolean uncertain) {
        if(closed==null) {
            slots.release(lease);
            closed=journal.append(file,(uncertain?"UNCERTAIN ":"CLOSED ")+operation+" "
                    +snapshot(action.body).inventory()+" "+action.state);
            journal.open=false;
            if(uncertain) journal.tail=closed.thenApply(ok->false);
            closed.whenComplete((ok,error)->{
                capacity.release();
                if(!Boolean.TRUE.equals(ok)) com.mojang.logging.LogUtils.getLogger()
                        .warn("Journal unavailable or pre-existing. Reconciliation required.");
            });
        }
        return closed;
    }
}

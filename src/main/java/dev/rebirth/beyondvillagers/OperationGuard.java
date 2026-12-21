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
import dev.rebirth.beyondvillagers.GuardFile.Publication;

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
    enum Gate { READY, QUEUED, WRITING, RETIRED, QUARANTINED }
    static Gate gate(Villager body) {
        if(session==null) return Gate.RETIRED;
        if(writing.contains(file(body))) return Gate.WRITING;
        var prior=journals.get(body);
        if(prior==null) return Gate.READY;
        if(!prior.current()) return Gate.RETIRED;
        if(prior.open || !prior.tail.isDone()) return Gate.QUEUED;
        return prior.idle()?Gate.READY:Gate.QUARANTINED;
    }
    static boolean available(Villager body) {
        // Inspection and custody reconciliation remain possible in quarantine.
        return switch(gate(body)) {
            case READY, QUARANTINED -> true;
            case QUEUED, WRITING, RETIRED -> false;
        };
    }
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

    static final int RECOVERY_PERIOD=20;
    static final String ESCROW=RebirthBeyondVillagers.ID+"_escrow";
    static boolean isolated(Villager v) { return v.getPersistentData().contains(ESCROW); }

    static boolean validCustody(Villager v,UUID world) {
        if(!isolated(v)) return true;
        var tag=v.getPersistentData().getCompound(ESCROW).copy();
        var digest=tag.getString("digest");
        tag.remove("digest");
        return (tag.getInt("schema")==1 || tag.getInt("schema")==2) && tag.hasUUID("agent") && tag.getUUID("agent").equals(v.getUUID())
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
        tag.putInt("schema",2);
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
        try {
            return CompletableFuture.supplyAsync(()->{
                try {
                    var report=GuardFile.review(path,now);
                    if(journal.historyExpected && report.summary().equals("NO_JOURNAL"))
                        return new GuardFile.Review(false,"MISSING_HISTORY");
                    return journal.current()?report:new GuardFile.Review(false,"STALE_OWNER");
                } finally { capacity.release(); }
            },net.minecraft.Util.ioPool());
        } catch(RejectedExecutionException stopped) {
            capacity.release();
            return CompletableFuture.completedFuture(new GuardFile.Review(false,"STALE_OWNER"));
        }
    }

    static final class Journal {
        private CompletableFuture<Publication> tail=CompletableFuture.completedFuture(Publication.COMPLETED);
        private final Object generation=session;
        private final boolean dependenciesValid;
        private volatile boolean retired;
        private final boolean historyExpected;
        Journal() { this(true,false); }
        private Journal(boolean valid,boolean expected) { dependenciesValid=valid; historyExpected=expected; }
        void retire() { retired=true; }
        boolean current() { return !retired && generation!=null && generation==session; }
        boolean valid() { return current() && dependenciesValid; }
        volatile long intentNs,finishNs,admissionNs,intents,results;
        private boolean open;
        // null before the first request. Cancellation detaches the delivery,
        // never the publication verdict. RELEASE without a result stays locked.
        private CompletableFuture<Publication> recovery;
        private long nextRecovery=-1;
        boolean delivering() { return delivery!=null; }
        private boolean mayRecover() {
            return recovery==null || recovery.getNow(null)==Publication.DEFERRED;
        }
        private Delivery delivery;
        private CompletableFuture<Publication> transfer(Path file,GuardFile.Transfer request,String result) {
            try {
                recovery=CompletableFuture.supplyAsync(()->{
                    io.readLock().lock();
                    try {
                        if(!writing.add(file)) return Publication.CONFLICT;
                        try {
                            synchronized(GuardFile.class) {
                                return valid()?GuardFile.publishTransfer(file,request,result):Publication.STALE;
                            }
                        } finally { writing.remove(file); }
                    } finally { io.readLock().unlock(); }
                },net.minecraft.Util.ioPool()).exceptionally(error->Publication.UNKNOWN);
            } catch(RejectedExecutionException stopped) {
                recovery=CompletableFuture.completedFuture(Publication.STALE);
            }
            tail=recovery.thenApply(ok->Publication.EFFECT_UNKNOWN); // never promote the original operation
            return recovery;
        }
        private Publication write(Path path,String line,Snapshot proof,String evidence) {
            io.readLock().lock();
            try {
                if(!writing.add(path)) return Publication.CONFLICT;
                try {
                    synchronized(GuardFile.class) {
                        if(!valid()) return Publication.STALE;
                        boolean first=!started();
                        if(first && historyExpected && (proof==null || proof.token().isEmpty()))
                            return Publication.CONFLICT;
                        return cursor.publishRecord(path,first,line,proof,evidence);
                    }
                } finally { writing.remove(path); }
            }
            finally { io.readLock().unlock(); }
        }
        boolean started() { return cursor.fingerprint()!=null; }
        boolean idle() { return valid() && !open && tail.getNow(Publication.UNKNOWN).reusable(); }
        private final GuardFile.Cursor cursor=new GuardFile.Cursor();
        private Path path;
        private Snapshot previous;
        CompletableFuture<Boolean> append(Path path,String record) {
            return publish(path,record,null,false).thenApply(Publication::durable);
        }
        private CompletableFuture<Publication> publish(Path path,String record,String evidence,boolean terminal) {
            String line=record+"\n";
            var proof=previous;
            long submitted=System.nanoTime();
            tail=tail.thenApplyAsync(prior->{
                // Cancellation can enqueue a close before the INTENT worker returns.
                // Propagate its refusal unchanged, without publishing a phantom pair.
                if(terminal && prior!=Publication.INTENT) return prior;
                if(!terminal && !prior.reusable()) return Publication.CONFLICT;
                long start=System.nanoTime();
                var success=write(path,line,proof,evidence);
                long done=System.nanoTime();
                if(line.startsWith("3 INTENT ")) {
                    intentNs+=done-start;
                    admissionNs+=done-submitted;
                    intents++;
                } else {
                    finishNs+=done-start;
                    results++;
                }
                return success;
            },net.minecraft.Util.ioPool()).exceptionally(error->Publication.UNKNOWN);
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
                if(!j.idle() || !j.started() || isolated(v) || j.path==null || !v.isAlive()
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
    private static final class Delivery {
        final Path path;
        final GuardFile.Transfer request;
        final int[] slots;
        final Token token;
        final Snapshot before;
        final CompletableFuture<Publication> written;
        Delivery(Path path,GuardFile.Transfer request,int[] slots,Token token,Snapshot before,CompletableFuture<Publication> written) {
            this.path=path;
            this.request=request;
            this.slots=slots;
            this.token=token;
            this.before=before;
            this.written=written;
        }
    }

    static void cancelDelivery(Journal journal) {
        var delivery=journal.delivery;
        if(delivery!=null) {
            journal.delivery=null;
            slots.release(delivery.token);
            delivery.written.whenComplete((ok,error)->capacity.release());
        }
    }

    // No background actor. Only a live, enabled resident may discharge its own
    // proven custody. No merges, drops, execution rights or partial reservation.
    static void drain(Residents a,SimulationTick now) {
        Journal journal=a.journal;
        Villager v=a.body;
        if(journal.delivery!=null) {
            var delivery=journal.delivery;
            if(!delivery.written.isDone()) return;
            journal.delivery=null;
            try {
                if(delivery.written.getNow(null)!=Publication.RELEASE) { capacity.release(); return; }
                boolean confirmed=false;
                try {
                    if(journal.valid() && slots.consume(delivery.token,delivery.token.revisions(),now)
                            && eligible(a) && delivery.before.equals(snapshot(v))
                            && delivery.request.digest().equals(v.getPersistentData().getCompound(ESCROW).getString("digest")))
                        confirmed=Custody.deliver(a,delivery.slots);
                } finally {
                    try {
                        String result=delivery.request.result(confirmed,snapshot(v).inventory());
                        journal.transfer(delivery.path,delivery.request,result).whenComplete((ok,error)->capacity.release());
                    } catch(RuntimeException failure) {
                        capacity.release();
                        throw failure;
                    }
                }
            } finally { slots.release(delivery.token); }
            return;
        }
    }

    static int recoveryBudget(long tick,boolean permitNeeded) {
        // BUSY lasts until the actual next evaluation. Do not lend the last
        // permit back to recovery just because the scheduling phase changed.
        int leave=(permitNeeded || (tick/RECOVERY_PERIOD)%2==0)?1:0;
        return Math.max(0,capacity.availablePermits()-leave);
    }

    // Keep one due time per journal. Rebuild a request only on its actual turn.
    static void considerRecovery(Residents a,SimulationTick now) {
        Journal journal=a.journal;
        Villager v=a.body;
        if(journal.delivery!=null || !journal.mayRecover() || journal.open || !journal.tail.isDone()
                || !journal.valid()) return;
        long tick=now.value();
        if(journal.nextRecovery<0)
            journal.nextRecovery=tick+Math.floorMod(v.getId()-tick,RECOVERY_PERIOD);
        if(tick<journal.nextRecovery) return;
        journal.nextRecovery=tick+RECOVERY_PERIOD;
        if(!eligible(a)) return;
        var tag=v.getPersistentData().getCompound(ESCROW);
        if(tag.getInt("schema")!=2) return;
        int[] destination=Custody.destination(v,tag);
        if(destination==null) return;
        Snapshot before=snapshot(v);
        var request=new GuardFile.Transfer(UUID.randomUUID(),tag.getUUID("operation"),before.owner(),
                tag.getString("digest"),before.inventory(),Arrays.toString(destination).replace(" ",""));
        if(!capacity.tryAcquire()) return;
        var token=slots.acquire(a.id,Map.of(new Slot(a.id,0),now.value()),now,280);
        if(token.isEmpty()) { capacity.release(); return; }
        var path=file(v);
        journal.delivery=new Delivery(path,request,destination,token.get(),before,journal.transfer(path,request,null));
    }

    // Also checked between SimpleContainer callbacks, when the authoritative
    // remainder already uses schema 3 and cannot pass a fresh admission check.
    static boolean liveOwner(Residents a) {
        var v=a.body;
        return a.journal.valid() && a.id.id().equals(v.getUUID()) && Residents.active.get(v.getUUID())==a
                && v.isAlive() && v.isAddedToWorld() && !v.isRemoved()
                && !v.isTrading() && !v.isSleeping() && !v.isPassenger();
    }
    private static boolean eligible(Residents a) {
        var v=a.body;
        var tag=v.getPersistentData().getCompound(ESCROW);
        var goal=v.getPersistentData().getCompound(GoalCheckpoint.KEY);
        return liveOwner(a)
                && tag.getInt("schema")==2 && validCustody(v,a.id.world())
                && goal.hasUUID("operation") && goal.getUUID("operation").equals(tag.getUUID("operation"))
                && goal.getString("outcome").equals("OUTCOME_UNCERTAIN")
                && goal.hasUUID("world") && goal.getUUID("world").equals(a.id.world())
                && goal.hasUUID("agent") && goal.getUUID("agent").equals(a.id.id());
    }

    private final Path file;
    private final Token lease;
    private final Journal journal;
    private final UUID operation;
    private final Snapshot initial;
    private boolean consumed;
    private final BodyAction action;
    private final CompletableFuture<Publication> written;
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
        written=journal.publish(file,text,null,false);
    }

    record Admission(OperationGuard guard,boolean busy) {
        static final Admission INVALID=new Admission(null,false);
        static final Admission BUSY=new Admission(null,true);
    }
    static Admission begin(BodyAction action,SimulationTick now,long revision,UUID goal) {
        if(!liveOwner(action.owner) || isolated(action.body) || action.owner.journal.open
                || !action.valid()) return Admission.INVALID;
        var owner=action.owner.id;
        var level=action.area.level();
        String name=level.dimension().location()+"/"+(action.loose==null?action.target.asLong():action.loose.getUUID());
        var key=new AgentId(owner.world(),UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)));
        var keys=Map.of(new Slot(owner,0),revision,new Slot(key,1),revision);
        var before=snapshot(action.body);
        if(!capacity.tryAcquire()) return Admission.BUSY;
        var token=slots.acquire(owner,keys,now,280);
        if(token.isEmpty()) { capacity.release(); return Admission.BUSY; }
        var journal=action.owner.journal;
        if(!journal.started()) journal.previous=before;
        String text="3 INTENT "+before.owner()+" "+goal+" "+action.operation+" "+revision+" "+name
                +" "+action.target.asLong()+" "+before.inventory()+" "+action.step.action()+" "+action.step.object().key();
        return new Admission(new OperationGuard(journal,file(action.body),token.get(),action,text,before),false);
    }

    boolean waiting() { return !written.isDone(); }
    boolean deferred() {
        // A stale target cannot turn a proven refusal into an uncertain effect.
        return written.getNow(null)==Publication.DEFERRED;
    }
    boolean ready(SimulationTick now) {
        return closed==null && !consumed && journal.valid()
                && written.getNow(null)==Publication.INTENT && slots.current(lease,lease.revisions(),now);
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
            CompletableFuture<Publication> terminal;
            try {
                String custody="",evidence=null;
                if(!action.owner.id.id().equals(action.body.getUUID())) uncertain=true;
                if(isolated(action.body)) {
                    uncertain=true;
                    var tag=action.body.getPersistentData().getCompound(ESCROW).copy();
                    custody=" "+tag.getString("digest");
                    tag.remove("digest");
                    evidence=tag.toString();
                }
                terminal=journal.publish(file,(uncertain?"UNCERTAIN ":"CLOSED ")+operation+" "
                        +snapshot(action.body).inventory()+custody+" "+action.state,evidence,true);
            } catch(RuntimeException failure) {
                // Even serialization can throw. Preserve the pending intent,
                // quarantine it and release capacity once its worker settles.
                terminal=journal.tail=written.thenApply(result->
                        result==Publication.DEFERRED?result:Publication.UNKNOWN);
                com.mojang.logging.LogUtils.getLogger().warn("Terminal snapshot unavailable",failure);
            }
            journal.open=false;
            closed=terminal.thenApply(result->result==Publication.COMPLETED || result==Publication.EFFECT_UNKNOWN);
            terminal.whenComplete((result,error)->{
                capacity.release();
                if(error!=null || !result.durable() && result!=Publication.DEFERRED) com.mojang.logging.LogUtils.getLogger()
                    .warn("Journal unavailable or pre-existing. Reconciliation required.");
            });
        }
        return closed;
    }
}

package dev.rebirth.beyondvillagers;

import java.nio.file.*;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class AdmissionTests {
    static Path path(Residents a) {
        return a.body.getServer().getWorldPath(LevelResource.ROOT).resolve("data")
                .resolve(RebirthBeyondVillagers.ID).resolve(a.body.getUUID()+".pending");
    }
    static String read(Path path) {
        try { return Files.notExists(path)?"":Files.readString(path); }
        catch(Exception e) { throw new IllegalStateException(e); }
    }
    static void drop(GameTestHelper h,Residents a) {
        var p=a.body.blockPosition().south();
        var it=new ItemEntity(h.getLevel(),p.getX()+.5,p.getY()+.1,p.getZ()+.5,new ItemStack(Items.OAK_LOG));
        it.setDeltaMovement(0,0,0);
        it.setNoPickUpDelay();
        h.getLevel().addFreshEntity(it);
    }
    @GameTest(template="lab",timeoutTicks=320)
    public static void firstQuota(GameTestHelper h) { pickup(h,false,false); }
    @GameTest(template="lab",timeoutTicks=320)
    public static void laterQuota(GameTestHelper h) { pickup(h,true,false); }
    @GameTest(template="lab",timeoutTicks=320)
    public static void ambiguousIntent(GameTestHelper h) { pickup(h,false,true); }
    @GameTest(template="lab",timeoutTicks=320)
    public static void quotaTargetLost(GameTestHelper h) { pickup(h,false,false,true); }
    private static void pickup(GameTestHelper h,boolean later,boolean fail) { pickup(h,later,fail,false); }
    private static void pickup(GameTestHelper h,boolean later,boolean fail,boolean moveBorder) {
        var a=start(h);
        Path file=path(a);
        var cut=new Cuts();
        Cuts.paths.put(file,cut);
        cut.deny=!later && !fail;
        cut.fail=fail;
        cut.moveBorder=moveBorder;
        var policy=a.demand=new Demand(zone(a),LOG,1,later?2:1);
        if(moveBorder) h.getLevel().setBlockAndUpdate(a.body.blockPosition().south(2),
                net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
        else drop(h,a);
        String[] before={later?null:""};
        long[] denied={-1};
        h.onEachTick(()->{
            var m=a.mind;
            if(m==null) return;
            if(fail) {
                if(h.getTick()<100) return;
                h.assertTrue(m.count()==0 && !a.journal.idle() && cut.published==1
                        && read(file).startsWith("3 INTENT ") && !read(file).contains("CLOSED "),"ambiguous");
            } else {
                if(later && before[0]==null && m.count()==1 && a.journal.idle()) {
                    before[0]=read(file);
                    cut.deny=true;
                    drop(h,a);
                }
                if(cut.denied==0) return;
                if(denied[0]<0) denied[0]=h.getTick();
                if(cut.deny) {
                    h.assertTrue(read(file).equals(before[0]) && m.count()==(later?1:0),"history or stock");
                    if(h.getTick()-denied[0]<8) return;
                    cut.deny=false;
                    Cuts.outside.remove(file.getFileName().toString());
                    System.out.println("FA01 border="+moveBorder+" later="+later+" idle="+a.journal.idle()+" reason="+m.reason+" stock="+m.count());
                    h.assertTrue(a.journal.idle() && a.journal.started()==later && cut.denied==1
                            && !a.body.getPersistentData().getCompound(policy.key).getBoolean("blocked"),"quota latched");
                }
                if(m.phase!=Awakening.Phase.COMPLETED || !a.journal.idle()) return;
                var delta=read(file).substring(before[0].length());
                h.assertTrue(policy.generated==1 && m.count()==policy.target && delta.lines().count()==(moveBorder?4:2)
                        && delta.startsWith("3 INTENT ") && delta.contains("\nCLOSED "),"balance "+delta);
            }
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void releaseQuota(GameTestHelper h) { release(h,"quota"); }
    @GameTest(template="lab")
    public static void ambiguousRelease(GameTestHelper h) { release(h,"io"); }
    @GameTest(template="lab")
    public static void changedSlot(GameTestHelper h) { release(h,"slot"); }
    @GameTest(template="lab")
    public static void changedBag(GameTestHelper h) { release(h,"bag"); }
    @GameTest(template="lab")
    public static void changedOwner(GameTestHelper h) { release(h,"owner"); }
    @GameTest(template="lab")
    public static void releasedUnload(GameTestHelper h) { release(h,"unload"); }
    @GameTest(template="lab")
    public static void revokeInsideTransfer(GameTestHelper h) { release(h,"revoke"); }
    @GameTest(template="lab")
    public static void reselectAfterQuota(GameTestHelper h) { release(h,"reselect"); }
    @GameTest(template="lab",batch="receipt")
    public static void uncertainReceipt(GameTestHelper h) {
        var a=start(h);
        var cut=seed(h,a,"receipt");
        var bag=a.body.getInventory();
        var source=a.body.getPersistentData().getCompound(OperationGuard.ESCROW).get("stack").copy();
        h.runAfterDelay(95,()->{
            var lines=read(path(a)).lines().toList();
            h.assertTrue(cut.receipt.getNow(null)==GuardFile.Publication.UNKNOWN && !a.journal.idle()
                    && lines.size()==4 && lines.get(0).startsWith("3 INTENT ") && lines.get(1).startsWith("UNCERTAIN ")
                    && lines.get(2).startsWith("4 RELEASE ") && lines.get(3).startsWith("RELEASED ")
                    && !OperationGuard.isolated(a.body) && source.equals(bag.getItem(0).save(new CompoundTag()))
                    && bag.countItem(Items.IRON_PICKAXE)==1 && bag.countItem(Items.FLINT)==2,"receipt or replay");
            a.disable();
            h.succeed();
        });
    }
    @GameTest(template="lab",batch="unreadable")
    public static void incompatibleAfterBusy(GameTestHelper h) throws Exception {
        var a=start(h);
        var policy=a.demand=new Demand(zone(a),LOG,1,1);
        var file=path(a);
        Files.createDirectories(file.getParent());
        Files.writeString(file,"unsupported\n",StandardOpenOption.CREATE_NEW);
        var field=OperationGuard.class.getDeclaredField("capacity");
        field.setAccessible(true);
        var permits=(java.util.concurrent.Semaphore)field.get(null);
        int held=permits.drainPermits();
        try {
            policy.evaluate(a,WorldClock.of(a.body.getServer()).tick().value(),true);
            h.assertTrue(policy.waitingForPermit(),"missing BUSY");
        } finally { permits.release(held); }
        var check=OperationGuard.review(a.body);
        h.runAfterDelay(100,()->{
            h.assertTrue(hasReview(policy) && check.isDone() && !check.join().clean() && a.mind==null
                    && policy.generated==0 && a.demand==policy && read(file).equals("unsupported\n")
                    && !a.body.getPersistentData().contains(policy.key),"incompatible history admitted");
            a.disable();
            h.succeed();
        });
    }
    static Cuts seed(GameTestHelper h,Residents a,String mode) {
        var v=a.body;
        var bag=v.getInventory();
        var op=UUID.randomUUID();
        var pick=new ItemStack(Items.IRON_PICKAXE);
        pick.setDamageValue(11);
        pick.enchant(Enchantments.UNBREAKING,2);
        pick.getOrCreateTag().putString("fixture","original");
        var tag=new CompoundTag();
        tag.putInt("schema",2);
        tag.putUUID("world",a.id.world());
        tag.putUUID("agent",v.getUUID());
        tag.putUUID("operation",op);
        tag.put("stack",pick.save(new CompoundTag()));
        var extra=new ListTag();
        extra.add(new ItemStack(Items.FLINT,2).save(new CompoundTag()));
        tag.put("additional",extra);
        var evidence=tag.toString();
        var digest=GuardFile.hash(evidence);
        tag.putString("digest",digest);
        v.getPersistentData().put(OperationGuard.ESCROW,tag);
        new Awakening(a,zone(a),LOG,1).persist(op,"OUTCOME_UNCERTAIN");
        String owner=a.id.world()+"/"+v.getUUID()+"/"+v.level().dimension().location();
        var file=path(a);
        String hash="a".repeat(64);
        String intent="3 INTENT "+owner+" goal "+op+" 1 dim/block 0 "+hash+" BREAK_BLOCK minecraft:dirt\n";
        var proof=new GuardFile.Snapshot(owner,"",hash);
        var cut=new Cuts();
        if(mode.equals("receipt")) {
            cut.failReceipt=true;
            Cuts.paths.put(file,cut);
            cut.receipt=a.journal.seedReceipt(file,proof,intent.strip(),
                    "UNCERTAIN "+op+" "+hash+" "+digest+" OUTCOME_UNCERTAIN",evidence);
            return cut;
        }
        var cursor=new GuardFile.Cursor();
        h.assertTrue(cursor.append(file,true,intent,proof) && cursor.append(file,false,
                "UNCERTAIN "+op+" "+hash+" "+digest+" OUTCOME_UNCERTAIN\n",proof,evidence),"setup");
        if(mode.equals("revoke")) bag.addListener(ignored->{
            if(bag.countItem(Items.IRON_PICKAXE)==1) a.disable();
        });
        boolean moved=mode.equals("reselect");
        cut.deny=mode.equals("quota") || moved;
        cut.fail=mode.equals("io");
        Cuts.paths.put(file,cut);
        cut.pauseRelease=Set.of("bag","slot","owner","unload").contains(mode);
        return cut;
    }
    static void release(GameTestHelper h,String mode) {
        var a=start(h);
        var cut=seed(h,a,mode);
        var v=a.body;
        var bag=v.getInventory();
        var tag=v.getPersistentData().getCompound(OperationGuard.ESCROW);
        var original=tag.copy();
        var extra=original.getList("additional",Tag.TAG_COMPOUND);
        var file=path(a);
        var before=read(file);
        boolean moved=mode.equals("reselect");
        long[] at={-1}, recovered={-1};
        h.onEachTick(()->{
            if(cut.deny && cut.denied>0) {
                h.assertTrue(before.equals(read(file)) && bag.isEmpty() && original.equals(tag),"pre-release");
                if(moved) bag.setItem(0,new ItemStack(Items.DIRT));
                recovered[0]=h.getTick();
                cut.deny=false;
            }
            if(at[0]<0 && cut.published>0) {
                at[0]=h.getTick();
                try {
                    switch(mode) {
                        case "bag" -> bag.setItem(7,new ItemStack(Items.DIRT));
                        case "slot" -> bag.setItem(0,new ItemStack(Items.DIRT));
                        case "owner" -> tag.putUUID("agent",UUID.randomUUID());
                        case "unload" -> v.discard();
                    }
                } finally { cut.resume.countDown(); }
            }
            if(h.getTick()<85) return;
            var delta=read(file).substring(before.length());
            System.out.println("FA03 "+mode+" denied="+cut.denied+" writes="+cut.published+" pick="+bag.countItem(Items.IRON_PICKAXE)
                    +" recoveryTicks="+(recovered[0]<0?-1:at[0]-recovered[0]));
            h.assertTrue(delta.lines().filter(s->s.startsWith("4 RELEASE ")).count()==1,"RELEASE count");
            if(mode.equals("revoke")) {
                var rest=v.getPersistentData().getCompound(OperationGuard.ESCROW);
                h.assertTrue(rest.getInt("schema")==3 && rest.getInt("sent")==1
                        && rest.get("stack").equals(extra.get(0)) && bag.countItem(Items.FLINT)==0
                        && original.get("stack").equals(bag.getItem(0).save(new CompoundTag()))
                        && delta.contains("\nRELEASE_UNCERTAIN "),"transfer continued after disable");
            } else if(mode.equals("quota") || moved) {
                h.assertTrue(cut.denied==1 && delta.contains("\nRELEASED ") && !OperationGuard.isolated(v)
                        && bag.countItem(Items.IRON_PICKAXE)==1 && bag.countItem(Items.FLINT)==2
                        && original.get("stack").equals(bag.getItem(moved?1:0).save(new CompoundTag()))
                        && (!moved || bag.getItem(0).is(Items.DIRT) && delta.contains("[1,2]")),"one transfer");
            } else h.assertTrue(OperationGuard.isolated(v) && bag.countItem(Items.IRON_PICKAXE)==0
                    && bag.countItem(Items.FLINT)==0 && !delta.contains("\nRELEASED ")
                    && (mode.equals("unload") || mode.equals("io") ? delta.lines().count()==1 :
                        delta.contains("\nRELEASE_UNCERTAIN ") && delta.lines().count()==2),"replay");
            a.disable();
            h.succeed();
        });
    }
    @GameTest(template="lab",timeoutTicks=240)
    public static void ambiguousClose(GameTestHelper h) {
        var a=start(h);
        var cut=new Cuts();
        cut.failClose=true;
        var file=path(a);
        Cuts.paths.put(file,cut);
        a.demand=new Demand(zone(a),LOG,1,1);
        drop(h,a);
        h.runAfterDelay(180,()->{
            h.assertTrue(a.mind!=null && a.mind.count()==1 && !a.journal.idle()
                    && read(file).lines().count()==2 && cut.published==2,"terminal uncertainty");
            a.disable();
            h.succeed();
        });
    }
    static void resources(GameTestHelper h) {
        try {
            var capacity=OperationGuard.class.getDeclaredField("capacity");
            capacity.setAccessible(true);
            var slots=OperationGuard.class.getDeclaredField("slots");
            slots.setAccessible(true);
            var held=slots.getType().getDeclaredField("held");
            held.setAccessible(true);
            h.assertTrue(((java.util.concurrent.Semaphore)capacity.get(null)).availablePermits()==64
                    && ((Map<?,?>)held.get(slots.get(null))).isEmpty(),"permit or reservation leak");
        } catch(ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    @GameTest(template="lab",batch="samebody",timeoutTicks=260)
    public static void busySameBody(GameTestHelper h) { lifetime(h,false); }
    @GameTest(template="lab",batch="newbody",timeoutTicks=260)
    public static void busyReplacement(GameTestHelper h) { lifetime(h,true); }
    static void lifetime(GameTestHelper h,boolean replace) {
        var a=start(h);
        var file=path(a);
        var cut=new Cuts();
        cut.hold=true;
        Cuts.paths.put(file,cut);
        drop(h,a);
        a.mind=new Awakening(a,zone(a),LOG,1);
        var other=resident(h,h.absolutePos(new net.minecraft.core.BlockPos(7,2,7)));
        var old=other.demand=new Demand(zone(other),LOG,1,1);
        old.next=Long.MAX_VALUE;
        var bodies=new net.minecraft.world.entity.npc.Villager[]{a.body};
        var review=new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<GuardFile.Review>>();
        h.onEachTick(()->{
            if(cut.published<2) return;
            var v=bodies[0];
            if(review.get()==null) {
                try {
                    a.disable();
                    if(replace) {
                        var image=v.saveWithoutId(new CompoundTag());
                        v.discard();
                        v=net.minecraft.world.entity.EntityType.VILLAGER.create(h.getLevel());
                        v.load(image);
                        h.assertTrue(v.getUUID().equals(a.id.id()) && h.getLevel().addFreshEntity(v),"replacement");
                        bodies[0]=v;
                    }
                    h.assertTrue(!OperationGuard.available(v) && Residents.enable(v)==null,"writing gate");
                    // Contend for the global monitor. No server thread waits for the held worker.
                    old.next=0;
                    old.evaluate(other,WorldClock.of(v.getServer()).tick().value(),true);
                    review.set(OperationGuard.review(other.body));
                    h.assertTrue(!review.get().isDone() && other.mind==null,"contended review");
                    other.body.discard();
                } finally { cut.resume.countDown(); }
                return;
            }
            if(!OperationGuard.available(v) || !review.get().isDone()) return;
            var fresh=Residents.enable(v);
            h.assertTrue(fresh!=null && fresh!=a && fresh.mind==null && old.generated==0
                    && (fresh.journal!=a.journal)==replace && !review.get().join().clean()
                    && review.get().join().summary().equals("STALE_OWNER"),"generation");
            a.disable();
            h.assertTrue(Residents.active.get(v.getUUID())==fresh && v.getInventory().countItem(Items.OAK_LOG)==1
                    && read(file).lines().count()==2 && cut.published==2,"late close");
            System.out.println("FA2_LIFE replacement="+replace+" writing=refused newSession=true late=STALE_OWNER stock=1 records=2");
            fresh.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="cancelquota",timeoutTicks=240)
    public static void cancelBeforePublication(GameTestHelper h) {
        var a=start(h);
        var cut=new Cuts();
        cut.deny=true;
        cut.hold=true;
        Cuts.paths.put(path(a),cut);
        drop(h,a);
        var policy=a.demand=new Demand(zone(a),LOG,1,1);
        h.onEachTick(()->{
            if(cut.denied==0) return;
            if(cut.resume.getCount()>0) {
                try {
                    h.assertTrue(a.mind.current.guard.waiting(),"reservation window");
                    var m=a.mind;
                    var operation=m.current.operation;
                    a.disable();
                    h.assertTrue(m.feedback.stream().noneMatch(f->f.operation().equals(operation)),"pre-admission feedback");
                    h.assertTrue(Residents.enable(a.body)==null,"pending close");
                } finally { cut.resume.countDown(); }
                return;
            }
            if(!a.journal.idle()) return;
            resources(h);
            var fresh=Residents.enable(a.body);
            h.assertTrue(fresh!=null && fresh.mind==null && fresh.demand==null && policy.generated==1
                    && !Files.exists(path(a)) && !fresh.journal.started() && a.body.getInventory().isEmpty(),"late admission");
            fresh.disable();
            h.succeed();
        });
    }
    @GameTest(template="lab",batch="terminalerror",timeoutTicks=220)
    public static void terminalSerialization(GameTestHelper h) {
        var a=start(h);
        var file=path(a);
        var cut=new Cuts();
        cut.failSnapshot=true;
        Cuts.paths.put(file,cut);
        drop(h,a);
        a.demand=new Demand(zone(a),LOG,1,1);
        h.runAfterDelay(160,()->{
            resources(h);
            h.assertTrue(!a.journal.idle() && cut.published==1 && read(file).lines().count()==1
                    && a.body.getInventory().countItem(Items.OAK_LOG)==1,"serialization quarantine");
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="lastpermit")
    public static void lastPermit(GameTestHelper h) throws Exception {
        var a=start(h);
        var goal=new Awakening(a,zone(a),LOG,1);
        var cell=new Cell(0,0,0);
        goal.plan=new Plan(Status.FOUND,List.of(new Step(Definition.MOVE_TO,cell,null),
                new Step(Definition.PICKUP_ITEM,cell,LOG)),null,1,11,0,0,0,10,false,false);
        var field=OperationGuard.class.getDeclaredField("capacity");
        field.setAccessible(true);
        var permits=(java.util.concurrent.Semaphore)field.get(null);
        h.assertTrue(permits.tryAcquire(63),"fixture capacity");
        try {
            h.assertTrue(OperationGuard.recoveryBudget(21,goal.needsPermit())==1,"movement withheld permit");
            goal.index++;
            h.assertTrue(OperationGuard.recoveryBudget(21,goal.needsPermit())==0,"pickup lost permit");
        } finally {
            permits.release(63);
            a.disable();
        }
        h.succeed();
    }

    @GameTest(template="lab",batch="materialpressure",timeoutTicks=320)
    public static void materialPressure(GameTestHelper h) throws Exception {
        var a=start(h);
        drop(h,a);
        var goal=a.mind=new Awakening(a,zone(a),LOG,1);
        var field=OperationGuard.class.getDeclaredField("capacity");
        field.setAccessible(true);
        var permits=(java.util.concurrent.Semaphore)field.get(null);
        int held=permits.drainPermits();
        h.runAfterDelay(150,()->{
            permits.release(held);
            System.out.println("FA2_MATERIAL attempts="+goal.attempts+" phase="+goal.phase+" reason="+goal.reason);
            h.assertTrue(held==64 && goal.attempts>=5 && goal.count()==0 && !Files.exists(path(a)),"pressure fixture");
        });
        h.runAfterDelay(275,()->{
            try {
                h.assertTrue(a.mind==goal && goal.count()==1 && goal.phase==Awakening.Phase.COMPLETED
                        && a.journal.idle() && read(path(a)).lines().count()==2,"pickup suspended");
                resources(h);
            } finally { a.disable(); }
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="stillloaded",timeoutTicks=240)
    public static void pausedAfterRelease(GameTestHelper h) {
        var a=start(h);
        var cut=seed(h,a,"slot");
        h.onEachTick(()->{
            if(cut.published>0 && cut.resume.getCount()>0) {
                Cuts.paused.add(a.body.getUUID());
                cut.resume.countDown();
            }
        });
        h.runAfterDelay(85,()->{
            try {
                h.assertTrue(a.body.isAddedToWorld() && cut.published==1 && !cut.timeout
                        && !a.journal.delivering() && a.body.getInventory().isEmpty(),"paused delivery retained");
                resources(h);
            } finally { Cuts.paused.remove(a.body.getUUID()); }
        });
        h.runAfterDelay(160,()->{
            h.assertTrue(cut.published==1 && OperationGuard.isolated(a.body) && a.body.getInventory().isEmpty(),"late transfer");
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="fairrelease",timeoutTicks=360)
    public static void fairRelease(GameTestHelper h) { contention(h,-1); }
    @GameTest(template="lab",batch="nextfirst",timeoutTicks=360)
    public static void nextFirst(GameTestHelper h) { contention(h,0); }
    @GameTest(template="lab",batch="nextlast",timeoutTicks=360)
    public static void nextLast(GameTestHelper h) { contention(h,64); }
    @GameTest(template="lab",batch="longhold",timeoutTicks=360)
    public static void delayedReview(GameTestHelper h) {
        long now=WorldClock.of(h.getLevel().getServer()).tick().value();
        h.startSequence().thenExecuteAfter(4+Math.floorMod(8-now,40),()->contention(h,-2));
    }
    static boolean hasReview(Demand policy) {
        try {
            var f=Demand.class.getDeclaredField("review");
            f.setAccessible(true);
            return f.get(policy)!=null;
        } catch(ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static void contention(GameTestHelper h,int adjacent) {
        var owners=new ArrayList<Residents>();
        var cuts=new ArrayList<Cuts>();
        var neighbor=start(h);
        var policy=neighbor.demand=new Demand(zone(neighbor),LOG,1,1);
        long now=WorldClock.of(neighbor.body.getServer()).tick().value();
        boolean slow=adjacent==-2;
        long first=slow?now+Math.floorMod(20-now,40):now+6;
        h.assertTrue(!slow || first-now>0 && first-now<20,"first phase");
        policy.next=first;
        var retryGate=new java.util.concurrent.CountDownLatch(1);
        for(int i=0;i<(slow?64:65);i++) {
            var v=net.minecraft.world.entity.EntityType.VILLAGER.create(h.getLevel());
            v.setId(1000000+(adjacent+2)*2000+20*i+(int)((first+(i==adjacent?1:0))%20));
            var p=h.absolutePos(new net.minecraft.core.BlockPos(1+i%7,2,1+i/7)).above(20);
            h.getLevel().setBlockAndUpdate(p.below(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            v.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
            h.assertTrue(h.getLevel().addFreshEntity(v),"aligned owner");
            var a=Residents.enable(v);
            owners.add(a);
            var cut=seed(h,a,"mass");
            cut.deny=cut.hold=true;
            if(slow) cut.retryGate=retryGate;
            cuts.add(cut);
        }
        // Repeat four periods. Keep all workers in the first cohort held
        // across the next phase. Do not wait on them from the server thread.
        boolean[] reviewed={false},servedUnderPressure={false};
        h.onEachTick(()->{
            long elapsed=WorldClock.of(neighbor.body.getServer()).tick().value()-first;
            if(elapsed<0) return;
            if(slow) {
                if(elapsed==22) for(var cut:cuts) cut.resume.countDown();
                if(elapsed==43) {
                    reviewed[0]=hasReview(policy);
                    System.out.println("FA2_PERIOD review="+reviewed[0]+" retry="+policy.generated);
                }
                if(elapsed==63) retryGate.countDown();
                if(elapsed<112) return;
            } else if(elapsed<76 && elapsed%20==3) {
                try {
                    long count=owners.stream().filter(a->a.journal.delivering()).count();
                    System.out.println("FA2_FAIR adjacent="+adjacent+" round="+(1+elapsed/20)+" admitted="+count+" generated="+policy.generated);
                } finally {
                    for(var cut:cuts) cut.resume.countDown();
                }
            }
            if(elapsed<76) {
                if(elapsed%20==16) for(var cut:cuts) cut.resume=new java.util.concurrent.CountDownLatch(1);
                return;
            }
            if(elapsed==(slow?112:76)) {
                servedUnderPressure[0]=cuts.stream().allMatch(c->c.refused>0 && !c.timeout && c.published==0);
                System.out.println("FA2_PRESSURE adjacent="+adjacent+" served="+servedUnderPressure[0]);
                for(var cut:cuts) { cut.hold=false; cut.resume.countDown(); }
                cuts.get(0).deny=false;
            }
            if(elapsed<(slow?190:155)) return;
            long unserved=cuts.stream().filter(c->c.refused<2 || c.timeout).count();
            System.out.println("FA2_FAIR adjacent="+adjacent+" unserved="+unserved+" generated="+policy.generated);
            try {
                var witness=owners.get(0);
                var bag=witness.body.getInventory();
                h.assertTrue(servedUnderPressure[0] && (!slow || reviewed[0]) && unserved==0 && policy.generated==1
                        && cuts.stream().skip(1).allMatch(c->c.published==0),"starved admission");
                h.assertTrue(cuts.get(0).published==2 && !OperationGuard.isolated(witness.body)
                        && bag.countItem(Items.IRON_PICKAXE)==1 && bag.countItem(Items.FLINT)==2
                        && read(path(witness)).contains("\nRELEASED "),"failed to resume");
                for(var a:owners.subList(1,owners.size()))
                    h.assertTrue(a.body.getInventory().isEmpty() && OperationGuard.isolated(a.body),"pressure effect");
            } finally {
                // Even a failed negative control must relinquish the shared permits.
                for(var a:owners) {
                    a.disable();
                    h.getLevel().setBlockAndUpdate(a.body.blockPosition().below(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    a.body.discard();
                }
                neighbor.disable();
            }
            h.succeed();
        });
    }
}

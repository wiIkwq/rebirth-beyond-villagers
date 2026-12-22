package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AdmissionTests.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

/** Opt-in FS03. Only run in the isolated admission probe, with no other tests. */
@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class Sustained {
    private static final int LIMIT=2_000_000; // GameTestServer runs without a 20 TPS cap
    private final List<Owner> owners=new ArrayList<>();
    private GameTestHelper h;
    private long start,first,drain=-1;
    private BlockPos pickup;
    private int phase,minute,peak;
    private CompoundTag image;
    private boolean cancelled,resumed;
    private Residents buyer;
    private Demand demand;
    private Cuts material;
    private long requested,generated;
    private int ready;

    @GameTest(template="lab",timeoutTicks=LIMIT)
    public static void sustained(GameTestHelper h) {
        var trial=new Sustained();
        trial.h=h;
        long now=WorldClock.of(h.getLevel().getServer()).tick().value();
        trial.first=now+5+Math.floorMod(20-now-5,40);
        for(int i=0;i<65;i++) trial.owners.add(trial.new Owner(i));
        trial.pickup=isolatedFloor(h,true).north(2);
        trial.owners.get(0).cut.hold=true;
        trial.start=System.nanoTime();
        // onEachTick preallocates the entire timeout window.
        h.startSequence().thenExecuteFor(LIMIT,trial::tick);
    }

    private class Owner {
        Residents a;
        final Cuts cut;
        final CompoundTag original;
        final String history;
        final int[] served=new int[3];
        long last,maxGap;
        int seen;
        Owner(int i) {
            var v=EntityType.VILLAGER.create(h.getLevel());
            v.setId(1000000+20*i+(int)(first%20));
            var p=h.absolutePos(new BlockPos(1+i%7,2,1+i/7)).above(20);
            h.getLevel().setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
            v.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
            h.assertTrue(h.getLevel().addFreshEntity(v),"spawn");
            a=Residents.enable(v);
            cut=seed(h,a,"mass");
            cut.deny=true;
            original=a.body.getPersistentData().getCompound(OperationGuard.ESCROW).copy();
            history=read(path(a));
        }
        void observe() {
            int count=cut.deferred;
            maxGap=Math.max(maxGap,h.getTick()-last);
            if(count>seen) {
                served[phase]+=count-seen;
                seen=count;
                last=h.getTick();
            }
            h.assertTrue(!cut.timeout && cut.published==0 && a.body.getInventory().isEmpty()
                    && OperationGuard.isolated(a.body),"effect during pressure");
        }
        void verify(boolean ambiguous) {
            var data=a.body.getPersistentData();
            var bag=a.body.getInventory();
            String records=read(path(a));
            var lines=records.lines().toList();
            System.out.println("FS03_OWNER uuid="+a.id.id()+" deferred65_64_65="+Arrays.toString(served)
                    +" totalDeferred="+cut.deferred+" maxGapTicks="+maxGap+" maxOverdueTicks="+cut.maxOverdueTicks
                    +" maxWorkerNs="+cut.maxWorkerNs+" writes="+cut.published+" last="+cut.last
                    +" picks="+bag.countItem(Items.IRON_PICKAXE)+" flint="+bag.countItem(Items.FLINT));
            h.assertTrue(!cut.timeout && cut.refused==cut.deferred && cut.denied==cut.deferred
                    && served[0]>=2 && served[1]>=(this==owners.get(64)?0:2) && served[2]>=2
                    && records.startsWith(history) && lines.size()==(ambiguous?3:4)
                    && lines.get(2).startsWith("4 RELEASE ") && lines.get(2).contains(" "+original.getUUID("operation")+" ")
                    && OperationGuard.gate(a.body)==OperationGuard.Gate.QUARANTINED
                    && data.getCompound(GoalCheckpoint.KEY).getString("outcome").equals("OUTCOME_UNCERTAIN"),
                    "missing service, history or quarantine "+a.id.id());
            if(ambiguous) {
                h.assertTrue(cut.last==GuardFile.Publication.UNKNOWN && cut.published==1
                        && original.equals(data.get(OperationGuard.ESCROW)) && bag.isEmpty(),"replayed RELEASE");
            } else {
                h.assertTrue(cut.last==GuardFile.Publication.COMPLETED && cut.published==2
                        && lines.get(3).startsWith("RELEASED "+lines.get(2).split(" ")[2]+" ")
                        && !OperationGuard.isolated(a.body) && bag.countItem(Items.IRON_PICKAXE)==1
                        && bag.countItem(Items.FLINT)==2 && original.get("stack").equals(bag.getItem(0).save(new CompoundTag()))
                        && original.getList("additional",10).get(0).equals(bag.getItem(1).save(new CompoundTag())),
                        "transfer mismatch "+a.id.id());
            }
        }
    }

    private void sessions(long seconds) {
        var firstOwner=owners.get(0);
        var old=firstOwner.a;
        if(!cancelled && firstOwner.cut.denied>0) {
            try {
                h.assertTrue(old.journal.delivering(),"no pending cancellation");
                old.disable();
                h.assertTrue(!old.journal.delivering() && Residents.enable(old.body)==null,"worker not fenced");
                cancelled=true;
            } finally {
                firstOwner.cut.hold=false;
                firstOwner.cut.resume.countDown();
            }
        } else if(cancelled && !resumed && OperationGuard.available(old.body)) {
            var fresh=Residents.enable(old.body);
            h.assertTrue(fresh!=null && fresh!=old && fresh.journal==old.journal && fresh.mind==null
                    && firstOwner.cut.deferred==1,"cancelled session");
            firstOwner.a=fresh;
            resumed=true;
            System.out.println("FS03_CANCEL freshSession=true detached=true tick="+h.getTick());
        }
        var tail=owners.get(64);
        if(phase==0 && seconds>=200 && !tail.a.journal.delivering() && OperationGuard.available(tail.a.body)) {
            tail.a.disable();
            image=tail.a.body.saveWithoutId(new CompoundTag());
            tail.a.body.discard();
            h.assertTrue(!tail.a.journal.current() && !Residents.active.containsKey(tail.a.id.id()),"retire");
            phase=1;
            System.out.println("FS03_REMOVE tick="+h.getTick()+" second="+seconds);
        } else if(phase==1 && seconds>=400) {
            var v=EntityType.VILLAGER.create(h.getLevel());
            v.load(image);
            h.assertTrue(v.getUUID().equals(tail.a.id.id()) && h.getLevel().addFreshEntity(v),"rejoin UUID");
            var fresh=Residents.enable(v);
            h.assertTrue(fresh!=null && fresh.journal!=tail.a.journal && fresh.mind==null
                    && tail.original.equals(v.getPersistentData().get(OperationGuard.ESCROW)),"rejoin custody");
            tail.a=fresh;
            tail.last=h.getTick(); // exclude the intentionally absent interval
            phase=2;
            System.out.println("FS03_RETURN tick="+h.getTick()+" second="+seconds);
        }
    }

    private void purchase(long seconds) {
        if(buyer==null && seconds>=minute*60 && minute<10) {
            buyer=resident(h,pickup);
            demand=buyer.demand=new Demand(zone(buyer),LOG,1,1);
            if(minute==0) demand.next=first;
            material=new Cuts();
            material.deny=true;
            Cuts.paths.put(path(buyer),material);
            drop(h,buyer);
            requested=h.getTick();
            generated=-1;
            ready=0;
            minute++;
        }
        if(buyer==null) return;
        var goal=buyer.mind;
        h.assertTrue(h.getTick()-requested<2000 && buyer.demand==demand && !material.timeout,
                "pending Demand/pickup "+minute+" "+(goal==null?"review":goal.phase+" "+goal.reason));
        if(goal==null) return;
        if(generated<0) generated=h.getTick();
        if(goal.needsPermit()) ready++;
        if(material.refused>=2) material.deny=false;
        if(goal.phase!=Awakening.Phase.COMPLETED || !buyer.journal.idle()) return;
        String lines=read(path(buyer));
        h.assertTrue(ready>0 && hasReview(demand) && demand.generated==1 && material.refused>=2 && material.published==2
                && lines.lines().count()==2 && lines.startsWith("3 INTENT ") && lines.contains(" PICKUP_ITEM ")
                && lines.contains("\nCLOSED ") && buyer.body.getInventory().countItem(Items.OAK_LOG)==1
                && h.getLevel().getEntitiesOfClass(ItemEntity.class,buyer.body.getBoundingBox().inflate(5))
                    .stream().noneMatch(i->i.getItem().is(Items.OAK_LOG)),"Demand or pickup balance");
        System.out.println("FS03_PICKUP uuid="+buyer.id.id()+" round="+minute+" reviewToGoalTicks="+(generated-requested)
                +" goalToStockTicks="+(h.getTick()-generated)+" readyTicks="+ready+" refused="+material.refused
                +" attempts="+goal.attempts+" writes=2 stock=1 loose=0");
        buyer.disable();
        buyer.body.discard();
        buyer=null;
    }

    private void tick() {
        long elapsed=System.nanoTime()-start;
        long seconds=elapsed/1_000_000_000L;
        int pending=0;
        for(var o:owners) {
            if(phase==1 && o==owners.get(64)) continue;
            if(drain<0) o.observe();
            if(o.a.journal.delivering() || drain>=0 && !OperationGuard.available(o.a.body)) pending++;
        }
        peak=Math.max(peak,pending);
        if(drain<0) {
            sessions(seconds);
            purchase(seconds);
            if(seconds<600) return;
            h.assertTrue(resumed && phase==2 && minute==10 && buyer==null && peak==64,"incomplete pressure");
            System.out.println("FS03_LIFT durationNs="+elapsed+" tick="+h.getTick()+" peakDeliveries="+peak+" delivering="+pending);
            drain=h.getTick();
            owners.get(1).cut.fail=true; // UNKNOWN immediately after RELEASE SYNC
            for(var o:owners) o.cut.deny=false;
            return;
        }
        long delay=h.getTick()-drain;
        h.assertTrue(delay<1600,"drain timeout pending="+pending);
        if(delay<100 || pending!=0 || owners.stream().anyMatch(o->o.cut.published==0)) return;
        for(var o:owners) o.verify(o==owners.get(1));
        resources(h);
        System.out.println("FS03_DONE drainTicks="+delay+" pending=0 permits=64 reservations=0 returned=64 isolated=1");
        for(var o:owners) {
            o.a.disable();
            o.a.body.discard();
        }
        h.succeed();
    }
}

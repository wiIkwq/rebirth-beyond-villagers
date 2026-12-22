package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

final class GuardTrial {
    static Residents a;
    static BodyAction op;
    static final boolean fresh=Lab.mode.equals("guardFresh");
    static final boolean check=fresh || Lab.mode.equals("guardCheck");
    static java.util.concurrent.CompletableFuture<Boolean> closed;
    static java.util.concurrent.CompletableFuture<GuardFile.Review> review;
    private static void normal(ServerLevel l,BlockPos base) {
        boolean mismatch=Lab.mode.equals("dependencyCheck");
        boolean restart=Lab.mode.equals("guardRestart") || mismatch;
        if(a==null) {
            Villager v;
            if(restart) {
                var list=l.getEntitiesOfClass(Villager.class,new AABB(base).inflate(7));
                if(list.isEmpty()) return;
                Lab.require(list.size()==1,"one resident");
                v=list.get(0);
                v.setNoAi(false);
                if(mismatch) v.getPersistentData().getCompound(GoalCheckpoint.KEY).putInt("observed",99);
            } else v=BoundaryTests.spawn(l,base);
            a=Residents.enable(v);
            Lab.require(a!=null && a.mind==null && v.getInventory().countItem(Items.OAK_LOG)==(restart?1:0),"stock before");
            l.setBlockAndUpdate(v.blockPosition().south(2),Blocks.OAK_LOG.defaultBlockState());
            a.mind=new Awakening(a,AwakeTests.zone(a),AwakeTests.LOG,restart?2:1);
        }
        if(mismatch) {
            if(review==null) review=OperationGuard.review(a.body);
            if(!review.isDone() || a.mind.phase!=Awakening.Phase.SUSPENDED) return;
            Lab.require(!review.join().clean() && review.join().summary().equals("DEPENDENCY_MISMATCH")
                    && a.mind.actions==0 && a.mind.count()==1,"split checkpoint");
            Lab.finish(l,"DEPENDENCY_MISMATCH stock=1 actions=0");
            return;
        }
        if(a.mind.phase==Awakening.Phase.SUSPENDED) throw new IllegalStateException("stopped "+Observer.diagnostics(a));
        if(a.mind.phase==Awakening.Phase.COMPLETED) {
            Lab.require(a.mind.count()==(restart?2:1),"stock after");
            var gate=OperationGuard.gate(a.body);
            if(gate==OperationGuard.Gate.WRITING || gate==OperationGuard.Gate.QUEUED) return;
            Lab.require(gate==OperationGuard.Gate.READY && a.journal.idle()
                    && OperationGuard.journal(a.body)==a.journal && a.journal.started(),"terminal journal");
            Lab.finish(l,"normal restart="+restart+" stock="+a.mind.count());
        }
    }
    static void tick(ServerLevel l,int t,BlockPos base) {
        if(t<35 || !l.hasChunkAt(base)) return;
        if(Lab.mode.equals("dependencyCheck") || Lab.mode.equals("guardNormal") || Lab.mode.equals("guardRestart")) { normal(l,base); return; }
        var now=WorldClock.of(l.getServer()).tick();
        var block=base.south();
        if(a==null) {
            Villager v;
            if(check) {
                var list=l.getEntitiesOfClass(Villager.class,new AABB(base).inflate(4));
                if(list.isEmpty()) return;
                Lab.require(list.size()==1,"duplicate");
                v=list.get(0);
            } else {
                l.setBlockAndUpdate(block,Blocks.DIRT.defaultBlockState());
                v=BoundaryTests.spawn(l,base);
            }
            a=Residents.enable(v);
            Lab.require(a!=null,"activation");
            if(check) review=OperationGuard.review(v);
            if(!check) l.getServer().saveEverything(true,true,true);
            return;
        }
        if(Lab.mode.equals("guardEmpty")) { halt(); return; }
        if(closed!=null && !check) {
            if(!closed.isDone()) return;
            Lab.require(closed.getNow(false),"close");
            if(!Lab.mode.equals("guardClosed")) l.getServer().saveEverything(true,true,true);
            halt();
            return;
        }
        if(op==null) {
            if(check) {
                if(!review.isDone()) return;
                var report=review.getNow(null);
                Lab.require(!report.clean() && (fresh?report.summary().equals("NO_JOURNAL"):
                        report.summary().contains("SAVE_UNPROVEN")),"review "+report);
                System.out.println("LAB_REVIEW "+report.summary().replaceAll("[0-9a-f-]{36}","OP"));
            }
            var area=AwakeTests.zone(a);
            var step=new Step(Definition.BREAK_BLOCK,VoxelSensor.cell(block),new Ref(Kind.BLOCK,"minecraft:dirt"));
            op=new BodyAction(a,area,step,null);
            op.guard=OperationGuard.begin(op,now,1,java.util.UUID.randomUUID()).guard();
            Lab.require(op.guard!=null,"guard");
            return;
        }
        if(op.guard.waiting()) return;
        if(check) {
            int stock=a.body.getInventory().countItem(Items.DIRT);
            int drops=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(base).inflate(4))
                    .stream().filter(e->e.getItem().is(Items.DIRT)).mapToInt(e->e.getItem().getCount()).sum();
            if(closed==null) {
                Lab.require(op.guard.ready(now)==fresh && a.mind==null,"replay");
                closed=op.guard.finish(!fresh);
            }
            if(!closed.isDone()) return;
            Lab.require(closed.join()==fresh && a.journal.idle()==fresh,"recovery close verdict");
            System.out.println("LAB_TERMINAL confirmed="+fresh);
            Lab.finish(l,(fresh?"NO_PRIOR_INTENT":"NEEDS_RECONCILIATION retry=false")
                    +" block="+l.getBlockState(block)+" drops="+drops+" stock="+stock);
            return;
        }
        Lab.require(op.guard.ready(now),"pending");
        if(!Lab.mode.equals("guardBefore")) {
            a.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,net.minecraft.world.phys.Vec3.atCenterOf(block));
            var state=op.tick(now.value());
            if(state==State.EXECUTING) return;
            Lab.require(state==State.COMPLETED && l.isEmptyBlock(block),"break "+state);
            if(Lab.mode.startsWith("guardClosed") || Lab.mode.startsWith("guardSplit") || Lab.mode.equals("guardUncertain")) {
                new Awakening(a,op.area,AwakeTests.DIRT,1).persist(op.operation,state.name());
                // Inject divergent persisted images in this disposable fixture only.
                if(Lab.mode.startsWith("guardSplit")) {
                    var drops=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(base).inflate(4));
                    Lab.require(drops.size()==1,"drop");
                    if(Lab.mode.equals("guardSplitBlock")) drops.get(0).discard();
                    if(Lab.mode.equals("guardSplitDrop")) l.setBlockAndUpdate(block,Blocks.DIRT.defaultBlockState());
                    if(Lab.mode.equals("guardSplitOwner"))
                        a.body.getInventory().addItem(drops.get(0).getItem().copy());
                }
                closed=op.guard.finish(Lab.mode.equals("guardUncertain"));
                return;
            }
            if(Lab.mode.equals("guardPublished"))
                new Awakening(a,op.area,AwakeTests.DIRT,1).persist(op.operation,state.name());
            if(!Lab.mode.equals("guardAfter")) l.getServer().saveEverything(true,true,true);
        }
        halt();
    }
    private static void halt() {
        Lab.require(Files.isRegularFile(Path.of(".inject-"+Lab.mode)),"marker");
        System.out.println("LAB_FAULT_READY "+Lab.mode+" "+ProcessHandle.current().pid());
        System.out.flush();
        Runtime.getRuntime().halt(73);
    }
}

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
    static void tick(ServerLevel l,int t,BlockPos base) {
        if(t<35 || !l.hasChunkAt(base)) return;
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
            if(!check) l.getServer().saveEverything(true,true,true);
            return;
        }
        if(Lab.mode.equals("guardEmpty")) { halt(); return; }
        if(closed!=null) {
            if(!closed.isDone()) return;
            Lab.require(closed.getNow(false),"close");
            if(!Lab.mode.equals("guardClosed")) l.getServer().saveEverything(true,true,true);
            halt();
            return;
        }
        if(op==null) {
            var area=AwakeTests.zone(a);
            var step=new Step(Definition.BREAK_BLOCK,VoxelSensor.cell(block),new Ref(Kind.BLOCK,"minecraft:dirt"));
            op=new BodyAction(a,area,step,null);
            op.guard=OperationGuard.begin(op,now,1,java.util.UUID.randomUUID());
            Lab.require(op.guard!=null,"guard");
            return;
        }
        if(op.guard.waiting()) return;
        if(check) {
            int stock=a.body.getInventory().countItem(Items.DIRT);
            int drops=l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(base).inflate(4))
                    .stream().filter(e->e.getItem().is(Items.DIRT)).mapToInt(e->e.getItem().getCount()).sum();
            Lab.require(op.guard.ready(now)==fresh && a.mind==null,"replay");
            op.guard.finish(!fresh);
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
            if(Lab.mode.startsWith("guardClosed") || Lab.mode.startsWith("guardSplit")) {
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
                closed=op.guard.finish(false);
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

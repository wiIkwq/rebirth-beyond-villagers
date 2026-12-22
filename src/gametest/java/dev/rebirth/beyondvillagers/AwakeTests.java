package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class AwakeTests {
    @GameTest(template="lab",timeoutTicks=380)
    public static void maintenanceDebt(GameTestHelper h) {
        var a=start(h);
        var policy=a.demand=new Demand(zone(a),LOG,1,2);
        long[] at={-1};
        h.onEachTick(()->{
            if(a.mind==null) return;
            if(at[0]<0) {
                at[0]=h.getTick();
                a.mind.stop(Awakening.Phase.SUSPENDED,"BUDGET_TIME");
            }
            long elapsed=h.getTick()-at[0];
            if(elapsed==45) h.getLevel().setBlockAndUpdate(a.body.blockPosition().south(),Blocks.OAK_LOG.defaultBlockState());
            if(elapsed<Demand.COOLDOWN) h.assertTrue(policy.generated==1,"early renewal");
            if(elapsed==180) {
                h.assertTrue(policy.generated==2 && a.body.getPersistentData().getCompound(policy.key).getBoolean("spent"),"renewal");
                a.mind.stop(Awakening.Phase.SUSPENDED,"BUDGET_TIME");
                h.getLevel().setBlockAndUpdate(a.body.blockPosition().east(),Blocks.OAK_LOG.defaultBlockState());
            }
            if(elapsed==315) {
                h.assertTrue(policy.generated==2,"episode reset");
                a.disable();
                h.succeed();
            }
        });
    }
    static final Ref LOG=new Ref(Kind.ITEM,"minecraft:oak_log");
    // A completed action can still have an outstanding terminal write.
    // The existing GameTest deadline bounds the wait. Fail on a negative verdict.
    static boolean settled(GameTestHelper h,Residents owner) {
        var v=owner.body;
        h.assertTrue(v.isAlive() && v.isAddedToWorld() && owner.journal.current()
                && OperationGuard.journal(v)==owner.journal,"retired journal owner");
        var gate=OperationGuard.gate(v);
        if(gate==OperationGuard.Gate.WRITING || gate==OperationGuard.Gate.QUEUED) return false;
        h.assertTrue(gate==OperationGuard.Gate.READY && owner.journal.idle(),"unexpected journal gate "+gate);
        return true;
    }
    static Residents start(GameTestHelper h) {
        return resident(h,h.absolutePos(new BlockPos(4,2,2)));
    }
    // Same 9 x 9 stone floor as lab.nbt, out of reach of roaming mobs from adjacent tests.
    static BlockPos isolatedFloor(GameTestHelper h,boolean install) {
        var center=h.absolutePos(new BlockPos(4,2,4)).above(25);
        for(int x=-4;x<=4;x++) for(int z=-4;z<=4;z++)
            h.getLevel().setBlockAndUpdate(center.offset(x,-1,z),(install?Blocks.STONE:Blocks.AIR).defaultBlockState());
        return center;
    }
    static void dirtBalance(GameTestHelper h,Awakening goal,BlockPos center,BlockPos block,String scenario) {
        int bag=goal.count();
        int loose=h.getLevel().getEntitiesOfClass(ItemEntity.class,new net.minecraft.world.phys.AABB(center).inflate(5))
                .stream().filter(i->i.getItem().is(Items.DIRT)).mapToInt(i->i.getItem().getCount()).sum();
        int solid=block!=null && h.getLevel().getBlockState(block).is(Blocks.DIRT)?1:0;
        int gained=goal.feedback.stream().filter(f->f.step().action()==PICKUP_ITEM).mapToInt(dev.rebirth.beyondvillagers.awake.Feedback::delta).sum();
        System.out.println(scenario+","+bag+","+gained+","+loose+","+solid);
        h.assertTrue(bag+loose+solid==(block==null?1:2) && gained==bag,"dirt balance "+scenario);
    }
    static Residents resident(GameTestHelper h,BlockPos at) {
        var v=BoundaryTests.spawn(h.getLevel(),at);
        v.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,800));
        return Residents.enable(v);
    }
    static BodyAction.Area zone(Residents a) {
        return new BodyAction.Area((net.minecraft.server.level.ServerLevel)a.body.level(),a.body.blockPosition(),6,()->true);
    }
    @GameTest(template="lab",timeoutTicks=190)
    public static void primitives(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        var area=zone(a);
        var origin=v.blockPosition();
        var p=origin.south(2);
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        var move=new BodyAction(a,area,new Step(MOVE_TO,VoxelSensor.cell(origin.south()),null),null);
        var approach=new BodyAction(a,area,new Step(MOVE_TO,VoxelSensor.cell(p),null),null);
        var look=new BodyAction(a,area,new Step(LOOK_AT,VoxelSensor.cell(p),null),null);
        var mine=new PhysicalProbe(a,area,new Step(BREAK_BLOCK,VoxelSensor.cell(p),new Ref(Kind.BLOCK,LOG.key())),null);
        h.onEachTick(()->{
            long t=h.getTick();
            if(t<4) return;
            for(var action:java.util.List.of(move,look,mine,approach)) {
                var s=action.tick(t);
                if(s==State.EXECUTING) return;
                if(s!=State.COMPLETED) h.fail(action.step+" "+s+" age="+action.age+" "+v.position()+" "+v.getDeltaMovement());
            }
            h.assertTrue(mine.age>=60 && v.getInventory().isEmpty() && v.blockPosition().equals(p),"physical");
            var items=h.getLevel().getEntitiesOfClass(ItemEntity.class,v.getBoundingBox().inflate(2));
            if(items.isEmpty() || items.get(0).hasPickUpDelay()) return;
            var e=items.get(0);
            var pick=new PhysicalProbe(a,area,new Step(PICKUP_ITEM,VoxelSensor.cell(e.blockPosition()),LOG),e);
            var result=pick.tick(t);
            h.assertTrue(result==State.COMPLETED && pick.gained==1 && v.getInventory().countItem(Items.OAK_LOG)==1,
                    "pickup "+result+" "+e.position()+" "+v.position());
            var wait=new BodyAction(a,area,new Step(WAIT,VoxelSensor.cell(p),null),null);
            wait.tick(t);
            wait.cancel();
            a.disable();
            h.assertTrue(!v.isNoAi() && wait.tick(t+1)==State.CANCELLED,"cancel");
            h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=320)
    public static void firstPlan(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(4);
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.COMPLETED) {
                h.assertTrue(m.stock==1 && h.getLevel().isEmptyBlock(p) && a.body.blockPosition().closerThan(p,2),"stock");
                System.out.println("FIRST_PLAN,"+h.getTick()+","+m.history);
                a.disable();
                h.succeed();
            } else if(m.phase==Awakening.Phase.SUSPENDED || h.getTick()>300)
                h.fail(m.phase+" "+m.reason+" "+a.body.position()+" "+m.history);
        });
    }
    static final Ref DIRT=new Ref(Kind.ITEM,"minecraft:dirt");
    @GameTest(template="lab",timeoutTicks=400)
    public static void alternatives(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition();
        var level=h.getLevel();
        for(var pos:java.util.List.of(p.south(2),p.south(4),p.east(3)))
            level.setBlockAndUpdate(pos,Blocks.DIRT.defaultBlockState());
        a.body.getInventory().setItem(0,new ItemStack(Items.DIRT,1));
        var m=a.mind=new Awakening(a,zone(a),DIRT,3);
        h.onEachTick(()->{
            if(m.current!=null && m.current.step.action()==BREAK_BLOCK && m.current.age==4 && m.failures==0)
                level.setBlockAndUpdate(m.current.target,Blocks.GLASS.defaultBlockState());
            if(m.phase==Awakening.Phase.COMPLETED) {
                h.assertTrue(m.count()==3 && m.failures>0 && m.history.getFirst().alternatives()>=2,"alternative");
                h.assertTrue(m.feedback.stream().filter(f->f.delta()>0).count()==2,"two gains");
                a.disable();
                h.succeed();
            } else if(m.phase==Awakening.Phase.SUSPENDED || h.getTick()>370) h.fail(m.reason+" "+m.feedback);
        });
    }

    @GameTest(template="lab")
    public static void constrainedTransfer(GameTestHelper h) {
        var a=start(h);
        var b=Residents.enable(BoundaryTests.spawn(h.getLevel(),a.body.blockPosition().east()));
        PerceptionTests.geometryOnly(b.body);
        var bag=a.body.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) bag.setItem(i,new ItemStack(Items.DIRT,64));
        h.runAfterDelay(4,()->{
            var v=a.body;
            var item=new ItemEntity(h.getLevel(),v.getX()+.4,v.getY()+.1,v.getZ(),new ItemStack(Items.DIRT,5));
            h.getLevel().addFreshEntity(item);
            var step=new Step(PICKUP_ITEM,VoxelSensor.cell(item.blockPosition()),DIRT);
            h.assertTrue(new PhysicalProbe(a,zone(a),step,item).tick(1)==State.FAILED,"full");
            bag.getItem(0).shrink(2);
            java.util.function.Consumer<net.minecraftforge.event.entity.player.EntityItemPickupEvent> veto=e->{
                if(e.getItem()==item) e.setCanceled(true);
            };
            var bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
            bus.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,
                    net.minecraftforge.event.entity.player.EntityItemPickupEvent.class,veto);
            try {
                h.assertTrue(new PhysicalProbe(a,zone(a),step,item).tick(2)==State.FAILED
                        && bag.getItem(0).getCount()==62 && item.getItem().getCount()==5,"pickup veto");
            } finally { bus.unregister(veto); }
            var transfer=new PhysicalProbe(a,zone(a),step,item);
            h.assertTrue(transfer.tick(2)==State.COMPLETED && transfer.gained==2 && item.getItem().getCount()==3,"partial "+transfer.state+" "+transfer.gained+" "+item.getItem()+" "+v.onGround()+" "+v.getDeltaMovement());
            h.assertTrue(new PhysicalProbe(b,zone(b),step,item).tick(3)==State.COMPLETED && item.isRemoved(),"compete");
            h.assertTrue(b.body.getInventory().countItem(Items.DIRT)==3 && transfer.tick(4)==State.COMPLETED,"repeat");
            h.assertTrue(new PhysicalProbe(a,zone(a),step,item).tick(5)==State.FAILED,"vanished");
            a.disable();
            b.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=200)
    public static void revoke(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south();
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        boolean[] allow={true};
        var area=new BodyAction.Area(h.getLevel(),a.body.blockPosition(),5,()->allow[0]);
        var m=a.mind=new Awakening(a,area,LOG,1);
        h.onEachTick(()->{
            if(m.current!=null && m.current.step.action()==BREAK_BLOCK && m.current.age>=3) allow[0]=false;
            if(m.phase==Awakening.Phase.ABANDONED) {
                h.assertTrue(!allow[0] && !h.getLevel().isEmptyBlock(p) && m.count()==0,"permission");
                var v=a.body;
                a.disable();
                h.assertTrue(!v.isNoAi() && !Residents.active.containsKey(v.getUUID()),"inactive owner");
                if(!settled(h,a)) return;
                var again=Residents.enable(v);
                h.assertTrue(again!=null && again.mind==null && !v.isNoAi(),"inactive restore");
                again.disable();
                h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=220)
    public static void tool(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(2);
        h.getLevel().setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        var originalTool=new ItemStack(Items.IRON_PICKAXE);
        a.body.getInventory().setItem(0,originalTool);
        var m=a.mind=new Awakening(a,zone(a),new Ref(Kind.ITEM,"minecraft:cobblestone"),1);
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.COMPLETED) {
                h.assertTrue(a.body.getMainHandItem()==originalTool && originalTool.getDamageValue()==1 && m.count()==1,"tool wear");
                a.disable();
                h.succeed();
            } else if(m.phase==Awakening.Phase.SUSPENDED) h.fail(m.reason+" "+m.feedback);
        });
    }
    @GameTest(template="lab",timeoutTicks=220)
    public static void fullToolReturn(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        var p=v.blockPosition().south();
        h.getLevel().setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        var hook=new ToolTrial.Interference(a,p);
        var shield=new ItemStack(Items.STICK);
        var slot=net.minecraft.world.entity.EquipmentSlot.OFFHAND;
        v.setItemSlot(slot,shield);
        var step=new Step(BREAK_BLOCK,VoxelSensor.cell(p),new Ref(Kind.BLOCK,"minecraft:stone"));
        h.runAfterDelay(5,()->{
            var unguarded=new BodyAction(a,zone(a),step,null);
            h.assertTrue(unguarded.tick(h.getTick())==State.FAILED && unguarded.age==0,"unadmitted");
            var refused=new PhysicalProbe(a,zone(a),step,null);
            h.assertTrue(refused.tick(h.getTick())==State.FAILED && v.getOffhandItem()==shield
                    && v.getMainHandItem()==hook.tool,"no independent return slot");
            v.setItemSlot(slot,ItemStack.EMPTY);
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(hook);
            a.mind=new Awakening(a,zone(a),ToolTrial.COBBLE,64);
        });
        h.onEachTick(()->{
            var m=a.mind;
            if(m==null) return;
            if(m.phase==Awakening.Phase.SUSPENDED) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(hook);
                h.assertTrue(m.reason.contains("OUTCOME_UNCERTAIN") && hook.calls==1 && !m.compatible()
                        && v.getMainHandItem()==hook.apple && v.getOffhandItem()==hook.tool
                        && hook.tool.getDamageValue()==11 && hook.proxy.getInventory().isEmpty()
                        && m.count()==64 && v.getInventory().countItem(Items.DIRT)==448
                        && h.getLevel().getBlockState(p).is(Blocks.STONE),"lost or duplicated tool "+m.reason);
                a.disable();
                h.succeed();
            }
        });
        h.runAfterDelay(210,()->net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(hook));
    }

    @GameTest(template="lab",timeoutTicks=100)
    public static void callbackMutation(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(2);
        h.getLevel().setBlockAndUpdate(p,Blocks.DIRT.defaultBlockState());
        var op=new PhysicalProbe(a,zone(a),new Step(BREAK_BLOCK,VoxelSensor.cell(p),new Ref(Kind.BLOCK,DIRT.key())),null);
        class Change {
            @net.minecraftforge.eventbus.api.SubscribeEvent
            public void change(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
                if(!event.getPos().equals(p)) return;
                event.setCanceled(true);
                a.body.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new ItemStack(Items.APPLE));
                h.getLevel().setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                h.assertTrue(op.tick(h.getTick()+1)==State.EXECUTING,"reentry");
            }
        }
        var change=new Change();
        h.runAfterDelay(5,()->{
            a.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,net.minecraft.world.phys.Vec3.atCenterOf(p));
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(change);
            try {
                h.assertTrue(op.tick(h.getTick())==State.OUTCOME_UNCERTAIN && a.body.getMainHandItem().is(Items.APPLE)
                        && h.getLevel().getBlockState(p).is(Blocks.STONE),"overwritten hook effects");
            } finally { net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(change); }
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void denied(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(2);
        h.getLevel().setBlockAndUpdate(p,Blocks.DIRT.defaultBlockState());
        var op=new PhysicalProbe(a,zone(a),new Step(BREAK_BLOCK,VoxelSensor.cell(p),new Ref(Kind.BLOCK,DIRT.key())),null);
        class Deny {
            boolean invoked;
            @net.minecraftforge.eventbus.api.SubscribeEvent
            public void deny(net.minecraftforge.event.level.BlockEvent.BreakEvent e) {
                if(e.getPos().equals(p)) {
                    invoked=true;
                    e.setCanceled(true);
                    h.assertTrue(op.tick(h.getTick()+1)==State.EXECUTING,"reentry");
                }
            }
        }
        var deny=new Deny();
        h.onEachTick(()->{
            if(h.getTick()<5) return;
            a.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,net.minecraft.world.phys.Vec3.atCenterOf(p));
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(deny);
            try {
                var state=op.tick(h.getTick());
                if(state==State.EXECUTING) return;
                h.assertTrue(state==State.FAILED && deny.invoked && h.getLevel().getBlockState(p).is(Blocks.DIRT),"Forge denial "+state);
                a.disable();
                h.succeed();
            } finally { net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(deny); }
        });
    }

    @GameTest(template="lab",timeoutTicks=190)
    public static void cancelDuringWork(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(3);
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.ABANDONED) return;
            if(m.pending!=null) {
                m.stop(Awakening.Phase.ABANDONED,"operator");
                h.runAfterDelay(20,()->{
                    h.assertTrue(m.history.isEmpty() && m.actions==0 && m.count()==0,"late result");
                    a.disable();
                    h.succeed();
                });
            }
        });
    }
    @GameTest(template="lab",timeoutTicks=480)
    public static void demand(GameTestHelper h) {
        var a=start(h);
        var origin=a.body.blockPosition();
        var p=origin.south(2);
        var q=origin.east(2);
        var bag=a.body.getInventory();
        h.getLevel().setBlockAndUpdate(p,Blocks.DIRT.defaultBlockState());
        h.getLevel().setBlockAndUpdate(q,Blocks.DIRT.defaultBlockState());
        bag.setItem(0,new ItemStack(Items.DIRT,1));
        var policy=a.demand=new Demand(zone(a),DIRT,1,1);
        long[] at={-1};
        h.onEachTick(()->{
            if(h.getTick()==42) {
                h.assertTrue(a.mind==null && policy.generated==0,"idle");
                bag.removeItem(0,1);
            }
            var m=a.mind;
            if(m==null) return;
            if(m.phase==Awakening.Phase.SUSPENDED) h.fail(m.reason+" "+m.feedback);
            if(m.phase!=Awakening.Phase.COMPLETED) return;
            if(policy.generated==1 && at[0]<0) at[0]=h.getTick();
            if(policy.generated==1 && h.getTick()==at[0]+50) {
                h.assertTrue(m.count()==1 && h.getLevel().isEmptyBlock(p)!=h.getLevel().isEmptyBlock(q),"redundant work");
                bag.removeItem(0,1);
            }
            if(policy.generated==2) {
                h.assertTrue(m.count()==1 && h.getTick()>at[0]+50,"regenerated");
                System.out.println("DEMAND,"+at[0]+","+h.getTick()+","+policy.generated+","+m.count());
                a.disable();
                h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=95)
    public static void halfStep(GameTestHelper h) {
        var a=start(h);
        var origin=a.body.blockPosition();
        var p=origin.south();
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_SLAB.defaultBlockState());
        var up=new BodyAction(a,zone(a),new Step(MOVE_TO,VoxelSensor.cell(p),null,true),null);
        var down=new BodyAction(a,zone(a),new Step(MOVE_TO,VoxelSensor.cell(p.south()),null),null);
        h.onEachTick(()->{
            if(h.getTick()<4) return;
            if(up.tick(h.getTick())==State.EXECUTING) return;
            h.assertTrue(up.state==State.COMPLETED,"step "+a.body.position());
            if(down.tick(h.getTick())==State.EXECUTING) return;
            h.assertTrue(down.state==State.COMPLETED && a.body.blockPosition().equals(p.south()),"descent "+a.body.position());
            a.disable();
            h.succeed();
        });
    }
}

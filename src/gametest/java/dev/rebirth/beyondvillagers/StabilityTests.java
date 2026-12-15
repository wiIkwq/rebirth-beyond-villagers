package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class StabilityTests {
    @GameTest(template="lab")
    public static void focusedRay(GameTestHelper h) {
        var a=start(h);
        var zone=zone(a);
        var p=a.body.blockPosition().south(3);
        var cell=VoxelSensor.cell(p);
        var wall=p.north();
        for(int i=0;i<3;i++) h.getLevel().setBlockAndUpdate(wall.above(i),Blocks.STONE.defaultBlockState());
        h.runAfterDelay(4,()->{
            var look=new BodyAction(a,zone,new Step(LOOK_AT,cell,null),null);
            var scan=new Step(OBSERVE,cell,null);
            h.assertTrue(look.tick(1)==State.COMPLETED && new BodyAction(a,zone,scan,null).tick(2)==State.FAILED
                    && a.perception.inspected.occupied(cell)==Truth.UNKNOWN,"occluded");
            var old=a.perception.inspected;
            for(int i=0;i<3;i++) h.getLevel().setBlockAndUpdate(wall.above(i),Blocks.AIR.defaultBlockState());
            h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
            h.runAfterDelay(2,()->{
                h.assertTrue(new BodyAction(a,zone,scan,null).tick(3)==State.COMPLETED
                        && a.perception.inspected.observedAt().value()>old.observedAt().value()
                        && a.perception.inspected.occupied(cell)==Truth.TRUE,"fresh evidence");
                var work=WorkSight.read(a,zone,RebirthBeyondVillagers.FKB.active(a.body.getServer()),LOG);
                h.assertTrue(work.scene().sources().stream().anyMatch(s->s.cell().equals(cell)),"rebound");
                a.disable(); h.succeed();
            });
        });
    }

    @GameTest(template="lab",timeoutTicks=360)
    public static void wakeDemand(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south();
        var area=new BodyAction.Area(h.getLevel(),a.body.blockPosition(),1,()->true);
        var policy=a.demand=new Demand(area,LOG,1,1);
        int[] stopped={-1,0};
        h.onEachTick(()->{
            var m=a.mind;
            if(m==null) return;
            if(m.phase==Awakening.Phase.SUSPENDED && stopped[0]<0) {
                stopped[0]=(int)h.getTick(); stopped[1]=m.attempts;
                h.runAfterDelay(85,()->{
                    h.assertTrue(a.mind==m && m.attempts==stopped[1] && m.wakes==0,"idle");
                    var it=new ItemEntity(h.getLevel(),p.getX()+.5,p.getY()+.1,p.getZ()+.5,new ItemStack(Items.OAK_LOG));
                    it.setDeltaMovement(0,0,0);
                    it.setNoPickUpDelay();
                    h.getLevel().addFreshEntity(it);
                });
            }
            if(m.phase==Awakening.Phase.COMPLETED) {
                h.assertTrue(policy.generated==1 && m.wakes==1 && m.attempts>stopped[1] && m.failures>=2,"same budget");
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=260)
    public static void wakeSlot(GameTestHelper h) {
        var a=start(h);
        var bag=a.body.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) bag.setItem(i,new ItemStack(Items.DIRT,64));
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        h.getLevel().setBlockAndUpdate(a.body.blockPosition().south(2),Blocks.OAK_LOG.defaultBlockState());
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.SUSPENDED && m.wakes==0) bag.removeItemNoUpdate(0);
            if(m.phase==Awakening.Phase.COMPLETED) {
                h.assertTrue(m.wakes==1 && m.count()==1,"capacity");
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=280)
    public static void wakeTool(GameTestHelper h) {
        var a=start(h);
        var area=new BodyAction.Area(h.getLevel(),a.body.blockPosition(),2,()->true);
        var m=a.mind=new Awakening(a,area,new Ref(Kind.ITEM,"minecraft:cobblestone"),1);
        h.getLevel().setBlockAndUpdate(a.body.blockPosition().south(),Blocks.STONE.defaultBlockState());
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.SUSPENDED && m.wakes==0)
                a.body.getInventory().setItem(0,new ItemStack(Items.IRON_PICKAXE));
            if(m.wakes==1 && a.body.getMainHandItem().is(Items.IRON_PICKAXE)) {
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=180)
    public static void recoverSafety(GameTestHelper h) {
        var a=start(h);
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        a.body.setHealth(3);
        h.runAfterDelay(8,()->{
            h.assertTrue(m.phase==Awakening.Phase.SUSPENDED && m.attempts==0,"unsafe");
            a.body.setHealth(18);
        });
        h.succeedWhen(()->{
            h.assertTrue(m.attempts>0 && m.wakes==1,"safety");
            a.disable();
        });
    }

    @GameTest(template="lab",timeoutTicks=180)
    public static void relevantChange(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(3);
        var l=h.getLevel();
        l.setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        int[] seenStale={0};
        var other=new ItemEntity(l,p.getX()+1,p.getY(),p.getZ(),new ItemStack(Items.DIRT));
        h.onEachTick(()->{
            if(m.pending!=null && l.isEmptyBlock(p.north())) {
                // Delay the first poll past its real deadline to exercise both rejection paths.
                if(m.attempts==1) m.next=m.pending.request.deadline().value()+1;
                if(!other.isAddedToWorld()) l.addFreshEntity(other);
                var catalog=RebirthBeyondVillagers.FKB.active(l.getServer());
                h.assertTrue(m.sight.equivalent(WorkSight.read(a,m.area,catalog,LOG)),"irrelevant loot");
                l.setBlockAndUpdate(p.north(),Blocks.STONE.defaultBlockState());
                h.assertTrue(!m.sight.equivalent(WorkSight.read(a,m.area,catalog,LOG)),"blocked path");
            }
            h.assertTrue(m.actions==0 && m.plan==null && m.current==null,"stale plan published "+m.reason);
            if(m.stale==seenStale[0]) return;
            seenStale[0]=m.stale;
            h.assertTrue(l.getBlockState(p.north()).is(Blocks.STONE),"missing intervention");
            System.out.println("RELEVANT,"+h.getTick()+","+m.attempts+","+m.reason+","+m.actions);
            // Missing the deadline discards the job before the observation comparison.
            // Restore the fixture for the scheduler's next attempt. A timeout cannot pass.
            if(m.reason.equals("STALE deadline")) {
                l.setBlockAndUpdate(p.north(),Blocks.AIR.defaultBlockState());
                return;
            }
            h.assertTrue(m.stale>=2 && m.reason.equals("STALE observations"),"stale "+m.reason);
            a.disable(); h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=240)
    public static void wakeRoute(GameTestHelper h) {
        var a=start(h);
        var l=h.getLevel();
        var p=a.body.blockPosition();
        var area=new BodyAction.Area(l,p,3,()->true);
        var m=a.mind=new Awakening(a,area,LOG,1);
        for(var d:net.minecraft.core.Direction.Plane.HORIZONTAL)
            for(int y=0;y<3;y++) l.setBlockAndUpdate(p.relative(d).above(y),Blocks.GLASS.defaultBlockState());
        l.setBlockAndUpdate(p.south(3),Blocks.OAK_LOG.defaultBlockState());
        h.onEachTick(()->{
            if(m.phase==Awakening.Phase.SUSPENDED && m.wakes==0) {
                h.assertTrue(!m.waitingOn.scene().sources().isEmpty(),"already saw target");
                for(int y=0;y<3;y++) l.setBlockAndUpdate(p.south().above(y),Blocks.AIR.defaultBlockState());
            }
            if(m.wakes==1 && a.body.blockPosition().equals(p.south(2))) {
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=190)
    public static void elevatedTarget(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition();
        var l=h.getLevel();
        l.setBlockAndUpdate(p.south(),Blocks.OAK_SLAB.defaultBlockState());
        l.setBlockAndUpdate(p.south(2),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(p.south(3).above(),Blocks.OAK_LOG.defaultBlockState());
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        boolean[] stepped={false};
        h.onEachTick(()->{
            if(a.body.getY()==p.getY()+.5) stepped[0]=true;
            if(m.phase==Awakening.Phase.SUSPENDED) h.fail("route "+m.reason+" "+m.history+" "+m.feedback);
            if(m.current!=null && m.current.step.action()==BREAK_BLOCK && m.current.age>=3) {
                h.assertTrue(stepped[0] && a.body.blockPosition().equals(p.south(2).above())
                        && m.history.getFirst().steps().get(0).half(),"physical ascent");
                System.out.println("ASCENT,"+h.getTick()+","+m.history.getFirst());
                a.disable();
                h.assertTrue(!l.isEmptyBlock(p.south(3).above()),"interrupted mining");
                h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=80)
    public static void blockedStep(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south();
        var l=h.getLevel();
        l.setBlockAndUpdate(p,Blocks.OAK_SLAB.defaultBlockState());
        var step=new Step(MOVE_TO,VoxelSensor.cell(p),null,true);
        var op=new BodyAction(a,zone(a),step,null);
        h.runAfterDelay(5,()->{
            h.assertTrue(op.tick(1)==State.EXECUTING,"started");
            var at=a.body.position();
            l.setBlockAndUpdate(p.above(2),Blocks.STONE.defaultBlockState());
            var status=op.tick(2);
            System.out.println("LOCAL_STEP,"+p+","+at+","+status+","+a.body.position()+","+a.body.onGround());
            h.assertTrue(status==State.FAILED && a.body.position().equals(at),"low ceiling");
            l.setBlockAndUpdate(p.above(2),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
            h.assertTrue(new BodyAction(a,zone(a),step,null).tick(3)==State.FAILED,"removed slab");
            a.disable(); h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=90)
    public static void jumpControlProbe(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition();
        h.getLevel().setBlockAndUpdate(p.south(),Blocks.STONE.defaultBlockState());
        double[] peak={0};
        h.onEachTick(()->{
            if(h.getTick()<5) return;
            if(h.getTick()==5) a.body.getJumpControl().jump();
            peak[0]=Math.max(peak[0],a.body.getY()-p.getY());
            if(h.getTick()==32) {
                var step=new Step(MOVE_TO,VoxelSensor.cell(p.south().above()),null);
                var op=new BodyAction(a,zone(a),step,null);
                System.out.println("JUMP_CONTROL,"+peak[0]);
                h.assertTrue(op.tick(1)==State.FAILED,"unsupported full step");
                a.disable(); h.succeed();
            }
        });
    }
}

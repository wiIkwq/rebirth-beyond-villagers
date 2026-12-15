package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Motor;
import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Planning;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class MotorTests {
    static Residents centered(GameTestHelper h) {
        var v=BoundaryTests.spawn(h.getLevel(),h.absolutePos(new BlockPos(4,2,4)));
        v.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,500));
        v.move(MoverType.SELF,new Vec3(0,-.01,0));
        return Residents.enable(v);
    }

    @GameTest(template="lab",batch="motor")
    public static void sweptEnvelope(GameTestHelper h) {
        var a=centered(h);
        var v=a.body;
        var p=v.blockPosition();
        var level=h.getLevel();
        var zone=zone(a);
        var from=v.position();
        var step=new Step(Definition.MOVE_TO,VoxelSensor.cell(p.offset(2,0,2)),null,false,new Motor.Leg(Math.sqrt(8),null));
        var edge=p.east();
        var ground=level.getBlockState(edge.below());
        for(String kind:List.of("hole","corner","slab","ceiling","moving","revoked")) {
            v.setPos(from);
            v.move(MoverType.SELF,new Vec3(0,-.01,0));
            var area=new BodyAction.Area(level,p,6,()->!kind.equals("revoked") || v.position().equals(from));
            var op=new BodyAction(a,area,step,null);
            h.assertTrue(op.tick(1)==State.EXECUTING && op.distance()>0,"start");
            var head=edge.above();
            var obstacle=kind.equals("moving")?BoundaryTests.spawn(level,edge):null;
            switch(kind) {
                case "hole" -> level.removeBlock(edge.below(),false);
                case "corner" -> level.setBlockAndUpdate(edge,Blocks.STONE.defaultBlockState());
                case "slab" -> level.setBlockAndUpdate(edge,Blocks.OAK_SLAB.defaultBlockState());
                case "ceiling" -> level.setBlockAndUpdate(head,Blocks.STONE.defaultBlockState());
            }
            for(int i=2;i<=30 && op.state==State.EXECUTING;i++) op.tick(i);
            double boundary=obstacle==null?edge.getX():obstacle.getBoundingBox().minX;
            h.assertTrue(op.state==State.FAILED && v.getBoundingBox().maxX<=boundary+1e-6 &&
                    v.getY()==from.y && op.rejection==Detail.UNVERIFIED,"unsafe "+kind+" "+op.state+" "+v.position());
            System.out.println("MOTOR_STOP,"+kind+","+op.distance()+","+op.rejection);
            if(obstacle!=null) obstacle.discard();
            level.removeBlock(edge,false);
            level.removeBlock(head,false);
            level.setBlockAndUpdate(edge.below(),ground);
        }
        v.setPos(from);
        var cancelled=new BodyAction(a,zone,step,null);
        cancelled.tick(1);
        var stop=v.position();
        cancelled.cancel();
        h.assertTrue(cancelled.tick(2)==State.CANCELLED && v.position().equals(stop),"cancel motion");
        a.disable();
        h.succeed();
    }

    @GameTest(template="lab",batch="motor",timeoutTicks=240)
    public static void narrowTurn(GameTestHelper h) {
        var a=centered(h);
        var v=a.body;
        var origin=v.blockPosition();
        var level=h.getLevel();
        // Both walls are one block away. The inner corner clips a centre-only shortcut.
        for(int z=-1;z<=2;z++) for(int y=0;y<2;y++) {
            level.setBlockAndUpdate(origin.offset(-1,y,z),Blocks.STONE.defaultBlockState());
            if(z<2) level.setBlockAndUpdate(origin.offset(1,y,z),Blocks.STONE.defaultBlockState());
        }
        var item=new ItemEntity(level,v.getX()+2,v.getY()+.03,v.getZ()+2,new ItemStack(Items.DIRT));
        item.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(item);
        var m=a.mind=new Awakening(a,zone(a),DIRT,1);
        h.onEachTick(()->{
            h.assertTrue(level.noCollision(v,v.getBoundingBox()),"clipped wall");
            if(m.phase!=Awakening.Phase.COMPLETED && h.getTick()<215) return;
            System.out.println("MOTOR_TURN,"+m.phase+","+m.reason+","+m.failures+","+m.count()+","+h.getTick());
            h.assertTrue(m.count()==1 && item.isRemoved(),"narrow turn "+m.phase+" "+m.history);
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="motor",timeoutTicks=250)
    public static void distinguishDistance(GameTestHelper h) {
        var a=centered(h);
        var v=a.body;
        a.experience.mode=Experience.Mode.ON;
        var start=v.position();
        var first=new ItemEntity(h.getLevel(),v.getX(),v.getY()+.03,v.getZ()-3,new ItemStack(Items.DIRT));
        first.setDeltaMovement(Vec3.ZERO);
        h.getLevel().addFreshEntity(first);
        a.mind=new Awakening(a,zone(a),DIRT,1);
        h.onEachTick(()->{
            var m=a.mind;
            if(m.phase!=Awakening.Phase.COMPLETED) return;
            if(m.count()<=2) {
                var target=m.count()==1?start:start.add(3,0,2);
                var drop=new ItemEntity(h.getLevel(),target.x,target.y+.03,target.z,new ItemStack(Items.DIRT));
                drop.setDeltaMovement(Vec3.ZERO);
                h.getLevel().addFreshEntity(drop);
                a.mind=new Awakening(a,zone(a),DIRT,m.count()+1);
                return;
            }
            var f=m.feedback.getFirst();
            System.out.println("MOTOR_COST,"+a.experience.state().total()+","+f.context()+","+f.distance()+","+f.prediction()+","+f.ticks());
            h.assertTrue(a.experience.state().total()==6 && f.context()==Experience.Context.OTHER
                    && f.step().leg().length()>3 && f.distance()>3 && f.prediction()==f.baseline()
                    && Math.abs(f.prediction()-f.ticks())<=1,"separate feedback "+m.feedback);
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="motor",timeoutTicks=260)
    public static void changedCorridor(GameTestHelper h) {
        var a=centered(h);
        var v=a.body;
        var level=h.getLevel();
        var start=v.blockPosition();
        var edge=start.east();
        var item=new ItemEntity(level,v.getX()+2,v.getY()+.03,v.getZ()+2,new ItemStack(Items.DIRT));
        item.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(item);
        var area=zone(a);
        var m=a.mind=new Awakening(a,area,DIRT,1);
        int[] stage={0};
        h.onEachTick(()->{
            if(stage[0]==0 && m.current!=null && m.current.age==1) {
                h.assertTrue(m.current.step.leg().length()>2,"expected oblique path");
                level.setBlockAndUpdate(edge,Blocks.STONE.defaultBlockState());
                stage[0]++;
            }
            if(stage[0]==1 && m.failures>0) {
                h.assertTrue(v.getBoundingBox().maxX<=edge.getX() && m.count()==0 &&
                        m.feedback.getLast().result().detail()==Detail.UNVERIFIED,"generic refusal");
                level.removeBlock(edge,false);
                stage[0]++;
            }
            if(m.phase!=Awakening.Phase.COMPLETED && h.getTick()<240) return;
            System.out.println("MOTOR_RECOVER,"+stage[0]+","+m.phase+","+m.attempts+","+m.count());
            h.assertTrue(stage[0]==2 && m.attempts>=2 && m.count()==1 && item.isRemoved(),"replan "+m.reason);
            a.disable();
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="motor")
    public static void sameVisibleCorridor(GameTestHelper h) {
        var a=centered(h);
        var area=zone(a);
        var v=a.body;
        var level=h.getLevel();
        var book=RebirthBeyondVillagers.FKB.active(level.getServer());
        var item=new ItemEntity(level,v.getX()+2,v.getY()+.03,v.getZ()+2,new ItemStack(Items.DIRT));
        item.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(item);
        var m=new Awakening(a,area,DIRT,1);
        var edge=v.blockPosition().east();
        var before=WorkSight.read(a,area,book,DIRT);
        java.util.function.Function<WorkSight,Planning.Plan> solve=sight->Planning.solve(sight.view(),
                new Planning.Input(m.goal,sight.scene(),book.harvest(),Set.of(),Set.of(),512));
        var open=solve.apply(before);
        h.assertTrue(open.source()!=null && open.steps().get(0).leg().length()>2,"positive observation");
        for(var hidden:List.of(Blocks.AIR,Blocks.OAK_LOG,Blocks.WATER)) {
            level.setBlockAndUpdate(edge.below(2),hidden.defaultBlockState());
            var next=WorkSight.read(a,area,book,DIRT);
            h.assertTrue(before.equivalent(next) && before.view().equals(next.view())
                    && open.equals(solve.apply(next)),"hidden content "+hidden);
            System.out.println("MOTOR_BOUNDARY,"+hidden+",sameInput,samePlan");
        }
        level.setBlockAndUpdate(edge,Blocks.STONE.defaultBlockState());
        var blocked=WorkSight.read(a,area,book,DIRT);
        h.assertTrue(!before.equivalent(blocked) && !open.steps().equals(solve.apply(blocked).steps()),"changed input");
        a.disable();
        h.succeed();
    }

    @GameTest(template="lab",batch="motor")
    public static void vanillaControl(GameTestHelper h) {
        var a=centered(h);
        var v=a.body;
        var start=v.position();
        h.onEachTick(()->{
            v.getMoveControl().setWantedPosition(start.x+2,start.y,start.z+1,1);
            if(h.getTick()!=25) return;
            System.out.println("MOTOR_VANILLA_CONTROL,"+v.position().distanceTo(start));
            h.assertTrue(v.position().distanceTo(start)<.01,"controller conflict during exclusive AI");
            v.getMoveControl().setWantedPosition(start.x,start.y,start.z,0);
            a.disable();
            h.succeed();
        });
    }
}

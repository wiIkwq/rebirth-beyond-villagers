package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Planning;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

/** Paired, predeclared in SCENARIOS. Fixture reset and counterfactual solves are test-only. */
@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ExperienceTrial {
    @GameTest(template="lab",timeoutTicks=5800)
    public static void transfer(GameTestHelper h) {
        var trial=new Series(h);
        h.onEachTick(trial::advance);
    }
    private static final class Series {
        final GameTestHelper h;
        final BlockPos origin;
        final Villager v;
        Residents a,previousOwner;
        BlockPos block;
        Memory frozen;
        int row,pair,reversals;
        long start;
        Plan prior,adapted;
        Series(GameTestHelper helper) {
            h=helper;
            origin=h.absolutePos(new BlockPos(4,2,4));
            v=BoundaryTests.spawn(h.getLevel(),origin);
            v.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,6000));
            System.out.println("EL,row,pair,mode,phase,reason,time,stock,first,cost,prefix,prior,priorCost,adapted,adaptedCost,changed,n,bytes,workerNs,recordNs,nodes,paths,failures,steps");
        }
        void begin() {
            // Reactivation requires the previous terminal journal write to settle.
            if(row>0 && !AwakeTests.settled(h,previousOwner)) return;
            if(row==28) {
                h.assertTrue(frozen.total()>=4,"no support");
                h.assertTrue(reversals>0,"no causal decision change");
                h.succeed();
                return;
            }
            pair=row<4?-1:(row-4)/2;
            var mode=row<4?Mode.ON:(row+pair)%2==0?Mode.OFF:Mode.FROZEN;
            var dir=Direction.from2DDataValue(pair<0?0:pair%4);
            v.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
            v.setDeltaMovement(Vec3.ZERO);
            v.move(MoverType.SELF,new Vec3(0,-.01,0));
            v.getInventory().clearContent();
            a=Residents.enable(v);
            h.assertTrue(a!=null,"reactivation after journal settlement");
            a.experience.mode=mode;
            if(row==4) frozen=a.experience.state();
            if(row>=4) h.assertTrue(frozen.equals(a.experience.state()),"frozen precondition");
            var point=Vec3.atBottomCenterOf(origin.relative(dir,row<4?3:2));
            var drop=new ItemEntity(h.getLevel(),point.x,point.y+.03,point.z,new ItemStack(Items.DIRT));
            drop.setDeltaMovement(Vec3.ZERO);
            // Keep the two alternative sources distinct. In 1.20.1 this
            // fixture age excludes merging without disabling playerTouch.
            if(pair>=4) drop.setUnlimitedLifetime();
            h.getLevel().addFreshEntity(drop);
            if(pair>=4) {
                block=origin.relative(pair<8?dir.getClockWise():dir.getCounterClockWise());
                h.getLevel().setBlockAndUpdate(block,Blocks.DIRT.defaultBlockState());
            }
            a.mind=new Awakening(a,zone(a),DIRT,1);
            start=h.getTick();
            prior=adapted=null;
        }
        void ablate(Awakening m) {
            var sight=m.sight;
            var rules=RebirthBeyondVillagers.FKB.active(v.getServer()).harvest();
            var input=new Input(m.goal,sight.scene(),rules,Set.of(),Set.of(),512);
            prior=Planning.solve(sight.view(),input);
            var estimate=frozen.estimate(sight.view().observedAt().value());
            adapted=Planning.solve(sight.view(),new Input(input.goal(),input.scene(),input.rules(),
                    input.visited(),input.avoid(),input.budget(),null,estimate));
        }
        static String source(Plan plan) {
            return plan==null || plan.source()==null?"-":plan.source().form().kind().name();
        }
        void advance() {
            if(a==null) { begin(); return; }
            var m=a.mind;
            if(pair>=0 && prior==null && m.pending!=null) ablate(m);
            var elapsed=h.getTick()-start;
            boolean done=m.phase==Awakening.Phase.COMPLETED;
            boolean unsafe=m.reason.contains("UNCERTAIN") || m.reason.contains("RECONCILIATION");
            if(!done && elapsed<200 && !unsafe) return;
            var first=m.history.peekFirst();
            var steps=m.feedback.stream().map(f->f.step().action()+":"+f.execution()+":"+f.result().detail()
                    +":"+f.baseline()+":"+f.prediction()+":"+f.ticks()+":"+f.guardWait()+":"+f.planLatency()
                    +":"+Experience.eligible(f.step().action(),f.context(),f.execution(),f.result(),f.uninterrupted()))
                    .collect(Collectors.joining("|"));
            var state=a.experience.state();
            int bytes=v.getPersistentData().getByteArray(IndividualMemory.KEY).length;
            System.out.println("EL,"+row+","+pair+","+a.experience.mode+","+m.phase+","+m.reason+","+elapsed+","+m.count()
                    +","+source(first)+","+(first==null?0:first.cost())+","+(first==null?0:first.prefixCost())
                    +","+source(prior)+","+(prior==null?0:prior.cost())+","+source(adapted)+","+(adapted==null?0:adapted.cost())
                    +","+(first!=null && first.changedSource())+","+state.total()+","+bytes+","+m.workerNs+","+m.learningNs
                    +","+m.nodes+","+m.paths+","+m.failures+","+steps);
            AwakeTests.dirtBalance(h,m,origin,block,"EL_BALANCE,"+row);
            h.assertTrue(!unsafe && bytes<=1024 && (!done || m.count()==1),"unsafe outcome "+m.reason);
            if(pair>=0) {
                if(pair>=4 && prior!=null && !Objects.equals(prior.source(),adapted.source())) reversals++;
                h.assertTrue(frozen.equals(state),"held-out update");
                if(first!=null && prior!=null && m.stale==0 && m.attempts==m.planNumber) {
                    var expected=a.experience.mode==Mode.OFF?prior:adapted;
                    h.assertTrue(Objects.equals(first.source(),expected.source()) && first.cost()==expected.cost(),"replay");
                }
            }
            previousOwner=a;
            a.disable();
            if(block!=null) h.getLevel().removeBlock(block,false);
            for(var item:h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(origin).inflate(4)))
                if(item.getItem().is(Items.DIRT)) item.discard();
            a=null;
            row++;
        }
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.Kind;
import dev.rebirth.beyondvillagers.foundation.Rcm.Ref;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ReviewBusyTests {
    private static final Ref LOG=new Ref(Kind.ITEM,"minecraft:oak_log");

    private static final class Case {
        final Residents owner;
        final Demand policy;
        int checks;

        Case(GameTestHelper h,int x,int z,boolean missingHistory) {
            var body=h.spawn(EntityType.VILLAGER,x,2,z);
            if(missingHistory) {
                // Journal captures historyExpected at activation, before the first review.
                var tag=new CompoundTag();
                tag.putInt("schema",1);
                tag.putUUID("world",WorldClock.of(body.getServer()).world());
                tag.putUUID("agent",body.getUUID());
                tag.putUUID("operation",UUID.randomUUID());
                body.getPersistentData().put(GoalCheckpoint.KEY,tag);
            }
            owner=Residents.enable(body);
            h.assertTrue(owner!=null && GoalCheckpoint.compatible(owner) && body.getInventory().isEmpty(),"fixture");
            var area=new BodyAction.Area(h.getLevel(),body.blockPosition(),1,()->{ checks++; return true; });
            policy=owner.demand=new Demand(area,LOG,1,1);
        }

        void busy(GameTestHelper h,long start) {
            var before=owner.body.getPersistentData().copy();
            var probe=OperationGuard.review(owner.body).getNow(null);
            h.assertTrue(probe!=null && !probe.clean() && probe.summary().equals("BUSY"),"expected BUSY");
            // Replay three periods synchronously so the global semaphore never spans a tick.
            for(int i=0;i<3*Demand.PERIOD;i++) {
                h.assertTrue(!policy.evaluate(owner,start+i,true),"BUSY charged perception");
                h.assertTrue(checks==1+i/Demand.PERIOD,"unexpected BUSY evaluation cadence");
                h.assertTrue(owner.mind==null && policy.generated==0 && owner.demand==policy
                        && before.equals(owner.body.getPersistentData()),"BUSY changed goal or persistent data");
            }
        }

        void verifyGoal(GameTestHelper h) {
            var goal=owner.mind;
            h.assertTrue(owner.demand==policy && policy.generated==1 && goal!=null,
                    "same policy did not recover exactly once after BUSY, generated="+policy.generated);
            var tag=owner.body.getPersistentData().getCompound(policy.key);
            h.assertTrue(tag.hasUUID("agent") && tag.getUUID("agent").equals(owner.id.id())
                    && tag.hasUUID("goal") && tag.getUUID("goal").equals(goal.goalId),"wrong owner or goal");
        }
    }

    private static Semaphore capacity() {
        try {
            var field=OperationGuard.class.getDeclaredField("capacity");
            field.setAccessible(true);
            return (Semaphore)field.get(null);
        } catch(ReflectiveOperationException e) {
            throw new IllegalStateException("OperationGuard.capacity unavailable",e);
        }
    }

    @GameTest(template="lab",batch="fa2_review_busy",timeoutTicks=300)
    public static void retryAfterBusy(GameTestHelper h) {
        var first=new Case(h,2,2,false);
        var second=new Case(h,6,2,false);
        var cancelled=new Case(h,2,6,false);
        var missing=new Case(h,6,6,true);
        var cases=List.of(first,second,cancelled,missing);
        var start=WorldClock.of(h.getLevel().getServer()).tick().value();
        var capacity=capacity();
        int held=capacity.drainPermits();
        try {
            h.assertTrue(held>0,"no free review capacity before test");
            for(var c:cases) c.busy(h,start);
            cancelled.owner.cancelGoal();
        } finally {
            capacity.release(held);
        }

        // Leave the original policies attached. Residents.cycle drives real async review and follow-up periods.
        var history=OperationGuard.review(missing.owner.body);
        h.runAfterDelay(12*Demand.PERIOD,()->{
            try {
                var result=history.getNow(null);
                h.assertTrue(result!=null && result.summary().equals("MISSING_HISTORY"),"missing history fixture");
                h.assertTrue(cancelled.owner.demand==null && cancelled.checks==3,"cancelled policy retried");
                h.assertTrue(missing.owner.demand==missing.policy && missing.checks>3,"missing history never revisited");
                for(var c:List.of(cancelled,missing))
                    h.assertTrue(c.owner.mind==null && c.policy.generated==0
                            && !c.owner.body.getPersistentData().contains(c.policy.key),"unsafe goal after BUSY");
                first.verifyGoal(h);
                second.verifyGoal(h);
                h.assertTrue(!first.owner.mind.goalId.equals(second.owner.mind.goalId),"shared goal");
            } finally {
                for(var c:cases) c.owner.disable();
            }
            h.succeed();
        });
    }
}

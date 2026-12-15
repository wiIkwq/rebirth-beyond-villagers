package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Communication;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class CommunicationTests {
    /** Codec fault injection only. No fixture from this test is used for decision measurements. */
    @GameTest(template="lab",batch="dialogue")
    public static void reportOwnership(GameTestHelper h) {
        var data=new CompoundTag();
        var owner=new AgentId(UUID.randomUUID(),UUID.randomUUID());
        var sender=new AgentId(owner.world(),UUID.randomUUID());
        var memory=new IndividualMemory(data,owner,0);
        var personal=Memory.empty(sender);
        for(int i=0;i<6;i++) personal=personal.observe(sender,new Sample(UUID.randomUUID(),UUID.randomUUID(),1,10*i,10,9));
        var q=Communication.ask(UUID.randomUUID(),100);
        var reply=Communication.answer(q,personal,102);
        // Isolate the semantic and persistence path from caller setup, scheduling and optics.
        var mx=java.lang.management.ManagementFactory.getThreadMXBean();
        boolean cpu=mx.isCurrentThreadCpuTimeSupported() && mx.isThreadCpuTimeEnabled();
        var heap=mx instanceof com.sun.management.ThreadMXBean bean && bean.isThreadAllocatedMemorySupported()
                && bean.isThreadAllocatedMemoryEnabled()?bean:null;
        long tid=Thread.currentThread().getId();
        for(int i=0;i<120;i++) {
            var recipient=new IndividualMemory(new CompoundTag(),owner,100);
            recipient.communication=Mode.ON;
            var token=UUID.randomUUID();
            long allocated=heap==null?0:heap.getThreadAllocatedBytes(tid);
            long start=cpu?mx.getCurrentThreadCpuTime():0;
            var question=Communication.ask(token,100);
            var response=Communication.answer(question,personal,102);
            boolean accepted=recipient.receive(question,response,104);
            long ns=cpu?mx.getCurrentThreadCpuTime()-start:-1;
            long bytes=heap==null?-1:heap.getThreadAllocatedBytes(tid)-allocated;
            h.assertTrue(accepted,"codec");
            if(i>=20) System.out.println("CL_CODEC,"+i+","+ns+","+bytes);
        }
        for(var mode:List.of(Mode.OFF,Mode.FROZEN)) {
            memory.communication=mode;
            h.assertTrue(!memory.receive(q,reply,104) && data.isEmpty(),"unauthorized write");
        }
        memory.communication=Mode.ON;
        h.assertTrue(memory.receive(q,reply,104) && !memory.receive(q,reply,104),"duplicate");
        var key=IndividualMemory.CL_KEY;
        var channels=data.copy();
        var training=new IndividualMemory(channels,owner,1000);
        training.observation(Mode.ON);
        for(int i=0;i<4;i++) training.observe(owner,new dev.rebirth.beyondvillagers.awake.ObservedMotion.Episode(
                i*40+1,i*40+15,0,i%2==0?2:-2),1000);
        for(int mask=0;mask<4;mask++) {
            var raw=channels.copy();
            raw.putByteArray(IndividualMemory.KEY,new byte[]{1});
            if((mask&1)!=0) raw.putByteArray(IndividualMemory.OBS_KEY,new byte[]{2});
            if((mask&2)!=0) raw.putByteArray(IndividualMemory.CL_KEY,new byte[]{3});
            var before=raw.copy();
            for(var el:Mode.values()) for(var ol:Mode.values()) for(var cl:Mode.values()) {
                var test=new IndividualMemory(raw,owner,1000);
                test.mode=el;
                test.observation(ol);
                test.communication=cl;
                var basis=test.snapshot(1000,Context.FLAT_EMPTY).basis();
                if(ol!=Mode.OFF && (mask&1)==0) h.assertTrue(basis==Basis.OBSERVED,"lost OL "+basis);
                else if(cl!=Mode.OFF && (mask&2)==0) h.assertTrue(basis==Basis.REPORTED,"lost CL "+basis);
                else h.assertTrue(basis!=Basis.REPORTED && basis!=Basis.OBSERVED,"corrupt evidence");
                h.assertTrue(test.reply(q,102)==null && before.equals(raw),"rewrite or relay");
            }
        }
        System.out.println("MEMORY_MATRIX,108");
        var conflict=new IndividualMemory(data.copy(),owner,104);
        conflict.communication=Mode.ON;
        var slower=Memory.empty(sender);
        for(int i=0;i<6;i++) slower=slower.observe(sender,new Sample(UUID.randomUUID(),UUID.randomUUID(),1,110+10*i,10,11));
        var second=Communication.ask(UUID.randomUUID(),200);
        h.assertTrue(conflict.receive(second,Communication.answer(second,slower,202),204)
                && conflict.reports().entries().size()==2 && conflict.snapshot(204,Context.FLAT_EMPTY).basis()==Basis.DISPUTED,
                "unresolved conflict");
        byte[] saved=data.getByteArray(key).clone();
        var loaded=new IndividualMemory(data,owner,104);
        var flat=Context.FLAT_EMPTY;
        h.assertTrue(loaded.snapshot(104,flat).ticks()==10,"OFF");
        loaded.communication=Mode.FROZEN;
        h.assertTrue(loaded.snapshot(104,flat).ticks()==9 && loaded.snapshot(104,Context.OTHER).ticks()==10
                && loaded.snapshot(24101,flat).basis()==Basis.STALE && loaded.state().total()==0
                && loaded.observed().total()==0,"context or contamination");
        loaded.communication=Mode.ON;
        loaded.mode=Mode.ON;
        h.assertTrue(loaded.reply(Communication.ask(UUID.randomUUID(),120),122)==null,"forwarding");
        h.assertTrue(!new IndividualMemory(data,sender,104).reportError().isEmpty()
                && !new IndividualMemory(data,owner,103).reportError().isEmpty(),"wrong owner/time");
        var damaged=saved.clone();
        damaged[79]^=1;
        for(byte[] invalid:List.of(damaged,new byte[0],new byte[513])) {
            data.putByteArray(key,invalid);
            var broken=new IndividualMemory(data,owner,120);
            broken.communication=Mode.ON;
            h.assertTrue(!broken.reportError().isEmpty() && broken.snapshot(120,flat).ticks()==10
                    && !broken.receive(q,reply,104) && Arrays.equals(data.getByteArray(key),invalid),"quarantine");
        }
        System.out.println("CL_STORAGE,"+saved.length+",price=9,expired=true,forwarded=false,corruption=quarantined");
        h.succeed();
    }

    @GameTest(template="lab",batch="dialogue")
    public static void audience(GameTestHelper h) {
        var p=isolatedFloor(h,true);
        var a=resident(h,p);
        var b=resident(h,p.south(3));
        h.runAtTickTime(5,()->{
            h.assertTrue(a.perception.interlocutor(a)!=null,"visible");
            h.getLevel().setBlockAndUpdate(p.south().above(),Blocks.STONE.defaultBlockState());
            h.assertTrue(a.perception.interlocutor(a)==null,"through wall");
            h.getLevel().removeBlock(p.south().above(),false);
            b.body.setInvisible(true);
            h.assertTrue(a.perception.interlocutor(a)==null,"invisible");
            b.body.setInvisible(false);
            b.body.moveTo(p.getX()+.5,p.getY(),p.getZ()+5.5,0,0);
            h.assertTrue(a.perception.interlocutor(a)==null,"out of range");
            b.body.moveTo(p.getX()+.5,p.getY(),p.getZ()+3.5,0,0);
            var c=resident(h,p.east(2));
            h.assertTrue(a.perception.interlocutor(a)==null,"ambiguous");
            System.out.println("CL_AUDIENCE,visible,wall,invisible,distance,ambiguous");
            for(var v:List.of(a,b,c)) { v.disable(); v.body.discard(); }
            isolatedFloor(h,false);
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="dialogue",timeoutTicks=100)
    public static void competingQuestions(GameTestHelper h) {
        // Isolated channel probe. The synthetic proposal never reaches a planner or a motor.
        var p=isolatedFloor(h,true);
        var a=resident(h,p.north(3));
        var b=resident(h,p);
        var c=resident(h,p.south(3));
        var left=new Conversation();
        var right=new Conversation();
        var prior=Estimate.prior(Basis.OFF);
        var proposal=new dev.rebirth.beyondvillagers.awake.Planning.Plan(
                dev.rebirth.beyondvillagers.awake.Planning.Status.PARTIAL,
                List.of(),null,1,1,0,0,2,10,false,true);
        h.runAtTickTime(5,()->{
            long now=b.clock.last().value();
            for(var actor:List.of(a,b,c)) {
                actor.experience.communication=Mode.ON;
                actor.body.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(0,-.01,0));
            }
            h.assertTrue(left.start(a,proposal,prior,UUID.randomUUID(),now)
                    && b.listeningUntil==now+Communication.DURATION,"initial address");
            h.assertTrue(right.start(c,proposal,prior,UUID.randomUUID(),now)
                    && b.listeningUntil==now+Communication.DURATION,"busy endpoint");
            b.body.discard();
            h.assertTrue(!Residents.active.containsKey(b.id.id()),"removed endpoint");
            for(int delay=1;delay<=Communication.DURATION;delay++) {
                left.advance(a,now+delay);
                right.advance(c,now+delay);
                h.assertTrue(left.waiting()==(delay<Communication.DURATION) && left.waiting()==right.waiting()
                        && left.delivered+right.delivered+left.rejected+right.rejected==0,"observable silence");
            }
            h.assertTrue(!right.start(c,proposal,prior,UUID.randomUUID(),now+10),"second request");
            System.out.println("CHANNEL041,2,removed,busy,4,0");
            for(var actor:List.of(a,c)) { actor.disable(); actor.body.discard(); }
            isolatedFloor(h,false);
            h.succeed();
        });
    }

    @GameTest(template="lab",batch="dialogue",timeoutTicks=100)
    public static void cancelQuestion(GameTestHelper h) {
        var p=isolatedFloor(h,true);
        var a=resident(h,p);
        var b=resident(h,p.south(3));
        a.experience.communication=b.experience.communication=Mode.ON;
        var end=Vec3.atBottomCenterOf(p.east(2));
        var item=new ItemEntity(h.getLevel(),end.x,end.y+.03,end.z,new ItemStack(Items.DIRT));
        item.setDeltaMovement(Vec3.ZERO);
        h.getLevel().addFreshEntity(item);
        h.getLevel().setBlockAndUpdate(p.north(),Blocks.DIRT.defaultBlockState());
        var goal=new Awakening(a,zone(a),DIRT,1);
        h.runAtTickTime(5,()->{
            a.body.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(0,-.01,0));
            h.assertTrue(BodyAction.startContext(a.body)==Context.FLAT_EMPTY,"ground");
            a.mind=goal;
        });
        h.onEachTick(()->{
            if(!goal.conversation.waiting()) return;
            a.cancelGoal();
            h.runAfterDelay(7,()->{
                h.assertTrue(goal.conversation.depth()==0 && goal.conversation.delivered==0
                        && a.experience.reports().entries().isEmpty() && a.mind==null && goal.actions==0
                        && item.isAlive() && h.getLevel().getBlockState(p.north()).is(Blocks.DIRT),"late reply/effect");
                System.out.println("CL_CANCEL,pending=0,delivered=0,actions=0");
                item.discard();
                h.getLevel().removeBlock(p.north(),false);
                for(var v:List.of(a,b)) { v.disable(); v.body.discard(); }
                isolatedFloor(h,false);
                h.succeed();
            });
        });
    }
}

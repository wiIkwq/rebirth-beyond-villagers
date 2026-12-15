package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.ObservedMotion.Episode;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ObservationTests {
    @GameTest(template="lab",batch="optical")
    public static void provenance(GameTestHelper h) {
        var a=MotorTests.centered(h);
        var id=a.id;
        var foreign=new AgentId(id.world(),UUID.randomUUID());
        var tag=new CompoundTag();
        var m=new IndividualMemory(tag,id,1000);
        var key=IndividualMemory.OBS_KEY;
        var event=new Episode(1,15,0,2);
        m.observe(id,event,1000);
        h.assertTrue(!tag.contains(key),"OFF wrote");
        m.observation(Mode.ON);
        m.observe(foreign,event,1000);
        h.assertTrue(!tag.contains(key),"wrong observer");
        for(int i=0;i<16;i++) m.observe(id,new Episode(i*40+1,i*40+15,0,i%2==0?2:-2),1000);
        var bytes=tag.getByteArray(key).clone();
        var copy=new IndividualMemory(tag,id,1000);
        h.assertTrue(bytes.length<=512 && copy.observed().equals(m.observed()) &&
                copy.snapshot(1000,Context.FLAT_EMPTY).ticks()==10,"bounded restoration OFF");
        copy.observation(Mode.ON);
        copy.observe(id,event,1000);
        copy.observe(id,copy.observed().recent().get(11),1000);
        h.assertTrue(copy.observed().total()==16 && copy.snapshot(1000,Context.FLAT_EMPTY).basis()==Basis.OBSERVED,"replay");
        var slow=new Episode(700,718,2,0);
        copy.observation(Mode.FROZEN);
        copy.observe(id,slow,1000);
        h.assertTrue(Arrays.equals(bytes,tag.getByteArray(key)) && copy.snapshot(1000,Context.OTHER).ticks()==10,"freeze/context");
        var speed=a.body.getAttribute(Attributes.MOVEMENT_SPEED);
        speed.setBaseValue(.12);
        h.assertTrue(copy.snapshot(1000,BodyAction.startContext(a.body)).ticks()==10,"incompatible self");
        h.assertTrue(!new IndividualMemory(tag,foreign,1000).observationError().isEmpty() &&
                !new IndividualMemory(tag,id,2).observationError().isEmpty(),"wrong owner or clock");
        copy.observation(Mode.ON);
        copy.observe(id,slow,1000);
        h.assertTrue(copy.snapshot(1000,Context.FLAT_EMPTY).basis()==Basis.DISPUTED &&
                copy.observed().recent().contains(slow),"dispute");
        for(int i:new int[]{0,4,85,-1,-2}) {
            var bad=i==-1?new byte[513]:i==-2?new byte[6]:bytes.clone();
            if(i>=0) {
                bad[i]^=1;
                if(i<80) {
                    var hash=GuardFile.digest();
                    hash.update(bad,0,bad.length-32);
                    System.arraycopy(hash.digest(),0,bad,bad.length-32,32);
                }
            }
            tag.putByteArray(key,bad);
            var broken=new IndividualMemory(tag,id,1000);
            broken.observation(Mode.ON);
            broken.observe(id,event,1000);
            h.assertTrue(!broken.observationError().isEmpty() && broken.error().isEmpty() &&
                    Arrays.equals(tag.getByteArray(key),bad),"isolated quarantine "+i);
        }
        System.out.println("OL_RESTORE,"+bytes.length+",16,owner,clock,checksum,version,replay,conflict,slowSelf");
        a.disable();
        a.body.discard();
        h.succeed();
    }

    @GameTest(template="lab",batch="optical",timeoutTicks=210)
    public static void interruptedView(GameTestHelper h) {
        var p=AwakeTests.isolatedFloor(h,true);
        var a=AwakeTests.resident(h,p);
        var v=BoundaryTests.spawn(h.getLevel(),p.offset(-1,0,3));
        v.setNoAi(true);
        a.experience.observation(Mode.ON);
        boolean[] seen=new boolean[3];
        h.onEachTick(()->{
            long t=h.getTick();
            if(t==31 || t==36) for(int x=-2;x<=2;x++) for(int y=0;y<3;y++)
                h.getLevel().setBlockAndUpdate(p.offset(x,y,1),(t==31?Blocks.STONE:Blocks.AIR).defaultBlockState());
            if(t>=22 && t<43 || t>=75 && t<96)
                v.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(t<50?.14:-.14,-.08,0));
            var view=a.perception.critical;
            if(view==null) return;
            boolean visible=view.sightings().stream().anyMatch(s->s.kind()==dev.rebirth.beyondvillagers.foundation.AgentView.Appearance.CREATURE);
            if(t==27) seen[0]=visible;
            if(t==34) seen[1]=!visible;
            if(t==41) seen[2]=visible;
            if(t==70) h.assertTrue(seen[0] && seen[1] && seen[2] && a.experience.observed().total()==0,"occlusion");
            if(t==120) {
                System.out.println("OL_LOSS,"+Arrays.toString(seen)+","+a.experience.observed().total());
                h.assertTrue(a.experience.observed().total()==1,"unobstructed control");
                v.discard();
                a.disable();
                a.body.discard();
                AwakeTests.isolatedFloor(h,false);
                h.succeed();
            }
        });
    }

    @GameTest(template="lab",batch="optical",timeoutTicks=215)
    public static void incompatibleDemonstrator(GameTestHelper h) {
        var p=AwakeTests.isolatedFloor(h,true);
        var a=AwakeTests.resident(h,p);
        var v=BoundaryTests.spawn(h.getLevel(),p.offset(-1,0,3));
        v.setNoAi(true);
        a.experience.observation(Mode.ON);
        h.onEachTick(()->{
            long t=h.getTick();
            if(t<120 && t%40>=19 && t%40<31)
                v.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(t/40%2==0?.25:-.25,-.08,0));
            if(t!=140) return;
            long now=WorldClock.of(h.getLevel().getServer()).tick().value();
            var observed=a.experience.observationEstimate(now);
            System.out.println("OL_FAST,"+observed.count()+","+observed.basis()+","+observed.ticks());
            h.assertTrue(observed.count()==3 && observed.basis()==Basis.INCOMPATIBLE &&
                    a.experience.snapshot(now,Context.FLAT_EMPTY).ticks()==10,"unsupported pace");
            v.discard();
            a.disable();
            a.body.discard();
            AwakeTests.isolatedFloor(h,false);
            h.succeed();
        });
    }

    /** Paired, unmodified RPE path on the server thread. Discard both transient tracks. */
    @GameTest(template="lab",batch="optical",timeoutTicks=175)
    public static void costOfWatching(GameTestHelper h) {
        var p=AwakeTests.isolatedFloor(h,true);
        var a=AwakeTests.resident(h,p);
        var v=BoundaryTests.spawn(h.getLevel(),p.offset(1,0,3));
        v.setNoAi(true);
        var mx=java.lang.management.ManagementFactory.getThreadMXBean();
        boolean cpu=mx.isCurrentThreadCpuTimeSupported() && mx.isThreadCpuTimeEnabled();
        var heap=mx instanceof com.sun.management.ThreadMXBean bean && bean.isThreadAllocatedMemorySupported()
                && bean.isThreadAllocatedMemoryEnabled()?bean:null;
        var off=new Perception();
        var on=new Perception();
        h.onEachTick(()->{
            long t=h.getTick(),now=WorldClock.of(h.getLevel().getServer()).tick().value();
            if(t<4) return;
            for(int pass=0;pass<2;pass++) {
                boolean study=(t+pass)%2==0;
                a.experience.observation(study?Mode.ON:Mode.OFF);
                var session=study?on:off;
                long tid=Thread.currentThread().getId();
                long allocated=heap==null?0:heap.getThreadAllocatedBytes(tid);
                long start=cpu?mx.getCurrentThreadCpuTime():0;
                session.fast(a,now,6);
                long ns=cpu?mx.getCurrentThreadCpuTime()-start:-1;
                long bytes=heap==null?-1:heap.getThreadAllocatedBytes(tid)-allocated;
                if(t>=24) System.out.println("OL_CPU,"+t+","+a.experience.observation()+","+ns+","+bytes);
            }
            a.experience.observation(Mode.OFF);
            h.assertTrue(off.critical.equals(on.critical) && on.attention.study(on.tracks.recent(),now,
                    on.critical.pose()).isPresent(),"different optical input");
            if(t==123) {
                h.assertTrue(a.experience.observed().total()==0,"stationary evidence");
                v.discard();
                a.disable();
                a.body.discard();
                AwakeTests.isolatedFloor(h,false);
                h.succeed();
            }
        });
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

/** Five groups plus an untrained speaker control, one fixture at a time. The fixture never supplies evidence to Learning. */
@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class CommunicationTrial {
    @GameTest(template="lab",batch="dialogue",timeoutTicks=16000)
    public static void hearAndApply(GameTestHelper h) {
        var s=new Series(h);
        h.onEachTick(s::tick);
    }
    static final class Series {
        final GameTestHelper h;
        final BlockPos origin;
        final Villager[] actors=new Villager[6];

        final Set<UUID> identities=new HashSet<>();
        Residents a,speaker;
        Villager trained;
        long started,interrupt;
        int stage,practice,row,group,switched;
        BlockPos block;
        Scene reference;
        List<?> samples;
        Plan prior,ablation;
        Estimate price;
        int peak;
        Series(GameTestHelper h) {
            this.h=h;
            origin=isolatedFloor(h,true);
            System.out.println("CL,group,task,phase,time,stock,source,cost,withoutCL,withoutCost,own,observed,reports,basis,forecast,workerNs,routeNs,motorNs,nodes,paths,attempts,failures,reason,steps,questions,delivered,rejected,peak,channelNs,bytes,prior,priorTicks");
        }
        String label() { return "ABCDEF".substring(group,group+1); }
        Villager fresh(BlockPos p) {
            var v=BoundaryTests.spawn(h.getLevel(),p);
            v.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,18000));
            return v;
        }
        void center(Villager v) {
            v.setNoAi(false);
            v.setNoGravity(false);
            v.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
            v.setDeltaMovement(Vec3.ZERO);
            v.move(MoverType.SELF,new Vec3(0,-.01,0));
            v.getInventory().clearContent();
        }
        void screen(boolean closed) {
            for(int x=-3;x<=3;x++) for(int y=0;y<4;y++)
                h.getLevel().setBlockAndUpdate(origin.offset(x,y,1),(closed?Blocks.STONE:Blocks.AIR).defaultBlockState());
        }

        void activate(Villager v) {
            center(v);
            a=Residents.enable(v);
            h.assertTrue(a!=null && a.experience.reportError().isEmpty(),"activation");
        }
        void train() {
            if(a==null) {
                var v=stage==0?fresh(origin):actors[group];
                activate(v);
                if(stage==0) trained=v;
                a.experience.mode=Mode.ON;
            }
            if(a.mind!=null) {
                if(a.mind.phase!=Awakening.Phase.COMPLETED) {
                    h.assertTrue(h.getTick()-started<200,"practice "+stage+" "+a.mind.reason);
                    return;
                }
                System.out.println("CL_TRAIN,"+stage+","+practice+","+a.experience.state().total()+","+a.experience.state().estimate(now()));
                var v=a.body;
                a.disable();
                activate(v);
                a.experience.mode=Mode.ON;
            }
            if(practice<2) {
                begin(origin.relative(practice++==0?Direction.EAST:Direction.WEST,3));
                return;
            }
            h.assertTrue(a.experience.state().estimate(now()).basis()==Basis.SUPPORTED,"practice");
            park();
            practice=0;
            if(stage==0) {
                // No recipient exists while the speaker learns.
                for(int i=0;i<6;i++) {
                    group=i;
                    actors[i]=fresh(origin);
                    activate(actors[i]);
                    h.assertTrue(identities.add(a.id.id()),"identities");
                    park();
                }
                group=3;
            } else if(stage==1) {
                peer(trained);
                group=0;
            }
            stage++;
        }
        long now() { return WorldClock.of(h.getLevel().getServer()).tick().value(); }
        void peer(Villager v) {
            center(v);
            v.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+3.5,0,0);
            speaker=Residents.enable(v);
            speaker.experience.mode=Mode.FROZEN;
            speaker.experience.communication=Mode.ON;
        }
        // Park the same entity outside the optical and work areas between trials.
        // Replacing a live journal owner would require a clean server checkpoint.
        void park() {
            var v=a.body;
            a.disable();
            v.setNoAi(true);
            v.setNoGravity(true);
            v.moveTo(origin.getX()+group+.5,origin.getY()+22,origin.getZ()+.5,0,0);
            v.setDeltaMovement(Vec3.ZERO);
            a=null;
        }
        void begin(BlockPos at) {
            var p=Vec3.atBottomCenterOf(at);
            var drop=new ItemEntity(h.getLevel(),p.x,p.y+.03,p.z,new ItemStack(Items.DIRT));
            drop.setDeltaMovement(Vec3.ZERO);
            h.getLevel().addFreshEntity(drop);
            a.mind=new Awakening(a,zone(a),DIRT,1);
            started=h.getTick();
            ablation=null;

            price=null;
            peak=0;
            interrupt=0;
        }
        void tick() {
            if(stage==5) {
                if(h.getTick()-started>=4) profile();
                return;
            }
            if(stage<2 || stage==3) { train(); return; }
            boolean initial=stage==2;
            int task=initial?-1:row/5;
            if(a==null) {
                if(!initial) group=(row+task)%5;
                if(group==5) {
                    speaker.disable();
                    speaker.body.discard();
                    peer(fresh(origin.south(3)));
                }
                activate(actors[group]);
                a.experience.mode=Mode.FROZEN;
                a.experience.communication=initial?(group==0 || group==3?Mode.OFF:Mode.ON):Mode.FROZEN;
                var dir=initial?Direction.EAST:Direction.from2DDataValue(task%4);
                if(initial || task>=4) {
                    block=origin.relative(initial || task>=8?dir.getCounterClockWise():dir.getClockWise());
                    h.getLevel().setBlockAndUpdate(block,Blocks.DIRT.defaultBlockState());
                }
                begin(origin.relative(dir,2));
                return;
            }
            var m=a.mind;
            var el=a.experience;
            var chat=m.conversation;
            if(chat.waiting()) {
                peak=Math.max(peak,chat.depth());
                if(interrupt==0) {
                    interrupt=h.getTick();
                    compare(m.sight,false,task,"pending");
                    if(group==1) prior=m.beforeQuestion;
                    else h.assertTrue(prior.equals(m.beforeQuestion),"hidden-state leak");
                }
                var delay=h.getTick()-interrupt;
                if(group==2 && delay==2) screen(true); // after reply generation
                if(group==2 && delay==3) screen(false);
                h.assertTrue(el.reports().entries().isEmpty() && m.plan==null && m.actions==0,"early delivery");
                System.out.println("CL_PENDING,"+label()+","+delay+","+m.beforeQuestion.hashCode()+","+m.submittedWalk.ticks()+","+m.workTicks);
            }
            if(ablation==null && m.plan!=null && m.planNumber==1) {
                price=m.planWalk;
                var sight=m.sight;
                compare(sight,initial?group==0:row%5==0,task,"plan");
                var rules=RebirthBeyondVillagers.FKB.active(h.getLevel().getServer()).harvest();
                var estimate=el.withoutCommunication(sight.view().observedAt().value(),BodyAction.startContext(a.body));
                ablation=Planning.solve(sight.view(),new Input(m.goal,sight.scene(),rules,Set.of(),Set.of(),512,null,estimate));
            }
            long time=h.getTick()-started;
            boolean unsafe=m.reason.contains("UNCERTAIN") || m.reason.contains("RECONCILIATION");
            if(m.phase!=Awakening.Phase.COMPLETED && time<200 && !unsafe) return;
            var first=m.history.peekFirst();
            var steps=m.feedback.stream().map(f->f.step().action()+":"+f.execution()+":"+f.prediction()+":"+f.ticks()
                    +":"+Experience.eligible(f.step().action(),f.context(),f.execution(),f.result(),f.uninterrupted()))
                    .collect(Collectors.joining("|"));
            int count=el.reports().entries().size();
            int bytes=a.body.getPersistentData().getByteArray(IndividualMemory.CL_KEY).length;
            System.out.println("CL,"+label()+","+task+","+m.phase+","+time+","+m.count()+","+source(first)+","+
                    (first==null?0:first.cost())+","+source(ablation)+","+(ablation==null?0:ablation.cost())+","+
                    el.state().total()+","+el.observed().total()+","+count+","+(price==null?"-":price.basis())+","+
                    (first==null?0:first.walkTicks())+","+m.workerNs+","+m.routeNs+","+m.motorNs+","+m.nodes+","+m.paths+","+
                    m.attempts+","+m.failures+","+m.reason+","+steps+","+(chat.asked()?1:0)+","+chat.delivered+","+chat.rejected+
                    ","+peak+","+chat.elapsedNs+","+bytes+","+source(m.beforeQuestion)+","+(m.beforeQuestion==null?0:m.beforeQuestion.walkTicks()));
            dirtBalance(h,m,origin,block,"CL_BALANCE,"+label()+","+task);
            h.assertTrue(!unsafe && (m.phase!=Awakening.Phase.COMPLETED || m.count()>=1),"unsafe "+m.reason);
            boolean received=group==1 || group==4;
            boolean own=group==3 || !initial && group==4;
            h.assertTrue((el.state().total()>=4)==own && el.observed().total()==0 && count==(received?1:0),"origin "+label());
            h.assertTrue(chat.asked()==(initial && group!=0 && group!=3) && chat.delivered==(initial && received?1:0)
                    && chat.rejected==0 && chat.depth()==0,"channel "+label());
            if(own) h.assertTrue(price!=null && price.basis()==Basis.SUPPORTED,"own priority");
            if(task>=4 && group==1 && source(first).equals("ITEM") && source(ablation).equals("BLOCK")) switched++;
            park();
            if(block!=null) h.getLevel().removeBlock(block,false);
            block=null;
            for(var it:h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(origin).inflate(5)))
                if(it.getItem().is(Items.DIRT)) it.discard();
            if(initial) {
                if(++group==6) {
                    speaker.disable();
                    speaker.body.discard();
                    group=4;
                    stage=3;
                }
            } else if(++row==60) {
                h.assertTrue(switched>0,"ablation");
                stage=5;
                started=h.getTick();
                activate(actors[1]);
                peer(actors[3]);
            }
        }
        // Separate replay after measured goals. Only the optical address and own read path are sampled.
        void profile() {
            var mx=java.lang.management.ManagementFactory.getThreadMXBean();
            boolean cpu=mx.isCurrentThreadCpuTimeSupported() && mx.isThreadCpuTimeEnabled();
            var heap=mx instanceof com.sun.management.ThreadMXBean bean && bean.isThreadAllocatedMemorySupported()
                    && bean.isThreadAllocatedMemoryEnabled()?bean:null;
            long tid=Thread.currentThread().getId(),now=now();
            for(int i=0;i<120;i++) for(int pass=0;pass<3;pass++) {
                int part=pass==2?2:(pass+i)%2;
                a.experience.communication=part==0?Mode.OFF:Mode.FROZEN;
                long allocated=heap==null?0:heap.getThreadAllocatedBytes(tid);
                long start=cpu?mx.getCurrentThreadCpuTime():0;
                boolean valid=part==2?a.perception.interlocutor(a)!=null:
                        (a.experience.snapshot(now,Context.FLAT_EMPTY).basis()==Basis.REPORTED)==(part==1);
                long ns=cpu?mx.getCurrentThreadCpuTime()-start:-1;
                long bytes=heap==null?-1:heap.getThreadAllocatedBytes(tid)-allocated;
                h.assertTrue(valid,"profile "+part);
                if(i>=20) System.out.println("CL_CPU,"+i+","+part+","+ns+","+bytes);
            }
            a.disable();
            speaker.disable();
            for(var v:actors) v.discard();
            isolatedFloor(h,false);
            h.succeed();
        }
        void compare(WorkSight sight,boolean reset,int task,String phase) {
            if(reset) {
                reference=sight.scene();
                samples=sight.view().samples();
            }
            h.assertTrue(reference.equals(sight.scene()) && samples.equals(sight.view().samples()), "unequal input "+label()+" "+row);
            // Exact equality above is authoritative. Hashes correlate records within this run only.
            System.out.println("CL_INPUT,"+label()+","+task+","+phase+","+sight.scene().hashCode()+","+
                    sight.view().samples().hashCode()+","+sight.view().samples().size());
        }
        String source(Plan p) { return p==null || p.source()==null?"-":p.source().form().kind().name(); }
    }
}

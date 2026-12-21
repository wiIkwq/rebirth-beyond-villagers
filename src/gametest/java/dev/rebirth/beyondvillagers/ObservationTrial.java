package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

/** Five actual residents, one fixture at a time. The fixture never supplies evidence to Learning. */
@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ObservationTrial {
    @GameTest(template="lab",batch="observation",timeoutTicks=16000)
    public static void compareSources(GameTestHelper h) {
        var s=new Series(h);
        h.onEachTick(s::tick);
    }
    static final class Series {
        final GameTestHelper h;
        final BlockPos origin;
        final Villager[] actors=new Villager[5];
        final CompoundTag[] saved=new CompoundTag[5];
        Residents a,demo;
        BodyAction move;
        int group,row,pass,own;
        long started;
        BlockPos block;
        Plan ablation;
        Estimate firstPrice;
        boolean measured;
        long studyFrames,studyNs;
        int switches;
        Scene reference;
        List<?> samples;
        final Set<UUID> identities=new HashSet<>();
        Series(GameTestHelper h) {
            this.h=h;
            origin=isolatedFloor(h,true);
            System.out.println("OL,group,task,phase,time,stock,source,cost,withoutOL,withoutCost,own,observed,basis,forecast,workerNs,routeNs,motorNs,nodes,paths,attempts,failures,reason,steps");
        }
        String label() { return "ABCDE".substring(group,group+1); }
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
        void teach() {
            if(a==null) {
                var v=fresh(origin);
                center(v);
                a=Residents.enable(v);
                h.assertTrue(identities.add(a.id.id()),"owner reused");
                if(group==2) screen(true);
                demo=Residents.enable(fresh(origin.offset(-1,0,3)));
                a.experience.observation(group==1 || group==2 || group==4?Mode.ON:Mode.OFF);
                started=h.getTick();
                pass=own=0;
                return;
            }
            long age=h.getTick()-started;
            if(demo!=null) {
                var view=a.perception.critical;
                if(view!=null) {
                    var visible=view.sightings().stream().filter(s->s.kind()==dev.rebirth.beyondvillagers.foundation.AgentView.Appearance.CREATURE)
                        .map(s->(s.cell().x()-origin.getX())+":"+(s.cell().y()-origin.getY())+":"+(s.cell().z()-origin.getZ()))
                        .collect(Collectors.joining("|"));
                    h.assertTrue(group!=2 || visible.isEmpty(),"screen leaked");
                    System.out.println("OL_FRAME,"+label()+","+age+","+view.observedAt().value()+","+visible+","+a.experience.observed().total());
                }
                if(age>=20 && (age-20)%45==0 && pass<6) {
                    var to=origin.offset(pass%2==0?2:-1,0,3);
                    move=new BodyAction(demo,zone(demo),new Step(Definition.MOVE_TO,VoxelSensor.cell(to),null,false,
                            new Motor.Leg(3,null)),null);
                    pass++;
                }
                if(move!=null) {
                    var state=move.tick(age);
                    h.assertTrue(state==State.EXECUTING || state==State.COMPLETED,"demo "+state);
                    if(state==State.COMPLETED) {
                        System.out.println("OL_DEMO,"+label()+","+pass+","+age+","+move.distance());
                        move=null;
                    }
                }
                if(age<290) return;
                demo.disable();
                demo.body.discard();
                demo=null;
                if(group==2) screen(false);
                studyFrames=a.experience.frames;
                studyNs=a.experience.studyNs;
                a.experience.observation(Mode.FROZEN);
                a.experience.mode=group>=3?Mode.ON:Mode.OFF;
            }
            if(group>=3) {
                if(a.mind!=null) {
                    if(a.mind.phase!=Awakening.Phase.COMPLETED) {
                        h.assertTrue(age<200,"own practice "+a.mind.reason);
                        return;
                    }
                    // Completion can precede CLOSED. Keep the original actor
                    // and inventory intact until the worker has settled.
                    if(!settled(a.body)) return;
                    System.out.println("OL_OWN,"+label()+","+own+","+age+","+a.experience.state().total());
                    a.disable();
                    center(a.body);
                    a=Residents.enable(a.body);
                    h.assertTrue(a!=null,"practice reactivation after settlement");
                    a.experience.mode=Mode.ON;
                    a.experience.observation(Mode.FROZEN);
                }
                if(own<2) {
                    begin(origin.relative(own++==0?Direction.EAST:Direction.WEST,3));
                    return;
                }
            }
            var el=a.experience;
            var observed=el.observed();
            var tag=a.body.getPersistentData();
            System.out.println("OL_TRAIN,"+label()+","+el.state().total()+","+observed.total()+","+studyFrames+","+studyNs+
                    ","+tag.getByteArray(IndividualMemory.KEY).length+","+tag.getByteArray(IndividualMemory.OBS_KEY).length);
            for(var e:observed.recent())
                System.out.println("OL_EPISODE,"+label()+","+e.first()+","+e.last()+","+e.dx()+","+e.dz()+","+e.pace()+","+e.uncertainty());
            h.assertTrue((group>=3 || el.state().total()==0) && (group==1 || group==4 || observed.total()==0),"source contamination");
            if(group==1 || group==4)
                h.assertTrue(el.observationEstimate(WorldClock.of(h.getLevel().getServer()).tick().value()).basis()==Basis.OBSERVED,
                        "no supported observation "+label());
            h.assertTrue(group<3 || el.state().total()>=4,"missing own practice");
            actors[group]=a.body;
            saved[group]=a.body.getPersistentData().copy();
            park();
            if(++group==5) measured=true;
        }
        boolean settled(Villager v) {
            var gate=OperationGuard.gate(v);
            if(gate==OperationGuard.Gate.WRITING || gate==OperationGuard.Gate.QUEUED) return false;
            h.assertTrue(gate==OperationGuard.Gate.READY,"unexpected journal gate "+gate);
            return true;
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
            firstPrice=null;
        }
        void tick() {
            if(!measured) { teach(); return; }
            int task=row/5;
            if(a==null) {
                group=(row+task)%5;
                var v=actors[group];
                if(!settled(v)) return;
                center(v);
                a=Residents.enable(v);
                h.assertTrue(a!=null,"measurement reactivation after settlement");
                a.experience.mode=Mode.FROZEN;
                a.experience.observation(Mode.FROZEN);
                h.assertTrue(a.experience.error().isEmpty() && a.experience.observationError().isEmpty(),"incompatible");
                var dir=Direction.from2DDataValue(task%4);
                if(task>=4) {
                    block=origin.relative(task<8?dir.getClockWise():dir.getCounterClockWise());
                    h.getLevel().setBlockAndUpdate(block,Blocks.DIRT.defaultBlockState());
                }
                begin(origin.relative(dir,2));
                return;
            }
            var m=a.mind;
            var el=a.experience;
            if(ablation==null && m.plan!=null && m.planNumber==1) {
                firstPrice=m.planWalk;
                var sight=m.sight;
                if(row%5==0) {
                    reference=sight.scene();
                    samples=sight.view().samples();
                }
                h.assertTrue(reference.equals(sight.scene()) && samples.equals(sight.view().samples()),"different test input "+label()+task);
                var rules=RebirthBeyondVillagers.FKB.active(h.getLevel().getServer()).harvest();
                var estimate=el.ownEstimate(sight.view().observedAt().value(),BodyAction.startContext(a.body));
                ablation=Planning.solve(sight.view(),new Input(m.goal,sight.scene(),rules,Set.of(),Set.of(),512,null,estimate));
            }
            long time=h.getTick()-started;
            boolean unsafe=m.reason.contains("UNCERTAIN") || m.reason.contains("RECONCILIATION");
            if(m.phase!=Awakening.Phase.COMPLETED && time<200 && !unsafe) return;
            var first=m.history.peekFirst();
            var steps=m.feedback.stream().map(f->f.step().action()+":"+f.execution()+":"+f.prediction()+":"+f.ticks()
                    +":"+Experience.eligible(f.step().action(),f.context(),f.execution(),f.result(),f.uninterrupted()))
                    .collect(Collectors.joining("|"));
            System.out.println("OL,"+label()+","+task+","+m.phase+","+time+","+m.count()+","+source(first)+","+
                    (first==null?0:first.cost())+","+source(ablation)+","+(ablation==null?0:ablation.cost())+","+
                    el.state().total()+","+el.observed().total()+","+(firstPrice==null?"-":firstPrice.basis())+","+
                    (first==null?0:first.walkTicks())+","+m.workerNs+","+m.routeNs+","+m.motorNs+","+m.nodes+","+m.paths+","+
                    m.attempts+","+m.failures+","+m.reason+","+steps);
            dirtBalance(h,m,origin,block,"OL_BALANCE,"+label()+","+task);
            h.assertTrue(!unsafe && (m.phase!=Awakening.Phase.COMPLETED || m.count()>=1),"unsafe "+m.reason);
            if(firstPrice!=null && group==4)
                h.assertTrue(firstPrice.basis()==Basis.SUPPORTED,"own priority");
            if(task>=4 && group==1 && source(first).equals("ITEM") && source(ablation).equals("BLOCK")) switches++;
            var before=saved[group];
            for(String key:List.of(IndividualMemory.KEY,IndividualMemory.OBS_KEY))
                h.assertTrue(Arrays.equals(before.getByteArray(key),a.body.getPersistentData().getByteArray(key)),"frozen write");
            park();
            if(block!=null) h.getLevel().removeBlock(block,false);
            for(var it:h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(origin).inflate(5)))
                if(it.getItem().is(Items.DIRT)) it.discard();
            if(++row==60) {
                for(var v:actors) v.discard();
                isolatedFloor(h,false);
                h.assertTrue(switches>0,"no change under ablation");
                h.succeed();
            }
        }
        String source(Plan p) { return p==null || p.source()==null?"-":p.source().form().kind().name(); }
    }
}

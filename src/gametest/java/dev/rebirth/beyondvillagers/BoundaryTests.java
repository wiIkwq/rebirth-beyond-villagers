package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import dev.rebirth.beyondvillagers.awake.Planning;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class BoundaryTests {
    @GameTest(template="lab")
    public static void identicalStoneModels(GameTestHelper h) {
        var center=AwakeTests.isolatedFloor(h,true);
        try { OpticalTrial.verify(h.getLevel(),center); }
        finally { AwakeTests.isolatedFloor(h,false); }
        h.succeed();
    }

    private record Result(AgentView view,List<Tracks.Track> tracks,Optional<Attention.Focus> urgent,
                          long due,Delta.Change change,Optional<Attention.Focus> focus,
                          Directions.Plan plan,GeometryCache.Geometry geometry,
                          Map<AgentView.Cell,List<Semantics.Hypothesis>> meanings) {}

    static Villager spawn(ServerLevel level,BlockPos p) {
        var v=EntityType.VILLAGER.create(level);
        v.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
        v.setSilent(true);
        if(!level.addFreshEntity(v)) throw new IllegalStateException("spawn");
        return v;
    }

    // One server tick keeps owner, timestamp, illumination and unrelated world state identical.
    // Replay four logical steps per variant through the actual critical path.
    @GameTest(template="lab",timeoutTicks=120)
    public static void hiddenCrowd(GameTestHelper h) {
        var l=h.getLevel();
        var p=h.absolutePos(new BlockPos(4,2,3));
        int side=(p.getX()&15)<=11?1:-1;
        var eye=spawn(l,p);
        PerceptionTests.geometryOnly(eye);
        var resident=Residents.enable(eye);
        var hidden=p.offset(side*3,0,3);
        var target=p.south(3);
        h.assertTrue((hidden.getX()>>4)==(target.getX()>>4),"registration order must be comparable");
        for(int z=0;z<=4;z++) for(int y=0;y<=2;y++)
            l.setBlockAndUpdate(p.offset(side*2,y,z),Blocks.STONE.defaultBlockState());
        int failures=0;
        for(boolean moving:new boolean[]{false,true}) {
            var reference=new Result[4];
            for(int count:new int[]{0,16,32,64,128}) for(int order=0;order<3;order++) {
                var crowd=new ArrayList<Villager>();
                int index=order==0?0:order==1?count/2:count;
                for(int i=0;i<=count;i++) crowd.add(spawn(l,i==index?target:hidden));
                var control=crowd.get(index);
                var sensor=resident.perception=new Perception();
                var rng=new Random(23456);
                sensor.due=20;
                for(int step=0;step<4;step++) {
                    boolean open=step!=2;
                    for(int x=-1;x<=1;x++) for(int y=0;y<=2;y++)
                        l.setBlockAndUpdate(p.offset(x,y,2),(open?Blocks.AIR:Blocks.STONE).defaultBlockState());
                    eye.setPos(p.getX()+.5-side*(moving?.14*step:0),p.getY(),p.getZ()+.5);
                    control.setPos(target.getX()+.5-(step==0?0:side),target.getY(),target.getZ()+.5);
                    sensor.fast(resident,step,5);
                    var view=sensor.critical;
                    var change=sensor.delta.update(step,view.samples(),view.sightings());
                    var work=SpatialWork.compute(view);
                    var options=Possibility.find(work.geometry().space(),eye.getBbWidth(),eye.getBbHeight());
                    var focus=sensor.attention.choose(view.samples(),change,options,sensor.sounds,view.pose());
                    var plan=Directions.adaptive(Directions.sphere(96,rng.nextDouble()),view.pose(),view.samples(),
                            change,sensor.urgent.or(()->focus).map(Attention.Focus::cell).orElse(null),step,false);
                    var result=new Result(view,sensor.tracks.recent(),sensor.urgent,sensor.due,change,focus,
                            plan,work.geometry(),work.meanings());
                    if(count==0 && order==0) reference[step]=result;
                    var expected=reference[step];
                    boolean seen=view.sightings().stream().anyMatch(s->s.cell().x()==control.blockPosition().getX()
                            && s.cell().z()==control.blockPosition().getZ());
                    boolean same=result.equals(expected);
                    if(seen!=open || view.sightings().size()!=(open?1:0) || !same ||
                            (step==1 && (sensor.urgent.isEmpty() || sensor.due!=3))) failures++;
                    System.out.printf("BOUNDARY,%d,%d,%b,%d,%b,%b,%d,%b,%b,%d,%b,%b,%b%n",count,order,moving,
                            step,open,seen,view.sightings().size(),view.equals(expected.view),sensor.urgent.isPresent(),
                            sensor.due,plan.equals(expected.plan),work.geometry().equals(expected.geometry),same);
                }
                crowd.forEach(Villager::discard);
            }
        }
        resident.disable();
        eye.discard();
        h.assertTrue(failures==0,"hidden crowd mismatches: "+failures);
        h.succeed();
    }
    @GameTest(template="lab")
    public static void edge(GameTestHelper h) {
        var level=h.getLevel();
        var p=h.absolutePos(new BlockPos(3,2,3));
        var eye=spawn(level,p);
        PerceptionTests.geometryOnly(eye);
        var owner=Residents.enable(eye);
        var wall=p.offset(1,0,2);
        int misses=0;
        for(int step=0;step<3;step++) {
            eye.setPos(p.getX()+1.4+step*.03,p.getY(),p.getZ()+.5);
            for(int y=0;y<3;y++) level.setBlockAndUpdate(wall.above(y),
                    (step==1?Blocks.AIR:Blocks.STONE).defaultBlockState());
            var reference=new ArrayList<Object>();
            for(int order:new int[]{0,4,16}) {
                var items=new ArrayList<net.minecraft.world.entity.item.ItemEntity>();
                for(int i=0;i<17;i++) {
                    var item=new net.minecraft.world.entity.item.ItemEntity(level,p.getX()+(i==order?.15:.875),
                            p.getY()+.2,p.getZ()+3.5,new net.minecraft.world.item.ItemStack(
                            i==order?net.minecraft.world.item.Items.OAK_LOG:net.minecraft.world.item.Items.DIRT));
                    h.assertTrue(level.addFreshEntity(item),"edge fixture");
                    items.add(item);
                }
                var sensor=owner.perception=new Perception();
                sensor.fast(owner,step,5);
                var view=sensor.critical;
                var plan=Directions.adaptive(Directions.sphere(96,new Random(23456).nextDouble()),view.pose(),
                        view.samples(),sensor.delta.update(step,view.samples(),view.sightings()),null,step,false);
                var fkb=RebirthBeyondVillagers.FKB.active(level.getServer());
                var zone=AwakeTests.zone(owner);
                var work=WorkSight.read(owner,zone,fkb,AwakeTests.LOG);
                var goal=new Awakening(owner,zone,AwakeTests.LOG,1).goal;
                var decision=Planning.solve(work.view(),new Planning.Input(goal,work.scene(),fkb.harvest(),Set.of(),Set.of(),512));
                h.assertTrue(work.scene().sources().stream().anyMatch(s->s.form().equals(AwakeTests.LOG)),"visible log");
                var result=List.of(view,sensor.urgent,plan,SpatialWork.compute(view).geometry(),work.scene(),decision);
                if(order==0) reference.addAll(result);
                int n=view.sightings().size();
                if(!reference.equals(result) || (step==1?n<2:n!=1)) misses++;
                System.out.println("EDGE,"+step+","+order+","+n+","+reference.equals(result));
                items.forEach(e->e.discard());
            }
        }
        owner.disable();
        h.assertTrue(misses==0,"edge mismatches "+misses);
        h.succeed();
    }
    @GameTest(template="lab")
    public static void excludedAtSamePoint(GameTestHelper h) {
        var l=h.getLevel();
        var p=h.absolutePos(new BlockPos(4,2,2));
        var eye=spawn(l,p);
        PerceptionTests.geometryOnly(eye);
        var a=Residents.enable(eye);
        var fkb=RebirthBeyondVillagers.FKB.active(l.getServer());
        var zone=AwakeTests.zone(a);
        var goal=new Awakening(a,zone,AwakeTests.LOG,1).goal;
        int misses=0;
        for(int t=0;t<3;t++) {
            eye.setPos(p.getX()+.5+t*.1,p.getY(),p.getZ()+.5);
            for(int y=0;y<3;y++) l.setBlockAndUpdate(p.south(2).above(y),
                    (t==1?Blocks.STONE:Blocks.AIR).defaultBlockState());
            List<?> ref=null;
            for(int order:new int[]{0,4,32}) {
                var items=new ArrayList<net.minecraft.world.entity.item.ItemEntity>();
                for(int i=0;i<=32;i++) {
                    var it=new net.minecraft.world.entity.item.ItemEntity(l,p.getX()+.5,p.getY()+.1,p.getZ()+3.5,
                            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG));
                    it.setInvisible(i!=order);
                    h.assertTrue(l.addFreshEntity(it),"item");
                    items.add(it);
                }
                var sensor=a.perception=new Perception();
                sensor.fast(a,t,5);
                var work=WorkSight.read(a,zone,fkb,AwakeTests.LOG);
                var plan=Planning.solve(work.view(),new Planning.Input(goal,work.scene(),fkb.harvest(),Set.of(),Set.of(),512));
                var result=List.of(sensor.critical,sensor.urgent,work.scene(),plan);
                if(ref==null) ref=result;
                boolean seen=work.scene().sources().stream().anyMatch(s->s.form().equals(AwakeTests.LOG));
                if(!ref.equals(result) || seen!=(t!=1)) misses++;
                System.out.println("POINT,"+t+","+order+","+seen+","+ref.equals(result));
                items.forEach(e->e.discard());
            }
        }
        a.disable();
        h.assertTrue(misses==0,"same point mismatches "+misses);
        h.succeed();
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Planning.*;
import dev.rebirth.beyondvillagers.awake.Motor;
import dev.rebirth.beyondvillagers.awake.Actions;
import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A fixed near-field work scan. Handles stay here, never in a worker input. */
record WorkSight(AgentView view,Scene scene,Map<Source,ItemEntity> bindings,boolean limited,boolean outside) {
    // Only this goal's observed bindings and traversability affect the local search.
    // Item handles remain on the server. A same-cell replacement must be rebound.
    boolean equivalent(WorkSight other) {
        if(limited!=other.limited || !scene.equals(other.scene) || !bindings.equals(other.bindings)) return false;
        var before=coverage(view);
        var after=coverage(other.view);
        var positions=new HashSet<>(scene.floor());
        positions.addAll(scene.slabs());
        positions.add(scene.start());
        for(var c:positions) {
            var above=Avs.next(Avs.next(c,1),1);
            if(before.get(above)!=after.get(above) || before.get(c)!=after.get(c) ||
                    before.get(Avs.next(c,1))!=after.get(Avs.next(c,1))) return false;
            for(int i:new int[]{0,2,3,5}) {
                var n=Avs.next(c,i);
                if(before.containsKey(n)!=after.containsKey(n)) return false;
            }
        }
        return true;
    }
    private static Map<Cell,Truth> coverage(AgentView view) {
        var known=new HashMap<Cell,Truth>();
        for(var o:view.samples()) if(o.occupied()!=Truth.UNKNOWN) known.put(o.cell(),o.occupied());
        return known;
    }
    // A positive short approach is a reason to ask Planning again, never an action permit.
    Set<Source> approaches() {
        var known=coverage(view);
        var start=scene.start();
        var result=new HashSet<Source>();
        for(var s:scene.sources()) {
            int x=s.cell().x()-start.x(),z=s.cell().z()-start.z();
            int distance=Math.abs(x)+Math.abs(z);
            if(s.cell().y()!=start.y() || x*z!=0 || distance<2 || distance>6) continue;
            for(int i=1;i<distance;i++) {
                var c=new Cell(start.x()+i*Integer.signum(x),start.y(),start.z()+i*Integer.signum(z));
                if(!scene.floor().contains(c) || known.get(c)!=Truth.FALSE || known.get(Avs.next(c,1))!=Truth.FALSE) break;
                if(i==distance-1) result.add(s);
            }
        }
        return result;
    }
    static Ref item(ItemStack s) {
        return s.isEmpty()?null:new Ref(Kind.ITEM,BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
    }
    // Vanilla optical hypotheses only. Both stone variants share the exact same models.
    // The hypothesized form never authorizes mining. BodyAction.mine checks actual contact and type.
    private static String appearance(BlockState hit) {
        if(hit.is(Blocks.STONE) || hit.is(Blocks.INFESTED_STONE)) return "minecraft:stone";
        if(hit.is(Blocks.OAK_LOG)) return "minecraft:oak_log";
        if(hit.is(Blocks.DIRT)) return "minecraft:dirt";
        return null;
    }

    static WorkSight travel(Residents a,BodyAction.Area area) {
        return read(a,area,RebirthBeyondVillagers.FKB.active(a.body.getServer()),null);
    }
    static WorkSight read(Residents a,BodyAction.Area area,Fundamentals.Catalog catalog,Ref wanted) {
        var v=a.body;
        var l=area.level();
        var eye=v.getEyePosition();
        var origin=v.blockPosition();
        var rays=new ArrayList<Directions.Ray>();
        for(int x=-5;x<=5;x++) for(int z=-5;z<=5;z++) {
            if(x*x+z*z>25) continue;
            // At range the steep fan passes above exposed crowns. Sample the
            // boundary between layers 2 and 3 so the ray visits both layers.
            for(double h:new double[]{-.03,.5,1.5,x*x+z*z>=9?3.0:2.5}) {
                var d=Vec3.atBottomCenterOf(origin.offset(x,0,z)).add(0,h,0).subtract(eye);
                if(d.lengthSqr()>1e-8) rays.add(new Directions.Ray(d.x,d.y,d.z));
            }
        }
        // A small steep fan for nearby exposed trunk ends, within the same DDA visit cap.
        for(int x=-2;x<=2;x++) for(int z=-2;z<=2;z++) if(x*x+z*z<=5) {
            var d=Vec3.atBottomCenterOf(origin.offset(x,0,z)).add(0,4.5,0).subtract(eye);
            rays.add(new Directions.Ray(d.x,d.y,d.z));
        }
        var focus=a.perception.inspected;
        if(focus!=null && a.perception.inspection!=null) {
            var c=a.perception.inspection.cell();
            var d=new Vec3(c.x()+.5,c.y()+.5,c.z()+.5).subtract(eye);
            if(d.lengthSqr()>1e-8) rays.add(new Directions.Ray(d.x,d.y,d.z));
        }
        var scan=VoxelSensor.scan(v,a.id,rays,6,4096,false,false);
        var view=scan.view();
        var sources=new ArrayList<Source>();
        boolean outside=false;
        var floor=new HashSet<Cell>();
        var slabs=new HashSet<Cell>();
        for(var o:view.samples()) {
            if(o.surface()!=Surface.OPAQUE && o.surface()!=Surface.PARTIAL) continue;
            var c=o.cell();
            var p=new BlockPos(c.x(),c.y(),c.z());
            // Classify only returned optical hits, never the block behind a hit.
            var state=l.getBlockState(p);
            int dy=c.y()-origin.getY();
            if(o.surface()==Surface.PARTIAL) {
                if(dy>=-1 && dy<=0 && area.contains(p) && BodyAction.bottomSlab(state)) slabs.add(c);
                continue;
            }
            if(!state.isCollisionShapeFullBlock(l,p)) continue;
            if((dy==-1 || dy==0) && area.contains(p.above())) floor.add(Avs.next(c,1));
            if(wanted==null || dy<0 || dy>4) continue;
            var key=appearance(state);
            if(key==null) continue;
            for(var rule:catalog.harvest().values()) if(rule.output().equals(wanted) && rule.block().key().equals(key)) {
                if(area.contains(p)) sources.add(new Source(c,rule.block()));
                else outside=true;
            }
        }
        var body=new Motor.Body(v.getBbWidth(),v.getBbHeight(),
                floor.contains(VoxelSensor.cell(origin)) && v.position().distanceToSqr(Vec3.atBottomCenterOf(origin))<=Actions.ARRIVAL*Actions.ARRIVAL);
        if(wanted==null) return new WorkSight(view,new Scene(VoxelSensor.cell(origin),floor,List.of(),0,0,
                item(v.getMainHandItem()),Set.of(),VoxelSensor.cell(area.center()),area.radius(),slabs,body),Map.of(),scan.truncated(),false);
        var handles=new HashMap<Source,ItemEntity>();
        SilhouetteIndex.candidates(l,BlockPos.containing(eye),5,0,e->{
            if(!(e instanceof ItemEntity it) || !area.contains(it.blockPosition()) ||
                    !VoxelSensor.exposed(v,it)) return;
            var form=item(it.getItem());
            if(!wanted.equals(form)) return;
            var source=new Source(VoxelSensor.cell(it.blockPosition()),form);
            if(handles.putIfAbsent(source,it)==null) sources.add(source);
        });
        sources.sort(Comparator.comparingInt((Source s)->origin.distManhattan(new BlockPos(
                s.cell().x(),s.cell().y(),s.cell().z()))).thenComparing(Source::cell,Avs.ORDER)
                .thenComparing(s->s.form().key()).thenComparing(s->s.form().kind()));
        var tools=new HashSet<Ref>();
        int count=0,space=0;
        var bag=v.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            if(stack.isEmpty()) space+=catalog.stackLimits().getOrDefault(wanted,0);
            else {
                var id=item(stack);
                if(catalog.harvest().values().stream().anyMatch(r->wanted.equals(r.output()) && id.equals(r.tool()))) tools.add(id);
                if(wanted.equals(id)) {
                    count+=stack.getCount();
                    if(!stack.hasTag()) space+=stack.getMaxStackSize()-stack.getCount();
                }
            }
        }
        var scene=new Scene(VoxelSensor.cell(origin),floor,sources.stream().limit(32).toList(),
                count,space,item(v.getMainHandItem()),tools,VoxelSensor.cell(area.center()),area.radius(),slabs,body);
        handles.keySet().retainAll(scene.sources());
        return new WorkSight(view,scene,handles,scan.truncated() || sources.size()>32,outside);
    }
}

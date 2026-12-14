package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Planning.*;
import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A fixed near-field work scan. Handles stay here, never in a worker input. */
record WorkSight(AgentView view,Scene scene,Map<Source,ItemEntity> bindings) {
    static Ref item(ItemStack s) {
        return s.isEmpty()?null:new Ref(Kind.ITEM,BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
    }
    static WorkSight read(Residents a,BodyAction.Area area,Fundamentals.Catalog catalog,Ref wanted) {
        var v=a.body;
        var l=area.level();
        var eye=v.getEyePosition();
        var origin=v.blockPosition();
        var rays=new ArrayList<Directions.Ray>();
        for(int x=-5;x<=5;x++) for(int z=-5;z<=5;z++) {
            if(x*x+z*z>25) continue;
            for(double h:new double[]{-.03,.5,1.5}) {
                var d=Vec3.atBottomCenterOf(origin.offset(x,0,z)).add(0,h,0).subtract(eye);
                if(d.lengthSqr()>1e-8) rays.add(new Directions.Ray(d.x,d.y,d.z));
            }
        }
        var view=VoxelSensor.scan(v,a.id,rays,6,4096,false,false).view();
        var sources=new ArrayList<Source>();
        var floor=new HashSet<Cell>();
        for(var o:view.samples()) {
            if(o.surface()!=Surface.OPAQUE) continue;
            var c=o.cell();
            var p=new BlockPos(c.x(),c.y(),c.z());
            // Only an optically hit full face can be classified.
            if(c.y()==origin.getY()-1 && area.contains(p.above())) floor.add(Avs.next(c,1));
            if(c.y()!=origin.getY() || !area.contains(p)) continue;
            var key=BuiltInRegistries.BLOCK.getKey(l.getBlockState(p).getBlock()).toString();
            for(var rule:catalog.harvest().values()) if(rule.block().key().equals(key))
                sources.add(new Source(c,rule.block()));
        }
        var handles=new HashMap<Source,ItemEntity>();
        SilhouetteIndex.candidates(l,BlockPos.containing(eye),5,0,e->{
            if(!(e instanceof ItemEntity it) || !area.contains(it.blockPosition()) ||
                    !VoxelSensor.exposed(v,it)) return;
            var form=item(it.getItem());
            if(form==null || !catalog.stackLimits().containsKey(form)) return;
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
                tools.add(id);
                if(wanted.equals(id)) {
                    count+=stack.getCount();
                    if(!stack.hasTag()) space+=stack.getMaxStackSize()-stack.getCount();
                }
            }
        }
        var scene=new Scene(VoxelSensor.cell(origin),floor,sources.stream().limit(32).toList(),
                count,space,item(v.getMainHandItem()),tools);
        return new WorkSight(view,scene,handles);
    }
}

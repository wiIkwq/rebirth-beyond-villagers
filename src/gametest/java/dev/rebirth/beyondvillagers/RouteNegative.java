package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;

/** Faults originate in the disposable world, never in the planner. */
final class RouteNegative {
    enum Fault { WALL, PUSH, CANCEL, PERMISSION, CONFLICT, STALE, GAP, DEADLINE, UNCERTAIN, UNLOAD }
    static final Map<Fault,Travel> goals=new EnumMap<>(Fault.class);
    static final Set<Fault> injected=EnumSet.noneOf(Fault.class);
    static final BlockPos remote=new BlockPos(1925,-60,1925);
    static void tick(ServerLevel l,int t) {
        if(t==1) {
            for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
            l.setChunkForced(120,120,true);
        }
        if(t<60) return;
        if(t==60) for(var fault:Fault.values()) {
            var p=fault==Fault.UNLOAD?remote:RouteStudy.base(fault.ordinal());
            var a=Residents.enable(BoundaryTests.spawn(l,p));
            a.experience.experimental=Mode.ON;
            if(fault==Fault.UNCERTAIN) {
                var tag=new CompoundTag();
                tag.putInt("schema",1);
                tag.putUUID("world",a.id.world());
                tag.putUUID("agent",a.id.id());
                tag.putString("outcome","OUTCOME_UNCERTAIN");
                a.body.getPersistentData().put(GoalCheckpoint.KEY,tag);
                injected.add(fault);
            }
            var area=new BodyAction.Area(l,p,10,()->fault!=Fault.PERMISSION || !injected.contains(fault));
            a.travel=new Travel(a,area,VoxelSensor.cell(p.offset(3,0,4)));
            goals.put(fault,a.travel);
        }
        goals.forEach((f,x)->{
            if(injected.contains(f)) return;
            var a=x.owner;
            if(f==Fault.STALE) {
                if(x.pending==null) return;
                a.perception.generation++;
            } else {
                if(x.trialTicks<3) return;
                switch(f) {
                    case WALL -> l.setBlockAndUpdate(x.action.target,Blocks.STONE.defaultBlockState());
                    case PUSH -> a.body.move(MoverType.SELF,new Vec3(.18,0,0));
                    case CANCEL -> a.cancelGoal();
                    case CONFLICT -> a.mind=new Awakening(a,x.area,AwakeTests.DIRT,1);
                    case GAP -> x.tick(new SimulationTick(x.started+x.elapsed+2),false);
                    case DEADLINE -> x.tick(new SimulationTick(x.started+1601),false);
                    case UNLOAD -> l.setChunkForced(120,120,false);
                    default -> {}
                }
            }
            injected.add(f);
        });
        if(t<600 && goals.values().stream().anyMatch(x->!x.terminal())) return;
        goals.forEach((f,x)->System.out.println("LAB_NEG "+f+" "+x.phase+" "+x.reason+" trials="+x.runs.size()+
                " memory="+x.owner.experience.routes().pairs().size()+" removed="+x.owner.body.isRemoved()));
        goals.forEach((f,x)->Lab.require(injected.contains(f) && x.phase==Travel.Phase.STOPPED && !x.published
                && x.owner.experience.routes().pairs().isEmpty() && (f!=Fault.UNLOAD || x.owner.body.isRemoved()),f.name()));
        Lab.finish(l,"negative");
    }
}

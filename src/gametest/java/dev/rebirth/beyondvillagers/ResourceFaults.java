package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Acquisition.Outcome;
import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** No answer is injected into the planner. All interference precedes the first receipt. */
final class ResourceFaults {
    enum Case { CANCEL, CREDIT, REPLACE }
    private static MaintenanceTrial path;
    private static final Map<Case,Awakening> cases=new EnumMap<>(Case.class);
    private static final Set<Case> injected=EnumSet.noneOf(Case.class);
    private static final Map<Case,BlockPos> starts=new EnumMap<>(Case.class);
    private static Awakening control;
    static void tick(ServerLevel l,int t) {
        if(t==1) for(int x=100;x<=103;x++) l.setChunkForced(x,100,true);
        if(t<60) return;
        if(t==60) {
            path=new MaintenanceTrial(l,MaintenanceTrial.Case.NOTHING,new BlockPos(1608,-60,1608));
            path.pathProbe();
            for(var fault:Case.values()) {
                var p=path.p.east(16*(fault.ordinal()+1));
                var a=Residents.enable(BoundaryTests.spawn(l,p));
                a.experience.experimental=a.experience.concept=Mode.ON;
                ResourceTrial.scene(a,Direction.NORTH,2,2);
                starts.put(fault,p);
                cases.put(fault,a.mind);
            }
        }
        cases.forEach((fault,m)->{
            if(m.supply.study==null || !injected.add(fault)) return;
            Lab.require(m.supply.samples.isEmpty(),"early effect");
            var p=starts.get(fault);
            switch(fault) {
                case CANCEL -> m.owner.cancelGoal();
                case CREDIT -> m.owner.body.getInventory().setItem(0,new ItemStack(Items.DIRT,2));
                case REPLACE -> {
                    var prior=l.getEntitiesOfClass(ItemEntity.class,new AABB(p.north(2)).inflate(.4));
                    Lab.require(prior.size()==1,"source");
                    var old=prior.get(0);
                    var next=new ItemEntity(l,old.getX(),old.getY(),old.getZ(),old.getItem().copy());
                    next.setDeltaMovement(old.getDeltaMovement());
                    old.discard();
                    Lab.require(l.addFreshEntity(next),"replacement");
                }
            }
        });
        path.sample(l,t);
        if(path.done && control==null) {
            // Independent explicit assignment tests physical accessibility on the same scene.
            path.a.demand=null;
            path.a.mind=control=new Awakening(path.a,AwakeTests.zone(path.a),AwakeTests.LOG,1);
        }
        Lab.require(t<1100,"path control");
        if(control==null || control.phase!=Awakening.Phase.COMPLETED) return;
        Lab.require(control.count()==1 && path.policy.generated==1,"control stock");
        System.out.println("LAB_PATH automatic=0 explicit=1 stock=1");
        cases.forEach((fault,m)->{
            var p=starts.get(fault);
            var a=m.owner;
            int loose=l.getEntitiesOfClass(ItemEntity.class,new AABB(p).inflate(6)).stream()
                    .filter(i->i.getItem().is(Items.DIRT)).mapToInt(i->i.getItem().getCount()).sum();
            int solid=l.getBlockState(p.east()).is(Blocks.DIRT)?1:0;
            var facts=a.experience.concepts.book.facts();
            System.out.println("LAB_INTERFERENCE "+fault+" "+m.phase+" "+m.supply.reason+" stock="+m.count()+
                    " loose="+loose+" solid="+solid+" observations="+facts.stream().map(f->f.outcome()).toList());
            Lab.require(injected.contains(fault) && m.count()+loose+solid==(fault==Case.CREDIT?4:2),"balance");
            Lab.require(m.supply.study.observed()<2 && facts.stream().noneMatch(f->
                    f.outcome()==Outcome.VERIFIED && (fault!=Case.REPLACE || !f.mined())) &&
                    a.experience.supply.book.facts().size()<2,"unearned evidence");
        });
        Lab.finish(l,"path and interference");
    }
}

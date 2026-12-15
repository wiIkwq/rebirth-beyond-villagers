package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** AUD-034. Test-only counterfactual after observing the unchanged Demand decision. */
final class MaintenanceTrial {
    enum Case { WALL, REMOVED, ALTERNATIVE, NOTHING }
    private static final List<MaintenanceTrial> trials=new ArrayList<>();
    final Case scene;
    final Residents a;
    final BlockPos p;
    int attempts,exhausted;
    Awakening original;
    WorkSight before;
    boolean offered,done;

    MaintenanceTrial(ServerLevel l,Case scene,BlockPos p) {
        this.scene=scene;
        this.p=p;
        if(scene!=Case.NOTHING) {
            l.setBlockAndUpdate(p.south(2),Blocks.OAK_LOG.defaultBlockState());
            wall(l,true);
        }
        a=Residents.enable(BoundaryTests.spawn(l,p));
        a.demand=new Demand(AwakeTests.zone(a),AwakeTests.LOG,1,1);
    }
    void wall(ServerLevel l,boolean closed) {
        for(int x=-2;x<=2;x++) for(int y=0;y<4;y++)
            l.setBlockAndUpdate(p.offset(x,y,1),(closed?Blocks.STONE:Blocks.AIR).defaultBlockState());
    }
    WorkSight read(ServerLevel l) {
        return WorkSight.read(a,a.demand.area,RebirthBeyondVillagers.FKB.active(l.getServer()),AwakeTests.LOG);
    }
    static boolean candidate(Awakening m,WorkSight previous,WorkSight fresh) {
        return m.phase==Awakening.Phase.SUSPENDED && m.reason.startsWith("BUDGET_") && m.compatible()
                && m.current==null && m.pending==null && m.actions==0 && !fresh.limited()
                && fresh.scene().sources().stream().anyMatch(s->!previous.scene().sources().contains(s));
    }
    void sample(ServerLevel l,int tick) {
        var m=a.mind;
        if(done || m==null) return;
        if(exhausted==0) {
            // A real observation becomes stale between offer and publication.
            // Toggle only this public source, never counters or hidden facts.
            var transientSource=p.east(2);
            if(m.pending!=null && attempts!=m.attempts) {
                attempts=m.attempts;
                l.setBlockAndUpdate(transientSource,(l.isEmptyBlock(transientSource)?Blocks.OAK_LOG:Blocks.AIR).defaultBlockState());
            }
            if(m.phase!=Awakening.Phase.SUSPENDED) return;
            if(!m.reason.startsWith("BUDGET_")) {
                if(m.waitingOn!=null && m.waitingOn.equivalent(read(l)))
                    l.setBlockAndUpdate(transientSource,(l.isEmptyBlock(transientSource)?Blocks.OAK_LOG:Blocks.AIR).defaultBlockState());
                return;
            }
            exhausted=tick;
            original=m;
            // End the common stimulus, wait through multiple policy evaluations.
            l.setBlockAndUpdate(transientSource,Blocks.AIR.defaultBlockState());
            before=read(l);
            Lab.require(before.scene().sources().isEmpty() && m.actions==0 && m.failures==8,"initial state "+scene);
            System.out.println("LAB_DEMAND "+scene+" "+m.reason+" attempts="+m.attempts+" stale="+m.stale+" tick="+tick);
        }
        if(tick==exhausted+40) {
            if(scene==Case.REMOVED) wall(l,false);
            if(scene==Case.ALTERNATIVE) l.setBlockAndUpdate(p.west(),Blocks.OAK_LOG.defaultBlockState());
        }
        if(tick==exhausted+120) {
            var fresh=read(l);
            Lab.require(m==original && a.demand.generated==1 && m.count()==0 && m.actions==0,"unexpected retry");
            offered=candidate(m,before,fresh);
            System.out.println("LAB_DEMAND "+scene+" after80 baseline="+m.phase+" visible="+fresh.scene().sources().size()
                    +" proposed="+offered+" generated="+a.demand.generated);
            Lab.require(offered==(scene==Case.REMOVED || scene==Case.ALTERNATIVE),"evidence");
            if(offered) a.mind=null; // only in this isolated experiment, at most once
        }
        if(tick==exhausted+420) {
            Lab.require(a.demand.generated==(offered?2:1) && (offered?
                    m.phase==Awakening.Phase.COMPLETED && m.count()==1 && !m.goalId.equals(original.goalId):
                    m==original && m.actions==0 && m.count()==0),"bounded trial "+scene+" "+Observer.diagnostics(a));
            System.out.println("LAB_DEMAND "+scene+" after380 phase="+m.phase+" stock="+m.count()
                    +" generated="+a.demand.generated+" oldFailures="+original.failures);
            done=true;
        }
    }
    static void tick(ServerLevel l,int tick) {
        if(tick==1) for(int x=100;x<104;x++) l.setChunkForced(x,100,true);
        if(tick<60) return;
        if(trials.isEmpty()) for(var c:Case.values())
            trials.add(new MaintenanceTrial(l,c,new BlockPos(1608+16*c.ordinal(),-60,1608)));
        for(var trial:trials) trial.sample(l,tick);
        if(trials.stream().allMatch(s->s.done)) Lab.finish(l,"bounded maintenance");
    }
}

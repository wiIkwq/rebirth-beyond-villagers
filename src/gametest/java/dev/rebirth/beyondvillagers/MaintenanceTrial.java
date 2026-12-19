package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** AUD-034. Production Demand decision, no counter or goal edits. */
final class MaintenanceTrial {
    enum Case { WALL, REMOVED, ALTERNATIVE, NOTHING, FLICKER, PARTIAL, REVOKE, SPENT }
    private static final List<MaintenanceTrial> trials=new ArrayList<>();
    final Case scene;
    final Residents a;
    final BlockPos p;
    int attempts,exhausted;
    private boolean knownPath;
    private WorkSight known;
    void pathProbe() { knownPath=true; }
    void bridge(ServerLevel l,boolean open) {
        for(int x=-5;x<=5;x++) for(int y=-1;y>=-3;y--)
            l.setBlockAndUpdate(p.offset(x,y,-1),(open?Blocks.DIRT:Blocks.AIR).defaultBlockState());
    }
    Awakening original;
    Demand policy;
    boolean authorized=true;
    boolean done;

    MaintenanceTrial(ServerLevel l,Case scene,BlockPos p) {
        this.scene=scene;
        this.p=p;
        if(scene!=Case.NOTHING) {
            l.setBlockAndUpdate(p.south(2),Blocks.OAK_LOG.defaultBlockState());
            wall(l,true);
        }
        a=Residents.enable(BoundaryTests.spawn(l,p));
        policy=a.demand=new Demand(new BodyAction.Area(l,p,5,()->authorized),AwakeTests.LOG,1,
                scene==Case.PARTIAL || scene==Case.SPENT?2:1);
    }
    void wall(ServerLevel l,boolean closed) {
        for(int x=-2;x<=2;x++) for(int y=0;y<4;y++)
            l.setBlockAndUpdate(p.offset(x,y,1),(closed?Blocks.STONE:Blocks.AIR).defaultBlockState());
    }
    WorkSight read(ServerLevel l) {
        return WorkSight.read(a,a.demand.area,RebirthBeyondVillagers.FKB.active(l.getServer()),AwakeTests.LOG);
    }
    void sample(ServerLevel l,int tick) {
        var m=a.mind;
        if(done) return;
        if(scene==Case.REVOKE && !authorized && tick>exhausted+65) {
            Lab.require(a.mind==null && a.demand==null && policy.generated==1,"authority");
            done=true;
            System.out.println("LAB_DEMAND revoked");
            return;
        }
        if(m==null) return;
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
            var before=read(l);
            Lab.require(before.scene().sources().isEmpty() && m.actions==0 && m.failures==8,"initial state "+scene);
            System.out.println("LAB_DEMAND "+scene+" "+m.reason+" attempts="+m.attempts+" stale="+m.stale+" tick="+tick);
        }
        if(knownPath && tick==exhausted) {
            bridge(l,false);
            l.setBlockAndUpdate(p.north(3),Blocks.OAK_LOG.defaultBlockState());
        }
        if(knownPath && tick==exhausted+100) {
            known=read(l);
            var baseline=a.body.getPersistentData().getCompound(policy.key).getCompound("baseline");
            Lab.require(!known.limited() && known.scene().sources().size()==1 &&
                    baseline.contains(GuardFile.hash(known.scene().sources().get(0).toString())),"known source");
            bridge(l,true);
            var after=read(l);
            Lab.require(!after.limited() && known.scene().sources().equals(after.scene().sources())
                    && !known.equivalent(after) && known.approaches().isEmpty() && after.approaches().size()==1,
                    "path only "+known.approaches()+" "+after.approaches()+" "+after.scene().floor());
            System.out.println("LAB_PATH same source, changed support, generated="+policy.generated);
        }
        if(tick==exhausted+40) {
            if(scene==Case.REMOVED) wall(l,false);
            if(scene==Case.REVOKE) authorized=false;
            if(scene==Case.PARTIAL) a.body.getInventory().setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG));
            if(scene==Case.ALTERNATIVE || scene==Case.PARTIAL || scene==Case.SPENT || scene==Case.REVOKE)
                l.setBlockAndUpdate(p.west(),Blocks.OAK_LOG.defaultBlockState());
        }
        if(scene==Case.FLICKER && tick>=exhausted+40 && (tick-exhausted)%20==0)
            l.setBlockAndUpdate(p.west(),((tick-exhausted)%40==0?Blocks.OAK_LOG:Blocks.AIR).defaultBlockState());
        if(tick<exhausted+80) Lab.require(m==original && policy.generated==1,"cooldown");
        if(tick==exhausted+420) {
            boolean retry=knownPath || switch(scene) {case REMOVED, ALTERNATIVE, PARTIAL, SPENT -> true; default -> false;};
            var tag=a.body.getPersistentData();
            boolean spent=scene==Case.SPENT;
            System.out.println("LAB_DEMAND "+scene+" phase="+m.phase+" stock="+m.count()+" generated="+policy.generated+
                    " oldFailures="+original.failures+" debt="+tag.contains(policy.key));
            Lab.require(policy.generated==(retry?2:1) && original.failures==8 &&
                    (retry?!m.goalId.equals(original.goalId) && (spent?m.count()==1 && tag.getCompound(policy.key).getBoolean("spent")
                    && tag.getCompound(policy.key).getInt("failures")>=8:
                    m.phase==Awakening.Phase.COMPLETED && m.count()==policy.target && !tag.contains(policy.key)):
                    m==original && m.actions==0 && m.count()==0),"bounded trial "+scene+" "+Observer.diagnostics(a));
            done=true;
        }
    }
    static Residents resumed;
    static void restart(ServerLevel l,int tick) {
        var p=new BlockPos(1608+16*Case.SPENT.ordinal(),-60,1608);
        if(resumed==null) {
            var list=l.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,new net.minecraft.world.phys.AABB(p).inflate(5));
            if(list.isEmpty()) return;
            Lab.require(list.size()==1 && Residents.active.isEmpty(),"automatic authority");
            resumed=Residents.enable(list.get(0));
            Lab.require(resumed.mind==null && resumed.demand==null,"automatic goal");
            resumed.demand=new Demand(AwakeTests.zone(resumed),AwakeTests.LOG,1,2);
            l.setBlockAndUpdate(p.east(),Blocks.OAK_LOG.defaultBlockState());
        }
        if(tick>245) {
            var v=resumed.body;
            Lab.require(resumed.demand.generated==0 && resumed.mind==null &&
                    v.getPersistentData().getCompound(resumed.demand.key).getBoolean("spent") &&
                    v.getInventory().countItem(net.minecraft.world.item.Items.OAK_LOG)==1,"budget reset");
            Lab.finish(l,"restart no authority, explicit regrant spent, stock=1");
        }
    }
    static void tick(ServerLevel l,int tick) {
        if(tick==1) for(int x=100;x<108;x++) l.setChunkForced(x,100,true);
        if(tick<60) return;
        if(Lab.mode.equals("maintenanceRestart")) { restart(l,tick); return; }
        if(trials.isEmpty()) for(var c:Case.values())
            trials.add(new MaintenanceTrial(l,c,new BlockPos(1608+16*c.ordinal(),-60,1608)));
        for(var trial:trials) trial.sample(l,tick);
        if(trials.stream().allMatch(s->s.done)) Lab.finish(l,"bounded maintenance");
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Motor;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;

/** Read-only scheduler instrumentation in the disposable dedicated server. */
final class WindowTrial {
    private static final int[] sizes={2,100,250,500};
    private static final BlockPos origin=new BlockPos(1657,-60,1657);
    private static final List<Residents> agents=new ArrayList<>();
    private static final int[] streak=new int[500],best=new int[500];
    private static final Set<Residents> seen=new HashSet<>();
    private static int stage,step,misses,outside,learner,hot;
    private static BodyAction move;
    private static Residents demo;
    // No diagnostic API or extra state in the production scheduler.
    private static Object field(String name) {
        try {
            var f=Residents.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(null);
        } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    static void tick(ServerLevel l,int tick) {
        if(tick==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(tick<60) return;
        int n=sizes[stage];
        if(step==0) {
            for(var a:agents) { a.disable(); a.body.discard(); }
            agents.clear();
            seen.clear();
            Arrays.fill(best,0);
            Arrays.fill(streak,0);
            l.getEntitiesOfClass(ItemEntity.class,new AABB(1584,-64,1584,1664,-54,1664)).forEach(ItemEntity::discard);
            learner=(int)field("studyCursor")%n;
            for(int i=0;i<n;i++) {
                BlockPos p=i==learner?origin:i==(learner+1)%n?origin.offset(-1,0,3):
                        new BlockPos(1587+i%22*3,-60,1587+i/22*3);
                var a=Residents.enable(BoundaryTests.spawn(l,p));
                Lab.require(a!=null,"activation");
                a.experience.observation(Mode.ON);
                agents.add(a);
            }
            demo=agents.get((learner+1)%n);
            step++;
            return;
        }
        var window=(Set<?>)field("window");
        long now=WorldClock.of(l.getServer()).tick().value();
        var pupil=agents.get(learner);
        if(step%80==1) {
            misses=outside=hot=0;
            Lab.require(window.size()==Math.min(n,4),"window");
            System.out.println("WINDOW,start,"+n+","+step+","+window.stream().map(agents::indexOf).toList().toString().replace(", ","/"));
        }
        if(Residents.limits.pressure()==3) hot++;
        for(int i=0;i<n;i++) {
            var a=agents.get(i);
            boolean frame=a.perception.criticalAt==now;
            if(window.contains(a)) {
                seen.add(a);
                if(!frame) misses++;
            } else if(frame) outside++;
            streak[i]=frame?streak[i]+1:0;
            best[i]=Math.max(best[i],streak[i]);
        }
        if(step==30) for(int i=0;i<n;i+=2) {
            var a=agents.get(i);
            if(a==demo || a==pupil) continue;
            var v=a.body;
            var item=new ItemEntity(l,v.getX(),v.getY()+.1,v.getZ()+1,new ItemStack(Items.DIRT));
            item.setDeltaMovement(0,0,0);
            Lab.require(l.addFreshEntity(item),"supply");
            a.mind=new Awakening(a,AwakeTests.zone(a),AwakeTests.DIRT,1);
        }
        if(step>=20 && (step-20)%45==0 && step<290) {
            var target=origin.offset((step-20)%90==0?2:-1,0,3);
            move=new BodyAction(demo,AwakeTests.zone(demo),new Step(Definition.MOVE_TO,VoxelSensor.cell(target),null,false,
                    new Motor.Leg(3,null)),null);
        }
        if(move!=null) {
            var state=move.tick(step);
            Lab.require(state==State.EXECUTING || state==State.COMPLETED,"movement "+state);
            if(state==State.COMPLETED) move=null;
        }
        if(step%80==0) {
            var m=pupil.experience;
            System.out.println("WINDOW,end,"+n+","+step+","+seen.size()+","+misses+","+outside+","+hot+","+
                    Arrays.stream(best,0,n).filter(i->i>=48).count()+","+m.frames+","+m.observed().total()+","+
                    m.observationEstimate(now).basis()+","+agents.stream().filter(a->a.experience.observed().total()>0).count()+","+
                    agents.stream().filter(a->a.experience.observationEstimate(now).basis()==Basis.OBSERVED).count());
        }
        if(++step<=320) return;
        Lab.require(n!=2 || pupil.experience.observationEstimate(now).basis()==Basis.OBSERVED,"positive control");
        step=0;
        if(++stage==sizes.length) Lab.finish(l,"OL windows");
    }
}

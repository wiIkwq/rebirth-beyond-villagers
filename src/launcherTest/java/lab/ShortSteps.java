package lab;

import dev.rebirth.beyondvillagers.Residents;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;

/** Two simultaneous physical one-cell actions in the isolated integrated server. */
final class ShortSteps {
    private final Map<Integer,Object> active=new HashMap<>();
    private final Map<Integer,Integer> ticks=new HashMap<>(),samples=new HashMap<>(),aligned=new HashMap<>();
    private volatile Set<Integer> ids=Set.of();
    private volatile int completed;
    private int sinceSpawn;

    void server(ServerLevel level) {
        if(completed==2) return;
        try {
            var actors=new ArrayList<Villager>();
            for(var e:level.getAllEntities())
                if(e instanceof Villager v && v.getTags().contains("short_step")) actors.add(v);
            if(actors.size()!=2 || ++sinceSpawn<32) return;
            // Keep the package-private actuator outside the public gameplay API.
            var cls=Class.forName("dev.rebirth.beyondvillagers.BodyAction");
            if(sinceSpawn==32) {
                var area=Class.forName(cls.getName()+"$Area");
                var zone=area.getDeclaredConstructor(ServerLevel.class,BlockPos.class,int.class,BooleanSupplier.class);
                var create=cls.getDeclaredConstructor(Residents.class,area,Step.class,net.minecraft.world.entity.item.ItemEntity.class);
                var enable=Residents.class.getDeclaredMethod("enable",Villager.class);
                enable.setAccessible(true); zone.setAccessible(true); create.setAccessible(true);
                for(var v:actors) {
                    var p=v.blockPosition();
                    v.setNoAi(false);
                    var agent=enable.invoke(null,v);
                    if(agent==null || Math.abs(v.getX()-p.getX()-.5)>.001 || Math.abs(v.getZ()-p.getZ()-.5)>.001)
                        throw new IllegalStateException("short step origin");
                    var step=new Step(Definition.MOVE_TO,new Cell(p.getX(),p.getY(),p.getZ()-1),null);
                    active.put(v.getId(),create.newInstance(agent,zone.newInstance(level,p,3,(BooleanSupplier)()->true),step,null));
                }
                ids=Set.copyOf(active.keySet());
            }
            var tick=cls.getDeclaredMethod("tick",long.class);
            tick.setAccessible(true);
            for(var it=active.entrySet().iterator();it.hasNext();) {
                var entry=it.next();
                var state=(State)tick.invoke(entry.getValue(),level.getGameTime());
                if(state==State.COMPLETED) { it.remove(); completed++; }
                else if(state!=State.EXECUTING) throw new IllegalStateException("short step "+state);
            }
        } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    void sample(Villager v,float partial) {
        int id=v.getId();
        if(!ids.contains(id) || ticks.getOrDefault(id,-1)==v.tickCount) return;
        ticks.put(id,v.tickCount);
        double x=v.getX()-v.xOld,z=v.getZ()-v.zOld;
        if(x*x+z*z<1e-4) return;
        samples.merge(id,1,Integer::sum);
        float dir=(float)Math.toDegrees(Math.atan2(-x,z));
        if(Math.abs(Mth.wrapDegrees(dir-180))<20 && Math.abs(v.getViewXRot(partial))<8
                && Math.abs(Mth.wrapDegrees(Mth.rotLerp(partial,v.yRotO,v.getYRot())-dir))<8
                && Math.abs(Mth.wrapDegrees(Mth.rotLerp(partial,v.yBodyRotO,v.yBodyRot)-dir))<8
                && Math.abs(Mth.wrapDegrees(Mth.rotLerp(partial,v.yHeadRotO,v.yHeadRot)-dir))<8)
            aligned.merge(id,1,Integer::sum);
    }
    void verify() {
        if(ids.size()!=2 || completed!=2) throw new IllegalStateException("missing short step");
        for(int id:ids) {
            System.out.println("WALK_SHORT,"+id+","+samples.getOrDefault(id,0)+","+aligned.getOrDefault(id,0));
            if(samples.getOrDefault(id,0)<5 || aligned.getOrDefault(id,0)<3)
                throw new IllegalStateException("short step threshold");
        }
    }
}

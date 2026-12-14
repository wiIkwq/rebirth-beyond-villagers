package dev.rebirth.beyondvillagers;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import dev.rebirth.beyondvillagers.awake.Planning;
import dev.rebirth.beyondvillagers.awake.Planning.*;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

class PlanningTest {
    final UUID world=UUID.randomUUID();
    final Ref item=new Ref(Kind.ITEM,"test:chip"),block=new Ref(Kind.BLOCK,"test:source");
    final Cell start=Scene.p(0,1,0),near=Scene.p(1,1,0),far=Scene.p(2,1,0);
    final Goal goal=new Goal(new Ref(Kind.GOAL,"test:stock"),new HasAtLeast(item,new Quantity(3,Unit.ITEMS)));
    final AgentView view=new AgentView(new Identity.AgentId(world,UUID.randomUUID()),new Identity.Space(world,"test:lab"),
            new Clocks.SimulationTick(1),1,new Pose(0,2,0,0,0),Scene.scene());
    Plan solve(int stock,int free,int limit,int duration,Source... sources) {
        var scene=new Planning.Scene(start,Set.of(near),List.of(sources),stock,free,null,Set.of());
        var rules=Map.of(block,new Harvest(block,item,null,duration));
        return Planning.solve(view,new Input(goal,scene,rules,Set.of(),Set.of(),limit));
    }
    @Test void recedingHorizon() {
        var source=new Source(far,block);
        var p=solve(1,2,100,60,source);
        assertEquals(2,p.deficit());
        assertEquals(List.of(MOVE_TO,LOOK_AT,BREAK_BLOCK),p.steps().stream().map(x->x.action()).toList());
        assertEquals(Status.PARTIAL,p.status());
        assertTrue(solve(3,0,0,60).steps().isEmpty());
        assertEquals(Status.INFEASIBLE_UNDER_MODEL,solve(1,1,100,60,source).status());
        assertEquals(Status.NO_PLAN_WITHIN_BUDGET,solve(1,3,0,60,source).status());
        assertEquals(Status.NEEDS_INFORMATION,solve(1,3,30,60).status());
    }
    @Test void estimatedTimeCanReverseChoice() {
        var visible=new Source(near,item);
        var raw=new Source(near,block);
        assertEquals(visible,solve(2,3,100,60,raw,visible).source());
        assertEquals(raw,solve(2,3,100,2,raw,visible).source());
        assertEquals(2,solve(2,3,100,2,visible,raw).alternatives());
    }
}

package dev.rebirth.beyondvillagers;

import java.util.*;
import dev.rebirth.beyondvillagers.awake.Harvest;
import dev.rebirth.beyondvillagers.awake.ObservedMotion;
import dev.rebirth.beyondvillagers.awake.Communication;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import dev.rebirth.beyondvillagers.awake.Planning;
import dev.rebirth.beyondvillagers.awake.Experience;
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
    @Test void visibleApproach() {
        var target=new Source(far,block);
        for(boolean support:List.of(false,true)) for(var head:Truth.values()) {
            var samples=List.of(new Observation(near,Truth.FALSE),new Observation(new Cell(1,2,0),head));
            var scan=new AgentView(view.owner(),view.space(),view.observedAt(),1,view.pose(),samples);
            var scene=new Planning.Scene(start,support?Set.of(near):Set.of(),List.of(target),0,1,null,Set.of());
            var sight=new WorkSight(scan,scene,Map.of(),false,false);
            assertEquals(support && head==Truth.FALSE,sight.approaches().contains(target));
        }
    }
    Plan solve(int stock,int free,int limit,int duration,Source... sources) {
        var scene=new Planning.Scene(start,Set.of(near),List.of(sources),stock,free,null,Set.of());
        var rules=Map.of(block,new Harvest(block,item,null,duration));
        return Planning.solve(view,new Input(goal,scene,rules,Set.of(),Set.of(),limit));
    }
    @Test void inspectWithoutMovingAndStopAtExhaustion() {
        var area=new Planning.Scene(start,Set.of(start),List.of(),0,4,null,Set.of());
        var plan=Planning.solve(view,new Input(goal,area,Map.of(),Set.of(),Set.of(),16));
        assertEquals(List.of(LOOK_AT,OBSERVE),plan.steps().stream().map(x->x.action()).toList());
        assertEquals(3,plan.cost());
        assertTrue(Planning.solve(view,new Input(goal,area,Map.of(),Set.of(),Set.of(),0)).steps().isEmpty());
    }

    @Test void expensiveFirstDoesNotStarveLaterBindings() {
        var sources=new ArrayList<Source>();
        for(int i=0;i<31;i++) sources.add(new Source(Scene.p(10+i,1,0),block));
        var drop=new Source(start,item);
        sources.add(drop);
        for(int i=0;i<2;i++) {
            var result=solve(2,3,48,60,sources.toArray(Source[]::new));
            assertEquals(drop,result.source());
            assertTrue(result.expanded()+result.paths()<=48);
            Collections.reverse(sources);
        }
    }

    @Test void transferOnMirroredCorridorsAndBlockedControls() {
        var prior=Experience.Estimate.prior(Experience.Basis.OFF);
        for(int sign:List.of(-1,1)) for(boolean alongX:List.of(true,false)) {
            var actor=new Identity.AgentId(world,UUID.randomUUID());
            var sender=new Identity.AgentId(world,UUID.randomUUID());
            var practice=Experience.Memory.empty(sender);
            for(int i=0;i<6;i++)
                practice=practice.observe(sender,new Experience.Sample(UUID.randomUUID(),UUID.randomUUID(),1,10*i,10,8));
            var question=Communication.ask(UUID.randomUUID(),100);
            var report=new Communication.Evidence(List.of()).receive(question,Communication.answer(question,practice,102),104);
            var witnessed=ObservedMotion.Evidence.empty(actor);
            for(int i=0;i<4;i++) witnessed=witnessed.add(actor,new ObservedMotion.Episode(i*40+1,i*40+15,0,i%2==0?2:-2),200);
            int x=alongX?sign:0,z=alongX?0:sign;
            var face=new Source(Scene.p(-x,1,-z),block);
            var loose=new Source(Scene.p(2*x,1,2*z),item);
            var corridor=Set.of(start,Scene.p(x,1,z),loose.cell());
            var rules=Map.of(block,new Harvest(block,item,null,15));
            for(boolean blocked:List.of(false,true)) for(boolean reverse:List.of(false,true)) {
                var grid=new ArrayList<Observation>();
                for(var c:corridor) {
                    grid.add(Scene.solid(c.x(),0,c.z()));
                    grid.add(blocked && c.equals(Scene.p(x,1,z))?Scene.solid(x,1,z):Scene.air(c.x(),1,c.z()));
                    grid.add(Scene.air(c.x(),2,c.z()));
                }
                grid.add(Scene.solid(-x,1,-z));
                var scan=new AgentView(actor,view.space(),new Clocks.SimulationTick(200),1,view.pose(),grid);
                var area=new Planning.Scene(start,corridor,reverse?List.of(loose,face):List.of(face,loose),2,4,null,Set.of());
                for(var price:List.of(prior,practice.estimate(200),witnessed.estimate(200),report.estimate(200))) {
                    var plan=Planning.solve(scan,new Input(goal,area,rules,Set.of(),Set.of(),128,null,price));
                    assertEquals(blocked || price==prior?face:loose,plan.source());
                    System.out.println("LAYOUT041,"+x+","+z+","+blocked+","+reverse+","+price.basis()+","+
                            price.ticks()+","+plan.source().form().kind()+","+plan.cost());
                }
            }
        }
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
    @Test void lookIntoTheActualGapOnce() {
        for(int direction:new int[]{2,3,5,0}) {
            var face=dev.rebirth.beyondvillagers.perception.Avs.next(near,direction);
            var samples=new ArrayList<Observation>(Scene.scene());
            for(int i:new int[]{0,2,3,5}) {
                var c=dev.rebirth.beyondvillagers.perception.Avs.next(near,i);
                samples.removeIf(o->o.cell().equals(c));
                if(direction!=i) samples.add(new Observation(c,Truth.FALSE,Surface.AIR,12));
            }
            var scan=new AgentView(view.owner(),view.space(),view.observedAt(),1,view.pose(),samples);
            var area=new Planning.Scene(start,Set.of(near),List.of(),0,4,null,Set.of());
            var found=Planning.solve(scan,new Input(goal,area,Map.of(),Set.of(),Set.of(),32));
            assertEquals(List.of(MOVE_TO,LOOK_AT,OBSERVE),found.steps().stream().map(x->x.action()).toList());
            assertEquals(face,found.steps().get(1).target());
            assertEquals(face,found.steps().get(2).target());
            assertTrue(Planning.solve(scan,new Input(goal,area,Map.of(),Set.of(face),Set.of(),32)).steps().isEmpty());
            assertTrue(Planning.solve(scan,new Input(goal,area,Map.of(),Set.of(),Set.of(),1)).steps().isEmpty());
        }
    }

    @Test void requireVerifiedHalfHeightAndClearance() {
        var top=Scene.p(2,2,0);
        var target=new Source(Scene.p(3,2,0),block);
        var samples=new ArrayList<>(List.of(Scene.air(0,3,0),new Observation(near,Truth.TRUE,Surface.PARTIAL,0),
                Scene.air(1,2,0),Scene.air(1,3,0),Scene.solid(2,1,0),Scene.air(2,2,0),Scene.air(2,3,0)));
        var rules=Map.of(block,new Harvest(block,item,null,10));
        var area=new Planning.Scene(start,Set.of(top),List.of(target),0,4,null,Set.of(),start,6,Set.of(near));
        for(int i=0;i<3;i++) {
            var scan=new AgentView(view.owner(),view.space(),view.observedAt(),1,view.pose(),samples);
            var plan=Planning.solve(scan,new Input(goal,area,rules,Set.of(),Set.of(),128));
            if(i==0) {
                assertEquals(target,plan.source());
                assertTrue(plan.steps().get(0).half());
                assertEquals(top,plan.steps().get(1).target());
            } else assertNull(plan.source());
            samples.removeIf(o->o.cell().equals(Scene.p(1,3,0)));
            if(i==1) samples.add(Scene.solid(1,3,0));
        }
    }

    @Test void learnedPriceCannotGrantCapabilityOrChangeTheHorizon() {
        var raw=new Source(far,block);
        var rules=Map.of(block,new Harvest(block,item,null,15));
        var scene=new Planning.Scene(start,Set.of(near),List.of(raw),2,1,null,Set.of());
        var prior=Planning.solve(view,new Input(goal,scene,rules,Set.of(),Set.of(),128));
        var sparse=Experience.Memory.empty(view.owner()).estimate(0);
        assertEquals(prior,Planning.solve(view,new Input(goal,scene,rules,Set.of(),Set.of(),128,null,sparse)));
        var learned=new Experience.Estimate(8,12,0,
                Experience.Basis.SUPPORTED);
        var plan=Planning.solve(view,new Input(goal,scene,rules,Set.of(),Set.of(),128,null,learned));
        assertEquals(prior.steps(),plan.steps());
        assertEquals(25,plan.prefixCost());
        assertEquals(26,plan.cost());
        var tool=new Ref(Kind.ITEM,"test:tool");
        var missing=Map.of(block,new Harvest(block,item,tool,15));
        assertNull(Planning.solve(view,new Input(goal,scene,missing,Set.of(),Set.of(),128,null,learned)).source());
        var held=new Planning.Scene(start,Set.of(near),List.of(raw),2,1,tool,Set.of());
        assertEquals(prior,Planning.solve(view,new Input(goal,held,rules,Set.of(),Set.of(),128,null,learned)));
        assertNull(Planning.solve(view,new Input(goal,scene,rules,Set.of(),Set.of(),0,null,learned)).source());
    }
}

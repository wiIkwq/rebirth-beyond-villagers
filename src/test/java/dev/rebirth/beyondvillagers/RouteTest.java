package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteTest {
    final UUID world=UUID.randomUUID();
    final Identity.AgentId owner=new Identity.AgentId(world,UUID.randomUUID());
    final Cell start=new Cell(0,1,0),end=new Cell(3,1,4);
    final Set<Cell> floor=new HashSet<>();
    AgentView scan(Cell missing) {
        List<Observation> samples=new ArrayList<>();
        for(int x=-5;x<=5;x++) for(int z=-5;z<=5;z++) if(x*x+z*z<=25) {
            var c=new Cell(x,1,z);
            floor.add(c);
            if(c.equals(missing)) continue;
            samples.add(new Observation(new Cell(x,0,z),Truth.TRUE));
            samples.add(new Observation(c,Truth.FALSE));
            samples.add(new Observation(new Cell(x,2,z),Truth.FALSE));
        }
        return new AgentView(owner,new Identity.Space(world,"test:lab"),new Clocks.SimulationTick(240),1,
                new Pose(.5,2,.5,0,0),samples);
    }
    Planning.Scene scene() { return new Planning.Scene(start,floor,List.of(),0,0,null,Set.of()); }
    Routes.Design design() { return Planning.travel(scan(null),scene(),end,true).orElseThrow(); }
    @Test void alternatives() {
        var d=design();
        var v=scan(null);
        assertTrue(d.comparable());
        assertNotEquals(d.a().path(),d.b().path());
        assertEquals(d.a(),Planning.travel(v,scene(),end,false).orElseThrow().a());
        assertTrue(Planning.stillClear(v,scene(),d));
        assertEquals(start,d.back().get(d.back().size()-1));
        assertTrue(d.b().ticks()>0 && d.a().length()>=5);
        var transfer=Planning.travel(v,scene(),new Cell(-4,1,3),true).orElseThrow();
        assertEquals(Routes.dependency(d),Routes.dependency(transfer));
        assertNotEquals(Routes.dependency(d),Routes.dependency(Planning.travel(v,scene(),new Cell(2,1,1),true).orElseThrow()));
    }
    @Test void utility() {
        var d=design();
        var u=Routes.assess(d,9,1);
        assertTrue(u.explore() && u.breakEven()>1);
        assertFalse(Routes.assess(d,1500,1).explore());
        var shortTrip=Planning.travel(scan(null),scene(),new Cell(1,1,0),true).orElseThrow();
        assertFalse(Routes.assess(shortTrip,9,1).explore());
    }
    @Test void coverage() {
        var d=design();
        assertFalse(Planning.stillClear(scan(d.b().path().get(0)),scene(),d));
        assertTrue(Planning.travel(scan(end),scene(),end,true).isEmpty());
        assertEquals(d,Planning.travel(scan(new Cell(-2,1,0)),scene(),end,true).orElseThrow());
    }
    private Routes.Attempt run(boolean b,int time,long end) {
        return new Routes.Attempt(UUID.randomUUID(),b,List.of(UUID.randomUUID()),time,5,end);
    }
    private List<RouteEvidence.Pair> batch(int a,int b,long offset) {
        return RouteEvidence.series(UUID.randomUUID(),design(),List.of(run(false,a,offset+60),run(true,b,offset+120),
                run(true,b,offset+180),run(false,a,offset+240)));
    }
    @Test void revision() {
        var key=Routes.dependency(design());
        var empty=new RouteEvidence.Book(List.of());
        var evidence=batch(40,36,0);
        var win=empty.append(evidence,240);
        assertEquals(RouteEvidence.Status.SUPPORTED,win.claim(key,240).status());
        assertTrue(Planning.preferAlternative(design(),win,240));
        var input=new Planning.Input(new Rcm.Goal(new Rcm.Ref(Rcm.Kind.GOAL,"test:collect"),
                new Rcm.HasAtLeast(new Rcm.Ref(Rcm.Kind.ITEM,"test:chip"),new Rcm.Quantity(1,Rcm.Unit.ITEMS))),
                new Planning.Scene(start,floor,List.of(new Planning.Source(end,new Rcm.Ref(Rcm.Kind.ITEM,"test:chip"))),
                        0,1,null,Set.of()),Map.of(),Set.of(),Set.of(),512);
        assertEquals(design().a().path().get(0),Planning.solve(scan(null),input).steps().get(0).target());
        assertEquals(design().b().path().get(0),Planning.measure(scan(null),input,win).plan().steps().get(0).target());
        // Travel times sequential actions. Stock shares one boundary tick.
        assertEquals(36-1+Actions.Definition.PICKUP_ITEM.ticks,Planning.measure(scan(null),input,win).plan().cost());
        assertSame(win,win.append(evidence,240));
        assertThrows(IllegalArgumentException.class,()->new RouteEvidence.Book(List.of(evidence.get(0),evidence.get(0))));
        assertEquals(RouteEvidence.Status.STALE,win.claim(key,25000).status());
        assertEquals(RouteEvidence.Status.INCONCLUSIVE,empty.append(batch(37,36,0),240).claim(key,240).status());
        var contrary=batch(36,40,240);
        assertEquals(RouteEvidence.Status.REFUTED,empty.append(contrary,480).claim(key,480).status());
        var revised=win.append(contrary,480);
        assertEquals(RouteEvidence.Status.CONFLICT,revised.claim(key,480).status());
        assertFalse(Planning.preferAlternative(design(),revised,480));
        assertEquals(RouteEvidence.Status.UNKNOWN,revised.claim(new Routes.Dependency(1,2,.6,1.95),480).status());
        for(int i=2;i<=8;i++) revised=revised.append(batch(40,36,240*i),240*(i+1));
        assertEquals(16,revised.pairs().size());
        assertEquals(RouteEvidence.Status.CONFLICT,revised.claim(key,2400).status());
    }
}

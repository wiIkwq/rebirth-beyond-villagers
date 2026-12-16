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
        return new AgentView(owner,new Identity.Space(world,"test:lab"),new Clocks.SimulationTick(1),1,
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
    @Test void coverage() {
        var d=design();
        assertFalse(Planning.stillClear(scan(d.b().path().get(0)),scene(),d));
        assertTrue(Planning.travel(scan(end),scene(),end,true).isEmpty());
        assertEquals(d,Planning.travel(scan(new Cell(-2,1,0)),scene(),end,true).orElseThrow());
    }
}

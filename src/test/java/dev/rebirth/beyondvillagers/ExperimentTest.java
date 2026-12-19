package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experiment;
import dev.rebirth.beyondvillagers.awake.Experiment.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExperimentTest {
    AgentId owner=new AgentId(UUID.randomUUID(),UUID.randomUUID());
    Experiment start(Domain d) {
        return new Experiment(owner,UUID.randomUUID(),UUID.randomUUID(),0,new Design(d,10,20,2,2));
    }
    @Test void contracts() {
        for(var d:Domain.values()) {
            var x=start(d);
            assertFalse(x.admit(1590,true,true,20));
            var y=start(d);
            assertTrue(y.admit(1,true,true,25));
            var ops=List.of(UUID.randomUUID());
            assertTrue(y.observe(y.begin(2),ops,3));
            assertFalse(y.observe(y.begin(5),ops,6));
            assertFalse(y.publish(6,owner,()->fail("partial")));
            var z=start(d);
            assertTrue(z.admit(0,true,true,15));
            assertTrue(z.observe(z.begin(3),ops,5));
            assertFalse(z.observe(z.begin(6),List.of(UUID.randomUUID()),1601));
            assertEquals("BUDGET",z.reason());
        }
    }
    @Test void related() {
        var op=UUID.randomUUID();
        var g=UUID.randomUUID();
        var a=new Evidence(owner,Origin.OWN,op,g,10,null,"step",g);
        var b=new Evidence(owner,Origin.OWN,UUID.randomUUID(),g,11,null,"step",g);
        assertEquals(Relation.INDEPENDENT,a.compare(b,Aspect.OPERATION));
        assertEquals(Relation.DEPENDENT,a.compare(b,Aspect.GOAL));
        assertEquals(Relation.DEPENDENT,a.compare(b,Aspect.STUDY));
        assertEquals(Relation.UNKNOWN,a.compare(b,Aspect.STATISTICAL));
        assertEquals(Relation.SAME,a.compare(new Evidence(owner,Origin.REPORT,op,null,10,15L,"step",null)));
        assertEquals(Relation.UNKNOWN,a.compare(new Evidence(owner,Origin.OTHER,null,null,10,null,"step",null)));
        assertEquals(Relation.UNKNOWN,a.compare(new Evidence(owner,Origin.REPORT,UUID.randomUUID(),null,10,20L,"step",null)));
    }
}

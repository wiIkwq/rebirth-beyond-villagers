package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExperienceTest {
    final AgentId owner=new AgentId(UUID.randomUUID(),UUID.randomUUID());
    final UUID goal=UUID.randomUUID();
    Memory memory=Memory.empty(owner);
    Sample add(int ticks) {
        var s=new Sample(UUID.randomUUID(),goal,1,memory.latest()+1,10,ticks);
        memory=memory.observe(owner,s);
        return s;
    }
    @Test void supportConflictAndRecovery() {
        for(int i=0;i<3;i++) add(8);
        assertEquals(Basis.SPARSE,memory.estimate(4).basis());
        assertEquals(10,memory.estimate(4).ticks());
        add(8);
        assertEquals(8,memory.estimate(4).ticks());
        add(14);
        assertEquals(Basis.DISPUTED,memory.estimate(5).basis());
        assertEquals(10,memory.estimate(5).ticks());
        for(int i=0;i<12;i++) add(14);
        assertEquals(14,memory.estimate(17).ticks());
        assertEquals(Basis.STALE,memory.estimate(30000).basis());
        assertEquals(Basis.INCOMPATIBLE,memory.estimate(0).basis());
        assertEquals(8,memory.fastest().ticks());
    }
    @Test void boundedAndIdempotent() {
        var first=add(20);
        assertSame(memory,memory.observe(owner,first));
        assertSame(memory,memory.observe(owner,new Sample(first.operation(),goal,1,2,10,20)));
        for(int i=0;i<10000;i++) add(8+i%2);
        assertSame(memory,memory.observe(owner,first));
        assertEquals(10001,memory.total());
        assertEquals(12,memory.recent().size());
        assertEquals(first,memory.slowest());
        assertSame(memory,memory.observe(new AgentId(owner.world(),UUID.randomUUID()),
                new Sample(UUID.randomUUID(),goal,1,20000,10,9)));
        assertThrows(IllegalArgumentException.class,()->new Sample(goal,goal,1,0,10,37));
    }
    @Test void onlyConfirmedComparableExecution() {
        for(var a:Definition.values()) for(var state:State.values()) for(var reason:Detail.values())
            for(var context:Context.values()) for(boolean clean:new boolean[]{true,false}) {
                var result=ActionResult.classify(a,state,reason);
                assertEquals(a==Definition.MOVE_TO && state==State.COMPLETED && context==Context.FLAT_EMPTY && clean,
                        Experience.eligible(a,context,state,result,clean));
            }
        for(var effect:Effect.values()) if(effect!=Effect.CONFIRMED)
            assertFalse(Experience.eligible(Definition.MOVE_TO,Context.FLAT_EMPTY,State.COMPLETED,
                    new ActionResult(effect,Detail.OK),true));
    }
}

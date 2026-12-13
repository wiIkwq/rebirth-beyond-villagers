package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class AttentionTest {
    @Test void focus() {
        var a=new Attention();
        var d=new Delta.Change(1,Map.of(),false);
        var p=new Pose(0,0,0,0,0);
        var samples=List.of(solid(-2,0,0),solid(2,0,0));
        var sound=new Echo("blocks",0,1,2,new dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick(1),.5);
        assertEquals(p(2,0,0),a.choose(samples,d,List.of(),List.of(sound),p).get().cell());
        assertTrue(a.choose(List.of(),d,List.of(),List.of(sound),p).isEmpty());
        for(int i=0;i<3;i++) assertEquals(p(-2,0,0),a.choose(samples,d,List.of(),List.of(),p).get().cell());
        assertEquals(p(2,0,0),a.choose(samples,d,List.of(),List.of(),p).get().cell());
    }
}

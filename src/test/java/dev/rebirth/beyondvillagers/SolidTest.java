package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class SolidTest {
    @Test void contact() {
        var samples=List.of(solid(0,0,0),new Observation(p(0,1,0),Truth.TRUE,Surface.PARTIAL,-1));
        var graph=Solid.build(Avs.segment(samples),samples);
        assertEquals(2,graph.nodes().size());
        assertEquals(Solid.Relation.ABOVE,graph.links().get(0).relation());
        assertEquals(1,graph.alternatives().size());
        var pair=Solid.build(Avs.segment(scene()),scene()).nodes().get(p(0,0,0));
        assertEquals(10,pair.faces());
        assertEquals(2,pair.openFaces());
    }
}

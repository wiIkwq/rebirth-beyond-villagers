package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class SpatialTest {
    @Test void links() {
        var s=Solid.build(Avs.segment(scene()),scene());
        var air=VoidGraph.build(scene());
        var graph=Spatial.join(s,air);
        assertSame(s,graph.solid());
        assertSame(air,graph.air());
        assertEquals(1,graph.links().size());
        assertTrue(Spatial.join(s,VoidGraph.build(List.of())).links().isEmpty());
        assertThrows(IllegalArgumentException.class,()->Spatial.join(s,VoidGraph.build(List.of(air(0,0,0)))));
    }
}

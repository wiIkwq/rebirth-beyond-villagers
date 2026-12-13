package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class VoidGraphTest {
    @Test void clearance() {
        var a=new ArrayList<Observation>();
        for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) for(int k=-1;k<=1;k++) a.add(air(i,j,k));
        var g=VoidGraph.build(a);
        assertEquals(2,g.clearance().get(p(0,0,0)));
        assertEquals(2,g.nodes().size());
        assertEquals(1,g.portals().size());
        var split=VoidGraph.build(List.of(air(0,0,0),air(2,0,0)));
        assertEquals(2,split.nodes().size());
        assertTrue(split.portals().isEmpty());
        assertEquals(6,split.nodes().get(0).unknownFaces());
    }
}

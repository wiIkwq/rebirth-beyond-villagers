package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class PossibilityTest {
    @Test void enoughSpace() {
        var a=scene();
        var g=Spatial.join(Solid.build(Avs.segment(a),a),VoidGraph.build(a));
        assertEquals(2,Possibility.find(g,.6f,1.95f).size());
        assertTrue(Possibility.find(g,1.2f,1.95f).isEmpty());
        assertTrue(Possibility.find(g,.6f,2.01f).isEmpty());
    }
}

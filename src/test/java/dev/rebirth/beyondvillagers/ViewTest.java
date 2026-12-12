package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.Identity.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import static dev.rebirth.beyondvillagers.foundation.Rcm.Truth.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ViewTest {
    @Test void newCandidateInvalidatesAbsence() {
        var id = new AgentId(UUID.randomUUID(), UUID.randomUUID());
        var space = new Space(id.world(),"minecraft:overworld");
        var list = new ArrayList<Observation>();
        var old = new AgentView(id,space,new SimulationTick(2),1,new Pose(0,1,0,0,0),list);
        var cell = new Cell(1,2,3);
        list.add(new Observation(cell, TRUE));
        var next = new AgentView(id,space,old.observedAt(),1,new Pose(0,1,0,0,0),list);
        assertEquals(UNKNOWN, old.occupied(cell));
        assertFalse(old.reusableFor(next));
        var moved=new AgentView(id,space,old.observedAt(),1,new Pose(0,1,0,90,0),list);
        assertFalse(next.reusableFor(moved));
        assertThrows(UnsupportedOperationException.class, next.samples()::clear);
        list.add(new Observation(cell,FALSE));
        assertThrows(IllegalArgumentException.class, () -> new AgentView(id,space,old.observedAt(),2,new Pose(0,1,0,0,0),list));
    }
}

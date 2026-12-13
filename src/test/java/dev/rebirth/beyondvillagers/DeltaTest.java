package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class DeltaTest {
    @Test void visibility() {
        var d=new Delta();
        var p=p(0,0,0);
        var x=d.update(1,scene(),List.of());
        assertEquals(x.revision(),d.update(2,scene(),List.of()).revision());
        assertEquals(Delta.Kind.LOST,d.update(3,List.of(),List.of()).dirty().get(p));
        assertEquals(2,d.past().get(p).lastSeen());
        assertEquals(Delta.Kind.RETURNED,d.update(4,scene(),List.of()).dirty().get(p));
        assertTrue(d.past().isEmpty());
        assertEquals(Delta.Kind.REMOVED,d.update(5,List.of(air(0,0,0)),List.of()).dirty().get(p));
        assertThrows(IllegalArgumentException.class,()->d.update(4,List.of(),List.of()));
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class AvsTest {
    @Test void visibleOnly() {
        var a=Avs.segment(scene());
        assertEquals(1,a.parts().size());
        assertEquals(2,a.membership().size());
        var b=new ArrayList<>(scene());
        Collections.reverse(b);
        assertEquals(a,Avs.segment(b));
        assertEquals(2,Avs.segment(List.of(solid(0,0,0),solid(2,0,0))).parts().size());
        assertTrue(Avs.segment(List.of(air(1,0,0))).parts().isEmpty());
    }
}

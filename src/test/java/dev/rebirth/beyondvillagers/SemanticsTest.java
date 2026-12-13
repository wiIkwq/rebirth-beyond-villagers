package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class SemanticsTest {
    @Test void competing() {
        var a=List.of(solid(1,0,0),solid(1,1,0),air(0,0,0));
        var fp=Fingerprint.build(Spatial.join(Solid.build(Avs.segment(a),a),VoidGraph.build(a)));
        var model=new Semantics();
        var result=model.infer(fp);
        assertEquals(2,result.get(p(1,0,0)).size());
        assertEquals(result,model.infer(fp));
        assertTrue(model.infer(Map.of()).isEmpty());
    }
}

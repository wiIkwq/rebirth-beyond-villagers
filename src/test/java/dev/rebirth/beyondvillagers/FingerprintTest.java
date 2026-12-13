package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class FingerprintTest {
    private static Fingerprint one(List<Observation> a) {
        var g=Spatial.join(Solid.build(Avs.segment(a),a),VoidGraph.build(a));
        return Fingerprint.build(g).values().iterator().next();
    }
    @Test void partial() {
        var f=one(List.of(solid(0,0,0),solid(1,0,0)));
        assertEquals(f,one(List.of(solid(3,0,4),solid(3,0,5))));
        assertEquals(.5,f.overlap(one(List.of(solid(0,0,0)))));
        assertNotEquals(f,one(scene()));
    }
}

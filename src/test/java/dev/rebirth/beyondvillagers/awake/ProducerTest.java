package dev.rebirth.beyondvillagers.awake;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import dev.rebirth.beyondvillagers.awake.Actions.*;

class ProducerTest {
    @Test void alternativesAndCycle() {
        var actions=EnumSet.noneOf(Definition.class);
        // Synthetic dependency index, never added to executable definitions.
        Planning.relevant(Predicate.AT,actions,Map.of(
                Predicate.AT,List.of(Definition.MOVE_TO,Definition.LOOK_AT),
                Predicate.STAND,List.of(Definition.MOVE_TO)));
        assertEquals(EnumSet.of(Definition.MOVE_TO,Definition.LOOK_AT),actions);
    }
}

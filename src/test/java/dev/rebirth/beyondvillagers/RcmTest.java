package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import static dev.rebirth.beyondvillagers.foundation.Rcm.Truth.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.util.List;

class RcmTest {
    @Test void logic() {
        assertEquals(UNKNOWN, UNKNOWN.not());
        assertEquals(FALSE, FALSE.and(UNKNOWN));
        assertEquals(TRUE, UNKNOWN.or(TRUE));
        assertEquals(UNKNOWN, UNKNOWN.or(FALSE));
        assertEquals(UNKNOWN, TRUE.and(UNKNOWN));
    }

    @Test void incompleteQuantifiers() {
        assertEquals(UNKNOWN, Rcm.exists(List.of(), false));
        assertEquals(UNKNOWN, Rcm.all(List.of(TRUE), false));
        assertEquals(TRUE, Rcm.exists(List.of(TRUE), false));
        assertEquals(FALSE, Rcm.all(List.of(FALSE), false));
        assertEquals(FALSE, Rcm.exists(List.of(), true));
        assertEquals(TRUE, Rcm.all(List.of(), true));
    }

    @Test void noInventedNegative() {
        var ref = new Ref(Kind.ITEM, "minecraft:stone");
        var one = new Quantity(1, Unit.ITEMS);
        var goal = new Goal(new Ref(Kind.GOAL,"rebirth_beyond_villagers:inventory"), new HasAtLeast(ref,one));
        var action = new Action(new Ref(Kind.ACTION,"rebirth_beyond_villagers:place"),goal.desired(),new Quantity(1,Unit.TICKS),1);
        assertThrows(IllegalArgumentException.class,()->new Action(action.id(),goal.desired(),one,1));
        for (var evidence : Evidence.values()) {
            if (evidence != Evidence.OBSERVED)
                assertEquals(UNKNOWN, action.precondition().evaluate(one, evidence, true));
        }
        var zero = new Quantity(0, Unit.ITEMS);
        assertEquals(UNKNOWN, goal.desired().evaluate(zero, Evidence.OBSERVED, false));
        assertEquals(FALSE, goal.desired().evaluate(zero, Evidence.OBSERVED, true));
        assertEquals(TRUE, goal.desired().evaluate(one, Evidence.OBSERVED, true));
    }

    @Test void dimensionalSafety() {
        var q = new Quantity(Long.MAX_VALUE,Unit.BLOCKS);
        assertThrows(ArithmeticException.class, () -> q.plus(q));
        assertThrows(IllegalArgumentException.class, () -> q.plus(new Quantity(1,Unit.TICKS)));
        assertThrows(IllegalArgumentException.class, () -> new Ref(Kind.BLOCK,"x").require(Kind.ITEM));
    }
}

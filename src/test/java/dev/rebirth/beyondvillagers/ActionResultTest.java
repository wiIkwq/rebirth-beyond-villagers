package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.awake.Actions.Definition.*;

class ActionResultTest {
    @Test void executionIsNotStockOrCausation() {
        assertEquals(Effect.PARTIAL,ActionResult.classify(BREAK_BLOCK,State.COMPLETED,Detail.UNVERIFIED).effect());
        assertEquals(Effect.CONFIRMED,ActionResult.classify(PICKUP_ITEM,State.COMPLETED,Detail.UNVERIFIED).effect());
        var unknown=ActionResult.classify(PICKUP_ITEM,State.OUTCOME_UNCERTAIN,Detail.INVALID_STEP);
        assertEquals(Effect.UNRESOLVED,unknown.effect());
        assertEquals(Cause.UNKNOWN,unknown.detail().cause);
        assertEquals(Effect.CANCELLED,ActionResult.classify(MOVE_TO,State.CANCELLED,Detail.UNVERIFIED).effect());
        assertEquals(Cause.EXTERNAL,Detail.TARGET_CHANGED.cause);
        assertEquals(Cause.INFORMATION,Detail.NO_EVIDENCE.cause);
        assertEquals(Cause.AGENT,Detail.INVALID_STEP.cause);
        assertEquals(Cause.TECHNICAL,Detail.POLICY.cause);
        assertEquals(Cause.UNKNOWN,Detail.UNVERIFIED.cause);
    }
}

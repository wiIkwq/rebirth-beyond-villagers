package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Clocks.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClockTest {
    @Test void pauseUnloadAndDimensionTransfer() {
        var a = new AgentTime(0, new SimulationTick(0)).step(new SimulationTick(1));
        var b = a.step(new SimulationTick(9000));
        assertEquals(2, b.active());
        assertSame(b, b.step(new SimulationTick(9000)));
        assertThrows(IllegalStateException.class, () -> b.step(new SimulationTick(2)));
    }

    @Test void overflowStops() {
        assertThrows(ArithmeticException.class, () -> new SimulationTick(Long.MAX_VALUE).next());
    }
}

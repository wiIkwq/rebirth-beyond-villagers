package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.perception.Directions;
import dev.rebirth.beyondvillagers.perception.Directions.Ray;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectionTest {
    @Test void sphereIsDeterministicAndNormalized() {
        var rays = Directions.sphere(512, 0);
        assertEquals(rays, Directions.sphere(512, 0));
        assertNotEquals(rays, Directions.sphere(512, 0.1));
        assertEquals(512, rays.stream().distinct().count());
        assertEquals(256, rays.stream().filter(r -> r.y() > 0).count());
        for (var r : rays) assertEquals(1, r.x()*r.x()+r.y()*r.y()+r.z()*r.z(), 1e-12);
    }

    @Test void rejectUnboundedOrInvalidInput() {
        assertThrows(IllegalArgumentException.class, () -> Directions.sphere(2049,0));
        assertThrows(IllegalArgumentException.class, () -> Directions.sphere(0,0));
        assertThrows(IllegalArgumentException.class, () -> new Ray(0,0,0));
        assertThrows(IllegalArgumentException.class, () -> new Ray(Double.NaN,0,0));
    }
}

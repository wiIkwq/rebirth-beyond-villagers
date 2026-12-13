package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class DetailTest {
    @Test void stable() {
        var d=new Detail();
        var obs=List.of(solid(5,0,0));
        var c=p(5,0,0);
        var a=new Pose(.6,.5,.5,0,0);
        assertEquals(2,d.update(a,obs,Optional.empty()).get(c));
        assertEquals(2,d.update(new Pose(.3,.5,.5,0,0),obs,Optional.empty()).get(c));
        assertEquals(1,d.update(new Pose(-1,.5,.5,0,0),obs,Optional.empty()).get(c));
        assertEquals(3,d.update(a,obs,Optional.of(new Attention.Focus(c,.3,"shape"))).get(c));
        assertEquals(5,d.refine(obs).size());
        assertTrue(d.update(a,List.of(),Optional.empty()).isEmpty());
    }
}

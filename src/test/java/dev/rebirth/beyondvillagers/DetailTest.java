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
        assertEquals(2,d.update(a,obs,Optional.empty()).get(c).ordinal());
        assertEquals(2,d.update(new Pose(.3,.5,.5,0,0),obs,Optional.empty()).get(c).ordinal());
        assertEquals(1,d.update(new Pose(-1,.5,.5,0,0),obs,Optional.empty()).get(c).ordinal());
        assertEquals(3,d.update(a,obs,Optional.of(new Attention.Focus(c,.3,"shape"))).get(c).ordinal());
        assertEquals(5,d.refine(obs).size());
        assertTrue(d.update(a,List.of(),Optional.empty()).isEmpty());
    }

    @Test void retainOlderDetailWithoutSubstitutingIt() {
        var d=new Delta();
        var cell=p(0,0,1);
        var pose=new Pose(0,0,0,0,0);
        var samples=List.of(solid(0,0,1));
        d.update(10,samples,List.of());
        d.provenance(pose,Map.of(cell,Detail.SensorDetail.FOCUSED));
        d.update(11,samples,List.of());
        d.provenance(pose,Map.of(cell,Detail.SensorDetail.MEDIUM));
        assertEquals(10,d.past().get(cell).lastSeen());
        assertEquals(Detail.SensorDetail.FOCUSED,d.past().get(cell).detail());
        d.update(12,List.of(air(0,0,1)),List.of());
        assertTrue(d.past().isEmpty());
    }
}

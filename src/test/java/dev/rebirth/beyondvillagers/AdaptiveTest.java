package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class AdaptiveTest {
    @Test void splitAndFallback() {
        var base=Directions.sphere(100,0);
        var eye=new Pose(0,1,0,0,0);
        var p=solid(1,0,1);
        var change=new Delta.Change(1,Map.of(p.cell(),Delta.Kind.ADDED),false);
        var plan=Directions.adaptive(base,eye,List.of(p,solid(2,0,2)),change,p.cell(),1,false);
        assertEquals(List.of(40,30,20,10),List.of(plan.passive(),plan.novel(),plan.focus(),plan.revisit()));
        assertEquals(100,plan.rays().size());
        assertEquals(base,Directions.adaptive(base,eye,List.of(),change,null,0,true).rays());
    }

    @Test void lastSeenDoesNotFollowOccludedTarget() {
        var tracks=new Tracks();
        var a=new Sighting(p(1,0,0),Appearance.CREATURE,2);
        var b=new Sighting(p(2,0,0),Appearance.CREATURE,2);
        tracks.observe(List.of(a),5);
        tracks.observe(List.of(b),6);
        var t=tracks.recent().get(0);
        assertTrue(t.moved());
        assertEquals(1,t.id());
        tracks.observe(List.of(),7);
        assertEquals(t,tracks.recent().get(0));
        assertTrue(t.uncertainty(8)>t.uncertainty(6));
        tracks.observe(List.of(a,a),8);
        assertTrue(tracks.recent().stream().allMatch(x->x.tentative() && x.id()!=t.id()));
        tracks.observe(List.of(),29);
        assertTrue(tracks.recent().isEmpty());
    }
}

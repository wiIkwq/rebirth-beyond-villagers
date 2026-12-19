package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class AttentionTest {
    @Test void splitMergeAndReturnAreNotStableIdentities() {
        var tracks=new Tracks();
        var a=new Sighting(p(-1,1,0),Appearance.CREATURE,2);
        var b=new Sighting(p(1,1,0),Appearance.CREATURE,2);
        var center=new Sighting(p(0,1,0),Appearance.CREATURE,2);
        tracks.observe(List.of(a,b),1);
        tracks.observe(List.of(center),2);
        var merged=tracks.recent().get(0);
        assertTrue(merged.tentative());
        tracks.observe(List.of(a,b),3);
        assertTrue(tracks.recent().stream().filter(t->t.tick()==3).noneMatch(t->t.id()==merged.id()));
        tracks.observe(List.of(),30);
        assertTrue(tracks.recent().isEmpty());
        tracks.observe(List.of(center),31);
        assertNotEquals(merged.id(),tracks.recent().get(0).id());
        assertTrue(tracks.recent().get(0).tentative());
    }

    @Test void observedGap() {
        var tracks=new Tracks();
        var item=new Sighting(p(1,0,0),Appearance.ITEM,1);
        tracks.observe(List.of(item),5);
        tracks.observe(List.of(item),6);
        var id=tracks.recent().get(0).id();
        tracks.observe(List.of(),7);
        tracks.observe(List.of(item),8);
        var current=tracks.recent().get(0);
        assertTrue(current.tentative());
        assertNotEquals(id,current.id());
        assertFalse(current.moved());
    }

    @Test void focus() {
        var a=new Attention();
        var d=new Delta.Change(1,Map.of(),false);
        var p=new Pose(0,0,0,0,0);
        var samples=List.of(solid(-2,0,0),solid(2,0,0));
        var sound=new Echo("blocks",0,1,2,new dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick(1),.5);
        assertEquals(p(2,0,0),a.choose(samples,d,List.of(),List.of(sound),p).get().cell());
        assertTrue(a.choose(List.of(),d,List.of(),List.of(sound),p).isEmpty());
        for(int i=0;i<3;i++) assertEquals(p(-2,0,0),a.choose(samples,d,List.of(),List.of(),p).get().cell());
        assertEquals(p(2,0,0),a.choose(samples,d,List.of(),List.of(),p).get().cell());
    }
}

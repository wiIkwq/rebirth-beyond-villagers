package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.ObservedMotion.*;
import dev.rebirth.beyondvillagers.awake.Experience.Basis;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ObservedMotionTest {
    final AgentId owner=new AgentId(UUID.randomUUID(),UUID.randomUUID());
    final Cell start=new Cell(0,0,0);
    private List<Episode> passage(String variant) {
        var w=new Watch();
        var result=new ArrayList<Episode>();
        for(int t=0;t<65;t++) {
            if(t==21 && variant.equals("gap")) continue;
            int x=t<15?0:t<22?1:t<29?2:3;
            var c=new Cell(x,0,0);
            if(t==21 && variant.equals("lost")) c=null;
            if(t==21 && variant.equals("level")) c=new Cell(1,1,0);
            if(t>=29 && variant.equals("turn")) c=new Cell(2,0,1);
            int id=t>=21 && variant.equals("switch")?2:1;
            w.frame(t,id,c).ifPresent(result::add);
            w.frame(t,id,c).ifPresent(result::add);
        }
        return result;
    }
    @Test void onePerEpisode() {
        assertEquals(List.of(new Episode(15,29,2,0)),passage("clear"));
    }
    @Test void noInterpolation() {
        for(String v:List.of("gap","lost","level","turn","switch")) assertTrue(passage(v).isEmpty(),v);
    }
    Evidence passes(int ticks) {
        var e=Evidence.empty(owner);
        for(int i=0;i<4;i++) {
            var p=new Episode(i*50,i*50+ticks,i%2==0?2:-2,0);
            e=e.add(owner,p,200);
        }
        return e;
    }
    @Test void transferDependsOnObservedPace() {
        assertEquals(8,passes(14).estimate(200).ticks());
        assertEquals(9,passes(16).estimate(200).ticks());
        assertEquals(10,passes(18).estimate(200).ticks());
        assertEquals(Basis.INCOMPATIBLE,passes(8).estimate(200).basis());
        assertEquals(Basis.INCOMPATIBLE,passes(21).estimate(200).basis());
        assertEquals(Basis.STALE,passes(14).estimate(30000).basis());
        assertEquals(Basis.DISPUTED,passes(14).add(owner,new Episode(210,228,2,0),240).estimate(240).basis());
    }
    @Test void conflictSurvivesOverflow() {
        var e=Evidence.empty(owner);
        for(int i=0;i<28;i++) {
            var t=50L*i;
            e=e.add(owner,new Episode(t,t+(i==0?18:14),i%2==0?2:-2,0),t+40);
        }
        assertEquals(Basis.DISPUTED,e.estimate(1500).basis());
        assertEquals(12,e.recent().size());
        assertEquals(28,e.total());
        assertEquals(Basis.STALE,e.estimate(30000).basis());
    }
    @Test void sameDirectionIsWeak() {
        var e=Evidence.empty(owner);
        for(int i=0;i<8;i++) e=e.add(owner,new Episode(i*40,i*40+14,0,2),360);
        assertEquals(Basis.SPARSE,e.estimate(360).basis());
    }
    @Test void localReplayFence() {
        var e=passes(14);
        for(int i=4;i<50;i++) e=e.add(owner,new Episode(i*50,i*50+14,2,0),3000);
        assertEquals(12,e.recent().size());
        assertEquals(50,e.total());
        assertSame(e,e.add(owner,new Episode(0,14,2,0),3000));
        assertSame(e,e.add(owner,e.recent().get(11),3000));
        assertSame(e,e.add(owner,new Episode(2460,2474,-2,0),3000));
        assertSame(e,e.add(owner,new Episode(2990,3004,2,0),3000));
        assertSame(e,e.add(new AgentId(owner.world(),UUID.randomUUID()),new Episode(2700,2714,2,0),3000));
    }
}

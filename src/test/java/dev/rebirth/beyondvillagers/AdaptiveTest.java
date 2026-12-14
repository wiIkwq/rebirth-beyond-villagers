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

    @Test void dependenciesAndLineage() {
        var index=new Structures();
        var sample=new JobsTest().view(1);
        var last=List.<Observation>of();
        var prior=Avs.segment(last);
        var random=new Random(4102);
        for(int i=0;i<80;i++) {
            var cells=new ArrayList<Observation>();
            for(int x=0;x<8;x++) {
                cells.add(solid(0,0,4*x));
                cells.add(solid(2,0,4*x));
                if(x==0?i%2==0:random.nextInt(5)!=0) cells.add(solid(1,0,4*x));
                else cells.add(air(1,0,4*x));
            }
            var parts=Avs.patch(last,prior,cells);
            assertEquals(Avs.segment(cells),parts);
            var v=new dev.rebirth.beyondvillagers.foundation.AgentView(sample.owner(),sample.space(),
                    new dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick(i),i,sample.pose(),cells);
            var result=SpatialWork.compute(v);
            assertEquals(result.geometry().space(),Spatial.join(Solid.build(parts,cells),VoidGraph.build(cells)));
            index.update(v,result.geometry());
            if(i==1 || i==2) {
                int step=i;
                assertEquals(step==1?2:1,index.records().stream().filter(r->r.lastObserved()==step &&
                    r.anchor().z()==0 && r.origins().size()==step && r.version()==1).count());
            }
            last=cells;
            prior=parts;
        }
        assertTrue(index.records().size()<=128);
        assertTrue(index.evictions()>0);
    }

    @Test void hysteresis() {
        var b=new dev.rebirth.beyondvillagers.foundation.TickBudget();
        var high=b.next(1,5,20,.2,.35,1000000,1,0,0,0,0);
        var low=b.next(1,52,12,.95,.95,13000000,1,24,2,9,40);
        assertTrue(low.rays()<high.rays() && low.structural()>=1);
        for(int i=1;i<12;i++) assertEquals(1,b.next(1,4,20,.1,.1,100000,1,0,0,0,0).pressure());
        assertEquals(0,b.next(1,4,20,.1,.1,100000,1,0,0,0,0).pressure());
    }
}

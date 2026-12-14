package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import java.util.*;

/** Pure immutable worker product. All cross-links have the same input revision. */
public record SpatialWork(GeometryCache.Geometry geometry,Map<Cell,List<Semantics.Hypothesis>> meanings,
                          List<Long> stageNs) {
    public static SpatialWork compute(AgentView view) {
        var cells=view.samples();
        long start=System.nanoTime();
        var parts=Avs.segment(cells);
        long a=System.nanoTime();
        var solid=Solid.build(parts,cells);
        long b=System.nanoTime();
        var air=VoidGraph.build(cells);
        long c=System.nanoTime();
        var graph=Spatial.join(solid,air);
        long d=System.nanoTime();
        var geometry=new GeometryCache.Geometry(graph,Fingerprint.build(graph));
        long e=System.nanoTime();
        var meanings=new Semantics().infer(geometry.prints());
        return new SpatialWork(geometry,meanings,List.of(a-start,b-a,c-b,d-c,e-d,System.nanoTime()-e));
    }
}

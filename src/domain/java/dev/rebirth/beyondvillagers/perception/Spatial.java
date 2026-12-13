package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** Cross-links reference nodes in one immutable frame, never persistent object identities. */
public record Spatial(Solid solid, VoidGraph air, List<Boundary> links) {
    public enum Relation { BOUNDS, COVERS }
    public record Boundary(Cell fragment,Cell region,Relation relation) {}
    public static Spatial join(Solid solid,VoidGraph air) {
        var links=new LinkedHashSet<Boundary>();
        for(var f:solid.fragments().parts()) for(var c:f.cells()) {
            if(air.regions().containsKey(c)) throw new IllegalArgumentException("conflicting occupancy");
            for(int i=0;i<6;i++) {
                var region=air.regions().get(Avs.next(c,i));
                if(region!=null) links.add(new Boundary(f.anchor(),region,i==4?Relation.COVERS:Relation.BOUNDS));
            }
        }
        return new Spatial(solid,air,List.copyOf(links));
    }
}

package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** Candidates only. Neither a path check nor permission to perform an action. */
public record Possibility(Cell feet,Cell support,int headroom,String condition,String expected,String risk,double confidence) {
    public static List<Possibility> find(Spatial g,float width,float height) {
        if(!(width>0 && width<=1 && height>0 && height<=4)) return List.of();
        var results=new ArrayList<Possibility>();
        for(var f:g.solid().fragments().parts()) {
            if(!g.solid().nodes().get(f.anchor()).surfaces().keySet().equals(Set.of(Surface.OPAQUE))) continue;
            for(var floor:f.cells()) {
                Cell c=floor;
                int clear=0;
                while(clear<Math.ceil(height) && g.air().regions().containsKey(c=Avs.next(c,1))) clear++;
                if(clear>=height) results.add(new Possibility(Avs.next(floor,1),floor,clear,
                        "verify support, reach and collision","stand","fall or obstruction",.4));
            }
        }
        return List.copyOf(results);
    }
}

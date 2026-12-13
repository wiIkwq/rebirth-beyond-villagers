package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** Per-resident, bounded recognition. Scores measure visible support, not probabilities. */
public final class Semantics {
    public enum Concept { PLANE, VERTICAL_BOUNDARY, OVERHANG, UPRIGHT }
    public record Hypothesis(Concept concept,double support) {}
    private final Map<Fingerprint,List<Hypothesis>> known=new LinkedHashMap<>();
    public Map<Cell,List<Hypothesis>> infer(Map<Cell,Fingerprint> prints) {
        var result=new HashMap<Cell,List<Hypothesis>>();
        prints.forEach((a,f)-> {
            var options=known.computeIfAbsent(f,Semantics::reason);
            if(known.size()>128) known.remove(known.keySet().iterator().next());
            if(!options.isEmpty()) result.put(a,options);
        });
        return Map.copyOf(result);
    }
    private static List<Hypothesis> reason(Fingerprint f) {
        if(f.shape().size()<2 || f.observedAirFaces()==0) return List.of();
        var options=new ArrayList<Hypothesis>();
        double density=f.shape().size()/(double)(f.shortSide()*f.longSide()*f.height());
        double support=Math.min(.9,.3*density+.6*f.observedAirFaces()/f.faces());
        if(f.height()==1 && f.shortSide()>1) options.add(new Hypothesis(Concept.PLANE,support));
        if(f.shortSide()==1 && f.height()>1 && f.boundaries()>0)
            options.add(new Hypothesis(Concept.VERTICAL_BOUNDARY,support));
        if(f.height()>f.longSide()) options.add(new Hypothesis(Concept.UPRIGHT,support));
        if(f.covers()>0 && f.longSide()>1) options.add(new Hypothesis(Concept.OVERHANG,support));
        return List.copyOf(options);
    }
}

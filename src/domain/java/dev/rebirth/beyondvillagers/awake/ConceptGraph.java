package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.awake.Concepts.*;
import dev.rebirth.beyondvillagers.awake.Acquisition.Context;
import java.util.*;

/** Scoped to one definition and revision. No graph survives a reasoning call. */
public final class ConceptGraph {
    public enum Relation { IS_A, ALTERNATIVE_TO, PART_OF, HAS_PROPERTY, ENABLES, REQUIRES, DERIVED_FROM }
    public record Edge(Label from,Relation relation,Label to) {
        public Edge {
            if(from==to || (relation!=Relation.IS_A && relation!=Relation.ALTERNATIVE_TO))
                throw new IllegalArgumentException("unsupported edge");
        }
    }
    private final Definition definition;
    private final Set<Edge> edges;
    public ConceptGraph(Definition definition,Set<Edge> edges) {
        this.definition=Objects.requireNonNull(definition);
        if(edges.size()>32) throw new IllegalArgumentException("capacity");
        this.edges=Set.copyOf(edges);
        for(var label:Label.values()) visit(label,EnumSet.noneOf(Label.class),0);
        if(definition.status()!=Status.SUPPORTED && !edges.isEmpty()) throw new IllegalArgumentException("unverified");
        for(var edge:edges) {
            if(edge.relation==Relation.ALTERNATIVE_TO) {
                if(!isMethod(edge.from) || !isMethod(edge.to)) throw new IllegalArgumentException("function");
            } else if(!isMethod(edge.from) || edge.to!=Label.UNIT_SOURCE &&
                    (edge.to!=Label.LOWER_HANDLING || !lower(edge.from)))
                throw new IllegalArgumentException("incompatible property");
        }
    }
    private boolean lower(Label method) {
        return method==Label.DIRECT?definition.loose().separates(definition.mined()):
                definition.mined().separates(definition.loose());
    }
    private static boolean isMethod(Label x) { return x==Label.DIRECT || x==Label.TRANSFORMED; }
    private void visit(Label node,EnumSet<Label> path,int depth) {
        if(depth>=4 || !path.add(node)) throw new IllegalArgumentException("inheritance cycle or depth");
        for(var e:edges) if(e.from==node && e.relation==Relation.IS_A) visit(e.to,path,depth+1);
        path.remove(node);
    }
    public static ConceptGraph project(Definition d) {
        if(d.status()!=Status.SUPPORTED) return new ConceptGraph(d,Set.of());
        var lower=d.loose().separates(d.mined())?Label.DIRECT:Label.TRANSFORMED;
        return new ConceptGraph(d,Set.of(
                new Edge(Label.DIRECT,Relation.IS_A,Label.UNIT_SOURCE),
                new Edge(Label.TRANSFORMED,Relation.IS_A,Label.UNIT_SOURCE),
                new Edge(lower,Relation.IS_A,Label.LOWER_HANDLING),
                new Edge(Label.DIRECT,Relation.ALTERNATIVE_TO,Label.TRANSFORMED)));
    }
    public Set<Label> parents(Label method,Context context) {
        if(!context.equals(definition.scope())) return Set.of();
        var result=EnumSet.noneOf(Label.class);
        for(var edge:edges) if(edge.from==method && edge.relation==Relation.IS_A) result.add(edge.to);
        return Set.copyOf(result);
    }
    public boolean alternatives(Label a,Label b,Context c) {
        return definition.scope().equals(c) && edges.stream().anyMatch(e->e.relation==Relation.ALTERNATIVE_TO &&
                (e.from==a && e.to==b || e.from==b && e.to==a));
    }
}

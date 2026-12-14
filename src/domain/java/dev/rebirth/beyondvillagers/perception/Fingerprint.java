package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** L0 is an index hint. L1..L3 use only visible cells and relations. */
public record Fingerprint(int shortSide,int height,int longSide,Map<Surface,Integer> material,
                          int faces,int observedAirFaces,List<Cell> shape,int boundaries,int covers) {
    public enum AHFLevel { INDEX, EXTENTS, SHAPE, RELATIONS }
    public AHFLevel available() {
        if(boundaries+covers>0) return AHFLevel.RELATIONS;
        return shape.isEmpty()?AHFLevel.EXTENTS:AHFLevel.SHAPE;
    }
    public int signature() { return hashCode(); }
    public static Map<Cell,Fingerprint> build(Spatial g) {
        var result=new LinkedHashMap<Cell,Fingerprint>();
        var links=new HashMap<Cell,int[]>();
        for(var edge:g.links()) links.computeIfAbsent(edge.fragment(),k->new int[2])[edge.relation().ordinal()]++;
        for(var f:g.solid().fragments().parts()) {
            var a=f.anchor();
            var n=g.solid().nodes().get(a);
            var count=links.getOrDefault(a,new int[2]);
            List<Cell> best=null;
            for(int i=0;i<4;i++) {
                var shifted=new ArrayList<Cell>();
                for(var c:f.cells()) {
                    int x=c.x()-n.min().x(),y=c.y()-n.min().y(),z=c.z()-n.min().z();
                    int X=n.width()-1-x,Z=n.depth()-1-z;
                    shifted.add(switch(i) {
                        case 0 -> new Cell(x,y,z);
                        case 1 -> new Cell(Z,y,x);
                        case 2 -> new Cell(X,y,Z);
                        default -> new Cell(z,y,X);
                    });
                }
                shifted.sort(Avs.ORDER);
                if(best==null || compare(shifted,best)<0) best=shifted;
            }
            result.put(a,new Fingerprint(Math.min(n.width(),n.depth()),n.height(),Math.max(n.width(),n.depth()),
                    n.surfaces(),n.faces(),n.openFaces(),List.copyOf(best),count[0],count[1]));
        }
        return Map.copyOf(result);
    }
    private static int compare(List<Cell> a,List<Cell> b) {
        for(int i=0;i<a.size();i++) {
            int v=Avs.ORDER.compare(a.get(i),b.get(i));
            if(v!=0) return v;
        }
        return 0;
    }
    public double overlap(Fingerprint other) {
        var common=new HashSet<>(shape);
        common.retainAll(other.shape);
        return common.size()/(double)(shape.size()+other.shape.size()-common.size());
    }
}

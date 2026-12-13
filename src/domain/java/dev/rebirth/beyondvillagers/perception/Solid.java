package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

public record Solid(Avs.Result fragments,Map<Cell,Node> nodes,List<Link> links,List<Pair> alternatives) {
    public record Node(Cell min,Cell max,int faces,int openFaces,Map<Surface,Integer> surfaces) {
        public int width() { return max.x()-min.x()+1; }
        public int height() { return max.y()-min.y()+1; }
        public int depth() { return max.z()-min.z()+1; }
    }
    public enum Relation { NEAR, ABOVE }
    public record Link(Cell from,Cell to,Relation relation) {}
    public record Pair(Cell left,Cell right,double score) {}
    public static Solid build(Avs.Result parts,List<Observation> samples) {
        var obs=new HashMap<Cell,Observation>();
        samples.forEach(o->obs.put(o.cell(),o));
        var nodes=new LinkedHashMap<Cell,Node>();
        var links=new LinkedHashSet<Link>();
        var choices=new ArrayList<Pair>();
        var degree=new HashMap<Cell,Integer>();
        for (var f:parts.parts()) {
            var a=f.anchor();
            int x=a.x(),y=a.y(),z=a.z(),X=x,Y=y,Z=z,faces=0,open=0;
            var surfaces=new EnumMap<Surface,Integer>(Surface.class);
            for (var c:f.cells()) {
                x=Math.min(x,c.x()); y=Math.min(y,c.y()); z=Math.min(z,c.z());
                X=Math.max(X,c.x()); Y=Math.max(Y,c.y()); Z=Math.max(Z,c.z());
                surfaces.merge(obs.get(c).surface(),1,Integer::sum);
                for(int i=0;i<6;i++) {
                    var p=Avs.next(c,i);
                    var b=parts.membership().get(p);
                    if(a.equals(b)) continue;
                    faces++;
                    if(obs.containsKey(p) && obs.get(p).occupied()==Truth.FALSE) open++;
                    if(b==null || i>=3) continue;
                    var link=i==1?new Link(b,a,Relation.ABOVE):new Link(a,b,Relation.NEAR);
                    if(links.add(link) && degree.getOrDefault(a,0)<3 && degree.getOrDefault(b,0)<3) {
                        choices.add(new Pair(a,b,.5*f.cohesion()));
                        degree.merge(a,1,Integer::sum);
                        degree.merge(b,1,Integer::sum);
                    }
                }
            }
            nodes.put(a,new Node(new Cell(x,y,z),new Cell(X,Y,Z),faces,open,Map.copyOf(surfaces)));
        }
        return new Solid(parts,Map.copyOf(nodes),List.copyOf(links),List.copyOf(choices));
    }
}

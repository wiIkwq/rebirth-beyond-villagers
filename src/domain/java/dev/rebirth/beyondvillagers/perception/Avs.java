package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** FH on observed six-neighbour contacts. A group is a provisional surface, never an object ID. */
public final class Avs {
    private Avs() {}
    public static final Comparator<Cell> ORDER=Comparator.comparingInt(Cell::x).thenComparingInt(Cell::y).thenComparingInt(Cell::z);
    public static Cell next(Cell c,int i) {
        int d=i<3?1:-1;
        return switch(i%3) {
            case 0 -> new Cell(c.x()+d,c.y(),c.z());
            case 1 -> new Cell(c.x(),c.y()+d,c.z());
            default -> new Cell(c.x(),c.y(),c.z()+d);
        };
    }
    public record Fragment(Cell anchor,List<Cell> cells,double cohesion) {
        public Fragment { cells=List.copyOf(cells); }
    }
    public record Result(List<Fragment> parts, Map<Cell,Cell> membership) {
        public Result { parts=List.copyOf(parts); membership=Map.copyOf(membership); }
    }
    private record Edge(int a,int b,double distance) {}
    private static int root(int[] parent,int a) {
        while(parent[a]!=a) { parent[a]=parent[parent[a]]; a=parent[a]; }
        return a;
    }
    public static Result segment(List<Observation> samples) {
        var blocks=samples.stream().filter(o->o.occupied()==Truth.TRUE && o.surface()!=Surface.WATER)
                .sorted(Comparator.comparing(Observation::cell,ORDER)).toList();
        int n=blocks.size();
        int[] parent=new int[n],size=new int[n];
        double[] internal=new double[n];
        var index=new HashMap<Cell,Integer>();
        var edges=new ArrayList<Edge>();
        for(int i=0;i<n;i++) {
            index.put(blocks.get(i).cell(),i);
            parent[i]=i;
            size[i]=1;
        }
        for(int i=0;i<n;i++) for(int d=0;d<3;d++) {
            var a=blocks.get(i);
            var j=index.get(next(a.cell(),d));
            if(j==null) continue;
            var b=blocks.get(j);
            // C is voxel adjacency, G is visible axial continuation. No inference of hidden material.
            double g=index.containsKey(next(a.cell(),d+3)) || index.containsKey(next(b.cell(),d))?1:.5;
            boolean known=a.surface()!=Surface.UNSPECIFIED && b.surface()!=Surface.UNSPECIFIED;
            double score=(.2+.2*g+(known && a.surface()==b.surface()?.1:0))/(known?.5:.4);
            edges.add(new Edge(i,j,1-score));
        }
        edges.sort(Comparator.comparingDouble(Edge::distance));
        for(var edge:edges) {
            int a=root(parent,edge.a),b=root(parent,edge.b);
            if(a==b || edge.distance>Math.min(internal[a]+.21/size[a],internal[b]+.21/size[b])) continue;
            if(a>b) { int tmp=b;b=a;a=tmp; }
            parent[b]=a;
            size[a]+=size[b];
            internal[a]=edge.distance;
        }
        var groups=new LinkedHashMap<Integer,List<Cell>>();
        var membership=new HashMap<Cell,Cell>();
        for(int i=0;i<n;i++) {
            int group=root(parent,i);
            groups.computeIfAbsent(group,k->new ArrayList<>()).add(blocks.get(i).cell());
            membership.put(blocks.get(i).cell(),blocks.get(group).cell());
        }
        var parts=new ArrayList<Fragment>();
        groups.forEach((i,c)->parts.add(new Fragment(c.get(0),c,1-internal[i])));
        return new Result(parts,membership);
    }

    /** Re-segment the full connected dependency closure in the union of both masks.
     * Changes to empty volume still invalidate all cross-links and clearance distances. */
    public static Result patch(List<Observation> before,Result prior,List<Observation> after) {
        var union=new HashSet<Cell>();
        var dirty=new HashSet<Cell>();
        var previous=new HashMap<Cell,Surface>();
        for(var o:before) if(o.occupied()==Truth.TRUE) previous.put(o.cell(),o.surface());
        union.addAll(previous.keySet());
        for(var o:after) if(o.occupied()==Truth.TRUE) {
            union.add(o.cell());
            if(previous.remove(o.cell())!=o.surface()) dirty.add(o.cell());
        }
        dirty.addAll(previous.keySet());
        if(dirty.isEmpty()) return prior;
        var queue=new ArrayDeque<>(dirty);
        while(!queue.isEmpty()) {
            if(dirty.size()*2>union.size()) return segment(after);
            var c=queue.remove();
            for(int d=0;d<6;d++) {
                var p=next(c,d);
                if(union.contains(p) && dirty.add(p)) queue.add(p);
            }
        }
        var local=segment(after.stream().filter(o->dirty.contains(o.cell())).toList());
        var parts=new ArrayList<>(local.parts());
        var membership=new HashMap<>(local.membership());
        for(var f:prior.parts()) if(!dirty.contains(f.anchor())) {
            parts.add(f);
            for(var c:f.cells()) membership.put(c,f.anchor());
        }
        parts.sort(Comparator.comparing(Fragment::anchor,ORDER));
        return new Result(parts,membership);
    }
}

package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

public record VoidGraph(Map<Cell,Cell> regions,Map<Cell,Integer> clearance,List<Region> nodes,List<Edge> portals) {
    public record Region(Cell anchor,List<Cell> volume,boolean interior,int unknownFaces,double light) {}
    public record Edge(Cell from,Cell to) {}
    public static VoidGraph build(List<Observation> samples) {
        var free=new LinkedHashMap<Cell,Observation>();
        var known=new HashSet<Cell>();
        for(var o:samples) {
            if(o.occupied()!=Truth.UNKNOWN) known.add(o.cell());
            if(o.occupied()==Truth.FALSE) free.put(o.cell(),o);
        }
        // Manhattan distance to either an obstacle or the visibility frontier.
        var queue=new ArrayDeque<Cell>();
        var dist=new HashMap<Cell,Integer>();
        var order=free.keySet().stream().sorted(Avs.ORDER).toList();
        for(var c:order) for(int i=0;i<6;i++) if(!free.containsKey(Avs.next(c,i))) {
            queue.add(c); dist.put(c,1); break;
        }
        while(!queue.isEmpty()) {
            var c=queue.remove();
            for(int i=0;i<6;i++) {
                var n=Avs.next(c,i);
                if(free.containsKey(n) && dist.putIfAbsent(n,dist.get(c)+1)==null) queue.add(n);
            }
        }
        var regions=new HashMap<Cell,Cell>();
        var nodes=new ArrayList<Region>();
        var edges=new LinkedHashSet<Edge>();
        for(var a:order) {
            if(regions.containsKey(a)) continue;
            boolean inside=dist.get(a)>1;
            int unknown=0,lit=0,light=0;
            var cells=new ArrayList<Cell>();
            queue.add(a);
            regions.put(a,a);
            while(!queue.isEmpty()) {
                var c=queue.remove();
                cells.add(c);
                if(free.get(c).light()>=0) { lit++; light+=free.get(c).light(); }
                for(int i=0;i<6;i++) {
                    var n=Avs.next(c,i);
                    if(!known.contains(n)) unknown++;
                    if(!free.containsKey(n)) continue;
                    if((dist.get(n)>1)==inside) {
                        if(regions.putIfAbsent(n,a)==null) queue.add(n);
                    } else if(regions.containsKey(n)) edges.add(new Edge(regions.get(n),a));
                }
            }
            nodes.add(new Region(a,List.copyOf(cells),inside,unknown,lit==0?-1:light/(double)lit));
        }
        return new VoidGraph(Map.copyOf(regions),Map.copyOf(dist),List.copyOf(nodes),List.copyOf(edges));
    }
}

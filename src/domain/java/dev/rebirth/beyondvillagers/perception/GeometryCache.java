package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** Confined to the logical server. Only geometry depends on this canonical input. */
public final class GeometryCache {
    public record Geometry(Spatial space,Map<Cell,Fingerprint> prints) {}
    public record Key(List<Observation> cells) {
        public Key {
            cells=cells.stream().sorted(Comparator.comparing(Observation::cell,Avs.ORDER)).toList();
        }
    }
    private final Map<Key,Geometry> cache=new LinkedHashMap<>(32,.75f,true);
    private final int budget;
    private int weight;
    private long hits,misses;
    public GeometryCache(int budget) {
        if(budget<1) throw new IllegalArgumentException();
        this.budget=budget;
    }
    public Geometry get(Key k) {
        var g=cache.get(k);
        if(g!=null) hits++; else misses++;
        return g;
    }
    public void put(Key k,Geometry g) {
        int cost=k.cells.size()+1;
        if(cost>budget || cache.containsKey(k)) return;
        while(weight+cost>budget || cache.size()>=128) {
            var old=cache.keySet().iterator().next();
            weight-=old.cells.size()+1;
            cache.remove(old);
        }
        cache.put(k,g);
        weight+=cost;
    }
    public long hits() { return hits; }
    public long misses() { return misses; }
    public int weight() { return weight; }
    public void clear() { weight=0; hits=misses=0; cache.clear(); }
}

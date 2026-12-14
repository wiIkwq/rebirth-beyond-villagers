package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import java.util.*;

/** One owner's L1 index. Overlap is evidence, never an authoritative object identity. */
public final class Structures {
    public enum SpatialLevel { VOXEL, STRUCTURE }
    public record ObjectId(long local) {}
    public record Record(ObjectId id,long version,long lastObserved,Cell anchor,
                         Fingerprint fingerprint,double identityConfidence,List<ObjectId> origins) {
        public SpatialLevel level() { return SpatialLevel.STRUCTURE; }
    }
    private long serial,evictions;
    private final LinkedHashMap<ObjectId,Record> index=new LinkedHashMap<>();
    private Map<Cell,ObjectId> membership=Map.of();
    public long evictions() { return evictions; }
    public Collection<Record> records() { return Collections.unmodifiableCollection(index.values()); }
    public void update(AgentView view,GeometryCache.Geometry geometry) {
        var parts=geometry.space().solid().fragments().parts();
        var predecessors=new HashMap<Cell,Set<ObjectId>>();
        var degree=new HashMap<ObjectId,Integer>();
        for(var part:parts) {
            var candidates=new LinkedHashSet<ObjectId>();
            for(var c:part.cells()) {
                var old=membership.get(c);
                if(old!=null && index.containsKey(old)) candidates.add(old);
            }
            predecessors.put(part.anchor(),candidates);
            for(var id:candidates) degree.merge(id,1,Integer::sum);
        }
        var next=new HashMap<Cell,ObjectId>();
        long tick=view.observedAt().value();
        var additions=new ArrayList<Record>();
        for(var part:parts) {
            if(additions.size()==128) break;
            var candidates=predecessors.get(part.anchor());
            var print=geometry.prints().get(part.anchor());
            var old=candidates.size()==1?index.get(candidates.iterator().next()):null;
            boolean same=old!=null && degree.get(old.id)==1 && tick-old.lastObserved<=40
                    && Tracks.distance(old.anchor,part.anchor())<=1 && old.fingerprint.overlap(print)>=.7
                    && old.fingerprint.material().keySet().equals(print.material().keySet());
            var id=same?old.id:new ObjectId(++serial);
            var rec=new Record(id,same?old.version+1:1,tick,part.anchor(),print,
                    same?.8:.25,same?old.origins:candidates.stream().limit(8).toList());
            additions.add(rec);
            for(var cell:part.cells()) next.put(cell,id);
        }
        for(var rec:additions) {
            index.remove(rec.id);
            index.put(rec.id,rec);
            if(index.size()>128) { index.remove(index.keySet().iterator().next()); evictions++; }
        }
        membership=Map.copyOf(next);
    }
}

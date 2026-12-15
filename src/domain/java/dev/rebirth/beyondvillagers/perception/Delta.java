package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** One session/space. Last-seen records never enter the current free/solid graphs. */
public final class Delta {
    public enum Kind { ADDED, REMOVED, MODIFIED, LOST, RETURNED }
    public record Past(Observation observation,long lastSeen,long version,Pose pose,Detail.SensorDetail detail) {
        public Structures.SpatialLevel level() { return Structures.SpatialLevel.VOXEL; }
        public long age(long now) { return now-lastSeen; }
    }
    private Pose origin;
    private Map<Cell,Detail.SensorDetail> levels=Map.of();
    private long evictions;
    public long evictions() { return evictions; }
    public void provenance(Pose eye,Map<Cell,Detail.SensorDetail> detail) {
        // Keep previous high-detail evidence dated separately from current occupancy.
        for(var entry:detail.entrySet()) {
            var cell=entry.getKey();
            var old=history.get(cell);
            if(old!=null && entry.getValue().ordinal()>=old.detail().ordinal()) history.remove(cell);
        }
        trim();
        origin=eye;
        levels=Map.copyOf(detail);
    }
    public record Change(long revision, Map<Cell,Kind> dirty, boolean silhouettesChanged) {}
    private final LinkedHashMap<Cell,Past> history=new LinkedHashMap<>();
    private Map<Cell,Observation> current=Map.of();
    private List<Sighting> visible=List.of();
    private long tick=-1,version;

    private void trim() {
        while(history.size()>768) { history.remove(history.keySet().iterator().next()); evictions++; }
    }
    /** Move facts out of live occupancy. Never seed visibility or a new pose. */
    public void retireInto(Map<Cell,Past> archive) {
        archive.putAll(history);
        for(var o:current.values())
            archive.put(o.cell(),new Past(o,tick,version,origin,levels.getOrDefault(o.cell(),Detail.SensorDetail.COARSE)));
        while(archive.size()>768) archive.remove(archive.keySet().iterator().next());
    }
    public Map<Cell,Past> past() { return Collections.unmodifiableMap(history); }
    public Change update(long at,List<Observation> samples,List<Sighting> sightings) {
        if(at<=tick) throw new IllegalArgumentException("late observation");
        var now=new LinkedHashMap<Cell,Observation>();
        var dirty=new LinkedHashMap<Cell,Kind>();
        for(var o:samples) {
            if(o.occupied()==Truth.UNKNOWN) continue;
            var c=o.cell();
            now.put(c,o);
            var before=current.get(c);
            if(before==null) dirty.put(c,history.remove(c)==null?Kind.ADDED:Kind.RETURNED);
            else if(before.equals(o) && levels.get(c)==Detail.SensorDetail.FOCUSED)
                history.put(c,new Past(before,tick,version,origin,Detail.SensorDetail.FOCUSED));
            else if(!before.equals(o)) {
                history.remove(c);
                dirty.put(c,before.occupied()==Truth.TRUE && o.occupied()==Truth.FALSE?
                    Kind.REMOVED:before.occupied()==Truth.FALSE && o.occupied()==Truth.TRUE?Kind.ADDED:Kind.MODIFIED);
            }
        }
        for(var o:current.values()) if(!now.containsKey(o.cell())) {
            history.putIfAbsent(o.cell(),new Past(o,tick,version,origin,levels.getOrDefault(o.cell(),Detail.SensorDetail.COARSE)));
            dirty.put(o.cell(),Kind.LOST);
        }
        trim();
        var changed=!visible.equals(sightings);
        if(changed || !dirty.isEmpty()) version++;
        visible=List.copyOf(sightings);
        current=now;
        tick=at;
        return new Change(version,Map.copyOf(dirty),changed);
    }
}

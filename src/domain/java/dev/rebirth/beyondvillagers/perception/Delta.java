package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** One session/space. Last-seen records never enter the current free/solid graphs. */
public final class Delta {
    public enum Kind { ADDED, REMOVED, MODIFIED, LOST, RETURNED }
    public record Past(Observation observation,long lastSeen,long version,Pose pose,int detail) {
        public long age(long now) { return now-lastSeen; }
    }
    private Pose origin;
    private Map<Cell,Integer> levels=Map.of();
    private long evictions;
    public long evictions() { return evictions; }
    public void provenance(Pose eye,Map<Cell,Integer> detail) {
        origin=eye;
        levels=Map.copyOf(detail);
    }
    public record Change(long revision, Map<Cell,Kind> dirty, boolean silhouettesChanged) {}
    private final LinkedHashMap<Cell,Past> history=new LinkedHashMap<>();
    private Map<Cell,Observation> current=Map.of();
    private List<Sighting> visible=List.of();
    private long tick=-1,version;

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
            else if(!before.equals(o)) dirty.put(c,before.occupied()==Truth.TRUE && o.occupied()==Truth.FALSE?
                    Kind.REMOVED:before.occupied()==Truth.FALSE && o.occupied()==Truth.TRUE?Kind.ADDED:Kind.MODIFIED);
        }
        for(var o:current.values()) if(!now.containsKey(o.cell())) {
            history.put(o.cell(),new Past(o,tick,version,origin,levels.getOrDefault(o.cell(),0)));
            dirty.put(o.cell(),Kind.LOST);
        }
        while(history.size()>768) { history.remove(history.keySet().iterator().next()); evictions++; }
        var changed=!visible.equals(sightings);
        if(changed || !dirty.isEmpty()) version++;
        visible=List.copyOf(sightings);
        current=now;
        tick=at;
        return new Change(version,Map.copyOf(dirty),changed);
    }
}

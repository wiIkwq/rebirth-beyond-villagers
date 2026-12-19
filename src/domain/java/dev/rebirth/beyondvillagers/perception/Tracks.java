package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import java.util.*;

/** Local associations, valid only in this session. No world identifiers or authoritative velocity. */
public final class Tracks {
    public record Track(long id,Sighting last,long tick,Cell displacement,long interval,boolean tentative) {
        public boolean moved() { return interval>0 && !displacement.equals(ZERO); }
        public double uncertainty(long now) { return Math.min(1,(tentative?.65:.25)+.05*(now-tick)); }
    }
    private static final Cell ZERO=new Cell(0,0,0);
    private List<Track> recent=List.of();
    private long serial,lastFrame=-1;
    public List<Track> recent() { return recent; }
    static int distance(Cell p,Cell q) {
        return Math.abs(p.x()-q.x())+Math.abs(p.y()-q.y())+Math.abs(p.z()-q.z());
    }
    public void observe(List<Sighting> visible,long now) {
        var old=recent;
        var next=new ArrayList<Track>();
        var matches=new ArrayList<Track>();
        var used=new HashSet<Long>();
        var ambiguous=new HashSet<Long>();
        for(var s:visible) {
            Track best=null;
            int score=3;
            for(var t:old) {
                if(now-t.tick>5 || t.last.kind()!=s.kind() || t.last.heightBand()!=s.heightBand()) continue;
                int d=distance(s.cell(),t.last.cell());
                if(d<score) { best=t; score=d; }
                else if(d==score) best=null;
            }
            matches.add(best);
            if(best!=null && !used.add(best.id)) ambiguous.add(best.id);
        }
        for(int i=0;i<visible.size() && i<32;i++) {
            var s=visible.get(i);
            var t=matches.get(i);
            if(t==null || t.tick!=lastFrame || ambiguous.contains(t.id)) next.add(new Track(++serial,s,now,ZERO,0,true));
            else {
                var c=s.cell(); var b=t.last.cell();
                var diff=new Cell(c.x()-b.x(),c.y()-b.y(),c.z()-b.z());
                next.add(new Track(t.id,s,now,diff,now-t.tick,now-t.tick>2));
            }
        }
        for(var t:old) if(next.size()<48 && now-t.tick<=20 && !used.contains(t.id)) next.add(t);
        lastFrame=now;
        recent=List.copyOf(next);
    }
}

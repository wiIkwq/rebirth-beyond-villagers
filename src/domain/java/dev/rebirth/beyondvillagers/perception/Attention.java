package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

/** One visible focus. Goals, danger recognition and character are not available at this phase. */
public final class Attention {
    public record Focus(Cell cell,double score,String reason) {}
    private Cell last;
    private int repeats;

    /** An observed moving silhouette nearby can preempt one structural focus. */
    public Optional<Focus> urgent(List<Tracks.Track> tracks,long tick,Pose pose) {
        var at=new Cell((int)Math.floor(pose.eyeX()),(int)Math.floor(pose.eyeY()),(int)Math.floor(pose.eyeZ()));
        return tracks.stream().filter(t->t.tick()==tick && t.moved())
                .map(t->t.last().cell()).filter(p->Tracks.distance(at,p)<=5)
                .min(Comparator.<Cell>comparingInt(p->Tracks.distance(at,p)).thenComparing(Avs.ORDER))
                .map(c->new Focus(c,1,"motion"));
    }

    public Optional<Focus> choose(List<Observation> samples,Delta.Change change,
                        List<Possibility> options,List<Echo> sounds,Pose pose) {
        Set<Cell> supports=new HashSet<>();
        options.forEach(p->supports.add(p.support()));
        var echo=sounds.isEmpty()?null:sounds.get(sounds.size()-1);
        Focus best=null;
        for(var o:samples) {
            if(o.occupied()!=Truth.TRUE) continue;
            var p=o.cell();
            boolean fresh=change.dirty().containsKey(p);
            boolean gap=o.surface()==Surface.PARTIAL;
            boolean opportunity=supports.contains(p);
            double angle=Math.atan2(p.z()+.5-pose.eyeZ(),p.x()+.5-pose.eyeX());
            boolean audible=echo!=null && Math.floorMod((int)Math.round(angle*4/Math.PI),8)==echo.sector();
            double score=.1+(fresh?.3:0)+(gap?.2:0)+(opportunity?.1:0)+(audible?.25:0);
            if(p.equals(last)) score+=repeats<3?.05:-.08;
            if(best==null || score>best.score || score==best.score && Avs.ORDER.compare(p,best.cell)<0)
                best=new Focus(p,score,audible?"sound":gap?"shape":fresh?"change":opportunity?"space":"surface");
        }
        Cell next=best==null?null:best.cell;
        repeats=next!=null && next.equals(last)?Math.min(4,repeats+1):1;
        last=next;
        return Optional.ofNullable(best);
    }
}

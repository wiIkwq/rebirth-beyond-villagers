package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

public final class Detail {
    public enum SensorDetail { COARSE, MEDIUM, NEAR, FOCUSED }
    private static final SensorDetail[] DETAIL=SensorDetail.values();
    private Map<Cell,SensorDetail> levels=Map.of();

    public Map<Cell,SensorDetail> update(Pose eye,List<Observation> samples,Optional<Attention.Focus> focus) {
        var next=new LinkedHashMap<Cell,SensorDetail>();
        for(var o:samples) if(o.occupied()==Truth.TRUE) {
            var c=o.cell();
            double x=c.x()+.5-eye.eyeX(),y=c.y()+.5-eye.eyeY(),z=c.z()+.5-eye.eyeZ();
            double d=Math.sqrt(x*x+y*y+z*z);
            int prev=levels.containsKey(c)?levels.get(c).ordinal():-1;
            double close=prev<0?5:prev>=2?5.5:4.5;
            double mid=prev<0?10:prev>=1?10.5:9.5;
            int value=d<=close?2:d<=mid?1:0;
            if(o.surface()==Surface.PARTIAL || prev<0) value=Math.min(2,value+1);
            if(focus.isPresent() && focus.get().cell().equals(c)) value=3;
            next.put(c,DETAIL[value]);
        }
        levels=Map.copyOf(next);
        return levels;
    }

    /** Extra refinement goes to the focus. Ordinary sphere directions remain in the base budget. */
    public List<Observation> refine(List<Observation> seen) {
        var targets=new ArrayList<Observation>();
        for(var o:seen) {
            int level=levels.getOrDefault(o.cell(),SensorDetail.COARSE).ordinal();
            if(level>0) targets.add(o);
            if(level==3) for(int i=0;i<4;i++) targets.add(o);
        }
        return targets;
    }
}

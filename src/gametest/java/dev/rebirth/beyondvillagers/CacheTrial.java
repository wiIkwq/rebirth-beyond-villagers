package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;

/** Replay only the visible input. Rotate order and compare full output, including AHF. */
final class CacheTrial {
    private static final GeometryCache full=new GeometryCache(32768);
    private record SurfaceKey(int algorithm,List<Observation> cells) {}
    private static final Map<SurfaceKey,Avs.Result> fragments=new LinkedHashMap<>(32,.75f,true);
    private static List<Observation> previous=List.of();
    private static Avs.Result prior=Avs.segment(previous);
    private static int weight;

    static void measure(List<Observation> input,int r,int n,int phase) {
        GeometryCache.Geometry reference=null;
        for(int index=0;index<4;index++) {
            int mode=(phase+index)%4;
            long start=System.nanoTime(),keyEnd=start,lookupEnd=start;
            GeometryCache.Geometry value=null;
            GeometryCache.Key key=null;
            SurfaceKey local=null;
            Avs.Result parts=null;
            if(mode==1) {
                key=new GeometryCache.Key(input);
                keyEnd=System.nanoTime();
                value=full.get(key);
                lookupEnd=System.nanoTime();
            }
            if(mode==2) {
                local=new SurfaceKey(1,input.stream().filter(o->o.occupied()==Truth.TRUE)
                        .sorted(Comparator.comparing(Observation::cell,Avs.ORDER)).toList());
                keyEnd=System.nanoTime();
                parts=fragments.get(local);
                lookupEnd=System.nanoTime();
            }
            boolean hit=value!=null || parts!=null;
            long insert=0;
            if(value==null) {
                if(parts==null) parts=mode==3?Avs.patch(previous,prior,input):Avs.segment(input);
                if(mode==2 && !hit) {
                    long mark=System.nanoTime();
                    fragments.put(local,parts);
                    weight+=local.cells.size();
                    if(fragments.size()>128) {
                        var oldest=fragments.keySet().iterator().next();
                        fragments.remove(oldest);
                        weight-=oldest.cells.size();
                    }
                    insert+=System.nanoTime()-mark;
                }
                var graph=Spatial.join(Solid.build(parts,input),VoidGraph.build(input));
                value=new GeometryCache.Geometry(graph,Fingerprint.build(graph));
                if(mode==1) {
                    long mark=System.nanoTime();
                    full.put(key,value);
                    insert+=System.nanoTime()-mark;
                }
            }
            long elapsed=System.nanoTime()-start;
            if(mode==0) reference=value;
            results[mode]=value;
            System.out.printf("CACHE,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",r,n,phase,mode,
                    hit?1:0,keyEnd-start,lookupEnd-keyEnd,insert,elapsed,mode==1?full.weight():mode==2?weight:0);
        }
        for(var result:results) Lab.require(reference.equals(result),"replay diverged");
        previous=input;
        prior=reference.space().solid().fragments();
    }
    private static final GeometryCache.Geometry[] results=new GeometryCache.Geometry[4];
}

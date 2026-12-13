package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;

/** Session-local perception on the logical server. No decisions or physical actions. */
final class Perception {
    static final int RADIUS=5, RAYS=512;
    static final String[] STAGES={"voxel","hearing","self","avs","solid","void","unified","ahf",
            "semantic","possibility","delta","attention","lod","cache"};
    static final GeometryCache cache=new GeometryCache(32768);
    private static final List<List<Directions.Ray>> spheres=java.util.stream.IntStream.range(0,16)
            .mapToObj(i->Directions.sphere(RAYS,i*.11)).toList();
    final Delta delta=new Delta();
    final Detail detail=new Detail();
    final Attention attention=new Attention();
    final Semantics semantics=new Semantics();
    record Frame(VoxelSensor.Scan scan,Self self,List<Echo> echoes,GeometryCache.Geometry geometry,
                 Map<Cell,List<Semantics.Hypothesis>> meanings,List<Possibility> options,
                 Delta.Change change,Optional<Attention.Focus> focus,Map<Cell,Integer> levels) {}
    Frame frame;
    final long[] ns=new long[14];
    long total,cycles,due,age;
    boolean reused;
    private long mark;
    private void lap(int index) {
        long end=System.nanoTime();
        ns[index]+=end-mark;
        mark=end;
    }

    void update(Residents a,long tick,boolean trace) {
        Arrays.fill(ns,0);
        long start=mark=System.nanoTime();
        var self=SelfSensor.read(a.body);
        lap(2);
        var echoes=a.hearing.since(tick);
        lap(1);
        int phase=(int)(cycles%16);
        var rays=spheres.get(phase);
        if(frame!=null) rays=Directions.refine(rays,self.pose(),detail.refine(frame.scan.view().samples()),phase);
        var scan=VoxelSensor.scan(a.body,a.id,rays,RADIUS,8192,trace);
        var view=scan.view();
        var samples=view.samples();
        lap(0);
        var change=delta.update(tick,samples,view.sightings());
        lap(10);
        GeometryCache.Geometry geometry;
        reused=frame!=null && change.dirty().isEmpty();
        if(reused) geometry=frame.geometry;
        else {
            var key=new GeometryCache.Key(samples);
            geometry=cache.get(key);
            lap(13);
            if(geometry==null) {
                var avs=Avs.segment(key.cells());
                lap(3);
                var solids=Solid.build(avs,key.cells());
                lap(4);
                var free=VoidGraph.build(key.cells());
                lap(5);
                var graph=Spatial.join(solids,free);
                lap(6);
                geometry=new GeometryCache.Geometry(graph,Fingerprint.build(graph));
                lap(7);
                cache.put(key,geometry);
            }
        }
        lap(13);
        var meanings=semantics.infer(geometry.prints());
        lap(8);
        var options=Possibility.find(geometry.space(),self.width(),self.height());
        lap(9);
        var focus=attention.choose(samples,change,options,echoes,view.pose());
        lap(11);
        var levels=detail.update(view.pose(),samples,focus);
        lap(12);
        age=frame==null?0:tick-frame.self.tick().value();
        frame=new Frame(scan,self,echoes,geometry,meanings,options,change,focus,levels);
        total=System.nanoTime()-start;
        cycles++;
        due=tick+(Math.hypot(self.vx(),self.vz())>.025?5:20);
    }
}

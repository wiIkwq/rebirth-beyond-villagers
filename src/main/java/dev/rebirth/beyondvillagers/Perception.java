package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.ObservedMotion;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import dev.rebirth.beyondvillagers.foundation.ObservationJobs.*;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;

/** Fast observations and structural frames have independent pose, coverage and timestamp. */
final class Perception {
    static final String[] STAGES={"voxel","hearing","self","avs","solid","void","unified","ahf",
            "semantic","possibility","delta","attention","lod","admit"};
    private static final List<Directions.Ray> NEAR=List.of(new Directions.Ray(1,0,0),new Directions.Ray(-1,0,0),
            new Directions.Ray(0,0,1),new Directions.Ray(0,0,-1),new Directions.Ray(0,1,0),new Directions.Ray(0,-1,0));
    private static final Map<Integer,List<List<Directions.Ray>>> spheres=new HashMap<>();
    final Delta delta=new Delta();
    final Detail detail=new Detail();
    final Attention attention=new Attention();
    final Structures structures=new Structures();
    final Tracks tracks=new Tracks();
    final ObservedMotion.Watch watch=new ObservedMotion.Watch();
    record Frame(VoxelSensor.Scan scan,Self self,List<Echo> echoes,GeometryCache.Geometry geometry,
                 Map<Cell,List<Semantics.Hypothesis>> meanings,List<Possibility> options,
                 Delta.Change change,Optional<Attention.Focus> focus,Map<Cell,Detail.SensorDetail> levels,
                 int radius,int passive,long revision) {}
    private record Capture(VoxelSensor.Scan scan,Self self,List<Echo> echoes,Job<SpatialWork> job,int passive) {}
    private Capture pending;
    Frame frame;
    AgentView critical;
    Self physical;
    Optional<Attention.Focus> urgent=Optional.empty();
    List<Echo> sounds=List.of();
    long generation,criticalAt=-1,published=-1,total,cycles,due,age,workerNs,criticalGap;
    int rejected,stale;
    private int samplePhase;
    final long[] ns=new long[14];
    void abandon() { pending=null; }
    boolean busy() { return pending!=null; }

    Attention.Focus inspection;
    AgentView inspected;
    boolean inspect(Residents a,Cell cell) {
        var eye=a.body.getEyePosition();
        var ray=new Directions.Ray(cell.x()+.5-eye.x,cell.y()+.5-eye.y,cell.z()+.5-eye.z);
        inspection=new Attention.Focus(cell,1,"frontier");
        inspected=VoxelSensor.scan(a.body,a.id,List.of(ray),6,32,false,false).view();
        due=inspected.observedAt().value();
        return inspected.occupied(cell)!=Rcm.Truth.UNKNOWN;
    }
    Cell interlocutor(Residents a) {
        // One fresh, local optical sample on information need, independent of structural jobs.
        var scan=VoxelSensor.scan(a.body,a.id,NEAR,4,256,false,true);
        var view=scan.view();
        if(scan.truncated() || view.sightings().size()>=32) return null;
        long now=view.observedAt().value();
        var addresses=new Tracks();
        addresses.observe(view.sightings(),now);
        return attention.study(addresses.recent(),now,view.pose()).map(t->t.last().cell()).orElse(null);
    }
    void fast(Residents a,long tick,int radius) {
        long sampleStart=System.nanoTime();
        physical=SelfSensor.read(a.body);
        long sensed=System.nanoTime();
        ns[2]=sensed-sampleStart;
        sounds=a.hearing.since(tick);
        ns[1]=System.nanoTime()-sensed;
        var scan=VoxelSensor.scan(a.body,a.id,NEAR,radius,256,false,true,samplePhase++);
        var previous=critical;
        critical=scan.view();
        if(pending!=null && previous!=null
                && !previous.samples().equals(critical.samples())) {
            // A new observation can contradict a worker input even before the next large scan.
            for(var o:critical.samples()) {
                var fact=pending.scan.view().occupied(o.cell());
                if(fact!=Rcm.Truth.UNKNOWN && fact!=o.occupied()) {
                    Residents.jobs.cancel(a.id);
                    stale++;
                    abandon();
                    due=tick;
                    break;
                }
            }
        }
        tracks.observe(critical.sightings(),tick);
        criticalGap=criticalAt<0?0:tick-criticalAt;
        criticalAt=tick;
        urgent=attention.urgent(tracks.recent(),tick,physical.pose());
        if(a.experience.observation()==Experience.Mode.ON) {
            long start=System.nanoTime();
            study(a,tick,scan.truncated() || physical.asleep() || critical.sightings().size()>=32);
            a.experience.studyNs+=System.nanoTime()-start;
            a.experience.frames++;
        } else watch.reset();
        if(physical.asleep()) return;
        if(tracks.recent().stream().anyMatch(t->t.tick()==tick && t.moved())) due=Math.min(due,tick+2);
        if(frame!=null && moved(physical.pose(),frame.self.pose(),.15)) due=Math.min(due,frame.self.tick().value()+5);
    }

    private void study(Residents a,long tick,boolean incomplete) {
        var focus=attention.study(tracks.recent(),tick,critical.pose());
        if(incomplete || focus.isEmpty()) { watch.frame(tick,0,null); return; }
        var t=focus.get();
        var c=t.last().cell();
        var eye=critical.pose();
        // A silhouette alone cannot establish the substrate. Spend at most one local ray.
        var ray=new Directions.Ray(c.x()+.5-eye.eyeX(),c.y()-.03-eye.eyeY(),c.z()+.5-eye.eyeZ());
        var floor=VoxelSensor.scan(a.body,a.id,List.of(ray),6,32,false,false);
        var below=new Cell(c.x(),c.y()-1,c.z());
        boolean visible=!floor.truncated() && floor.view().samples().stream()
                .anyMatch(o->o.cell().equals(below) && o.surface()==Surface.OPAQUE);
        watch.frame(tick,t.id(),visible?c:null).ifPresent(e->a.experience.observe(a.id,e,tick));
    }

    static boolean moved(Pose p,Pose q,double distance) {
        double x=p.eyeX()-q.eyeX(),y=p.eyeY()-q.eyeY(),z=p.eyeZ()-q.eyeZ();
        return x*x+y*y+z*z>distance*distance;
    }
    boolean submit(Residents a,long tick,TickBudget.Limits limit,ObservationJobs jobs) {
        long start=System.nanoTime();
        var self=SelfSensor.read(a.body);
        if(self.asleep()) { due=tick+1; return false; }
        int phase=(int)(cycles%16);
        var rays=spheres.computeIfAbsent(limit.rays(),n->java.util.stream.IntStream.range(0,16)
                .mapToObj(i->Directions.sphere(n,i*.11)).toList()).get(phase);
        var plan=frame==null?new Directions.Plan(rays,rays.size(),0,0,0):
                Directions.adaptive(rays,self.pose(),frame.scan.view().samples(),frame.change,
                        (criticalAt==tick?urgent:Optional.<Attention.Focus>empty())
                                .or(()->Optional.ofNullable(inspection)).or(()->frame.focus).map(Attention.Focus::cell).orElse(null),phase,limit.pressure()>0);
        var scan=VoxelSensor.scan(a.body,a.id,plan.rays(),limit.radius(),8192,Observer.tracing(a),false);
        var view=scan.view();
        var scope=new Scope(limit.radius(),rays.size(),1,false);
        var request=new Request(view,generation,scope,Priority.P2,4096,new SimulationTick(tick+10));
        long collected=System.nanoTime();
        var job=jobs.offer(request,view.samples().size(),SpatialWork::compute);
        if(job==null) { rejected++; return false; }
        inspection=null;
        pending=new Capture(scan,self,a.hearing.since(tick),job,plan.passive());
        ns[0]=collected-start;
        ns[13]=System.nanoTime()-collected;
        return true;
    }

    void poll(Residents a,SimulationTick now,ObservationJobs jobs) {
        if(pending==null) return;
        var input=pending;
        var view=input.scan.view();
        var req=input.job.request;
        // One structural observation in flight per owner. Critical snapshots are independent inputs.
        var current=new Request(view,generation,req.scope(),Priority.P2,4096,req.deadline());
        var answer=jobs.take(input.job,current,now);
        if(answer.isEmpty()) return;
        pending=null;
        var done=answer.get();
        if(done.state()!=Result.ACCEPTED || a.body.isSleeping() ||
                !a.body.level().dimension().location().toString().equals(view.space().dimension()) ||
                !a.id.equals(view.owner())) {
            if(done.state()==Result.FAILED) throw new IllegalStateException("Spatial computation failed");
            stale++;
            return;
        }
        long start=System.nanoTime();
        var work=done.value();
        workerNs=done.nanos();
        for(int i=0;i<6;i++) ns[3+i]=work.stageNs().get(i);
        long tick=view.observedAt().value();
        var change=delta.update(tick,view.samples(),view.sightings());
        structures.update(view,work.geometry());
        long stamp=System.nanoTime();
        ns[10]=stamp-start;
        var options=Possibility.find(work.geometry().space(),input.self.width(),input.self.height());
        long end=System.nanoTime();
        ns[9]=end-stamp;
        var focus=attention.choose(view.samples(),change,options,input.echoes,view.pose());
        stamp=System.nanoTime();
        ns[11]=stamp-end;
        var levels=detail.update(view.pose(),view.samples(),focus);
        delta.provenance(view.pose(),levels);
        ns[12]=System.nanoTime()-stamp;
        age=frame==null?0:tick-frame.self.tick().value();
        boolean moving=frame!=null && moved(frame.self.pose(),view.pose(),.15);
        frame=new Frame(input.scan,input.self,input.echoes,work.geometry(),work.meanings(),options,
                change,focus,levels,req.scope().radius(),input.passive,++cycles);
        total=ns[0]+ns[13]+System.nanoTime()-start;
        published=now.value();
        boolean refine=focus.isPresent() && focus.get().reason().equals("shape") && cycles%3!=0;
        due=tick+(refine?2:moving || Math.hypot(input.self.vx(),input.self.vz())>.025?5:20);
    }
}

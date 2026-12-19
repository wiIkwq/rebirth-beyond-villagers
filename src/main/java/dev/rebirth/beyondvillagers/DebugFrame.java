package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** Server -> operator only. No handles, hidden NBT, private IDs or world queries. */
public record DebugFrame(int entity,long tick,String dimension,Vec3 eye,List<Mark> marks,List<String> hud,UUID body,long serial) {
    public enum Layer { RAYS, BLOCKS, FREE, UNKNOWN, MEMORY, AVS, SOLID, VOID, UNIFIED, STRUCTURE, MEANING, FOCUS, LOD, COST }
    public record Mark(Layer layer,Vec3 a,Vec3 b,float size,int rgb) {}
    private static final int LIMIT=2400;
    public static final DebugFrame CLEAR=new DebugFrame(-1,0,"",Vec3.ZERO,List.of(),List.of(),new UUID(0,0),0);
    public static volatile DebugFrame received=CLEAR;
    private static long receivedAt,lastSerial;
    private static long sequence;
    static DebugFrame resetPacket() {
        return new DebugFrame(-1,0,"",Vec3.ZERO,List.of(),List.of(),CLEAR.body,++sequence);
    }
    static void receive(DebugFrame frame,long now) {
        if(frame.serial<=lastSerial) return;
        lastSerial=frame.serial;
        receivedAt=now;
        received=frame.entity<0?CLEAR:frame;
    }
    public static void disconnect() { received=CLEAR; receivedAt=lastSerial=0; }
    public static void expire(long now) {
        if(now-receivedAt>=2_000_000_000L) received=CLEAR;
    }
    public boolean matches(UUID uuid) { return entity>=0 && body.equals(uuid); }
    private static Vec3 center(Cell c) { return new Vec3(c.x()+.5,c.y()+.5,c.z()+.5); }
    private static int color(Cell a) { return (a.hashCode()*0x9e3779b9 & 0xbfbfbf)|0x404040; }

    private static class Plot {
        final List<Mark> marks=new ArrayList<>();
        final int[] counts=new int[Layer.values().length];
        boolean room(Layer layer) { return counts[layer.ordinal()]<LIMIT/counts.length; }
        void add(Mark mark) {
            if(room(mark.layer)) {
                counts[mark.layer.ordinal()]++;
                marks.add(mark);
            }
        }
        List<Mark> sample() { return List.copyOf(marks); }
        void box(Layer layer,Cell c,float size,int rgb) {
            if(!room(layer)) return;
            var p=center(c);
            add(new Mark(layer,p,p,size,rgb));
        }
        void line(Layer layer,Cell a,Cell b,int rgb) {
            if(room(layer)) add(new Mark(layer,center(a),center(b),0,rgb));
        }
    }

    static DebugFrame project(Residents resident) {
        var p=resident.perception;
        var f=p.frame;
        var view=f.scan().view();
        var pose=view.pose();
        var eye=new Vec3(pose.eyeX(),pose.eyeY(),pose.eyeZ());
        var plot=new Plot();
        var graph=f.geometry().space();
        var known=new HashSet<Cell>();
        for(var s:view.samples()) {
            var c=s.cell();
            known.add(c);
            if(s.occupied()==Truth.FALSE) plot.box(Layer.FREE,c,.14f,0x38e9ba);
            if(s.occupied()==Truth.TRUE) plot.box(Layer.BLOCKS,c,1.012f,0x44baff);
        }
        long now=WorldClock.of(resident.body.getServer()).tick().value();
        int current=0;
        for(var t:p.tracks.recent()) {
            var c=t.last().cell();
            if(center(c).distanceToSqr(eye)>900) continue;
            if(t.tick()==p.criticalAt && now-t.tick()<=1) {
                current++;
                plot.box(Layer.BLOCKS,c,.6f,0xff7870);
            } else plot.box(Layer.MEMORY,c,.47f,0xaa7af5);
        }
        if(now-p.criticalAt<=1) p.urgent.ifPresent(x->plot.box(Layer.FOCUS,x.cell(),.88f,0xff7139));
        var origin=new Cell((int)Math.floor(eye.x),(int)Math.floor(eye.y),(int)Math.floor(eye.z));
        int r=f.radius();
        unknown: for(int x=-r;x<=r;x++) for(int y=-r;y<=r;y++) for(int z=-r;z<=r;z++) {
            if(!plot.room(Layer.UNKNOWN)) break unknown;
            int dist=x*x+y*y+z*z;
            if(dist>r*r || (dist>25 && Math.floorMod(31*x+17*y+7*z,23)!=0)) continue;
            var c=new Cell(origin.x()+x,origin.y()+y,origin.z()+z);
            if(!known.contains(c)) plot.box(Layer.UNKNOWN,c,.09f,0x9c8eb6);
        }
        long oldest=0;
        for(var entry:p.delta.past().entrySet()) {
            var c=entry.getKey();
            long age=entry.getValue().age(now);
            oldest=Math.max(oldest,age);
            if(center(c).distanceToSqr(eye)<256) plot.box(Layer.MEMORY,c,.3f,age>40?0x805cab:0xd990ff);
        }
        f.change().dirty().forEach((c,kind)->{
            if(kind==dev.rebirth.beyondvillagers.perception.Delta.Kind.MODIFIED ||
                    kind==dev.rebirth.beyondvillagers.perception.Delta.Kind.REMOVED)
                plot.box(Layer.LOD,c,.45f,0xff9147);
        });
        for(var part:graph.solid().fragments().parts()) {
            var a=part.anchor();
            plot.box(Layer.SOLID,a,1.05f,0xffc34d);
            for(var c:part.cells()) plot.box(Layer.AVS,c,1.025f,color(a));
            if(part.cells().size()>1 && plot.room(Layer.STRUCTURE)) {
                var n=graph.solid().nodes().get(a);
                plot.add(new Mark(Layer.STRUCTURE,center(n.min()),center(n.max()),-1,0xffa761));
            }
        }
        for(var link:graph.solid().links()) plot.line(Layer.SOLID,link.from(),link.to(),0xffc34d);
        for(var region:graph.air().nodes()) plot.box(Layer.VOID,region.anchor(),.36f,0x2efcea);
        for(var edge:graph.air().portals()) plot.line(Layer.VOID,edge.from(),edge.to(),0x2efcea);
        for(var b:graph.links()) plot.line(Layer.UNIFIED,b.fragment(),b.region(),0xafaaff);
        for(var c:f.meanings().keySet()) plot.box(Layer.MEANING,c,1.045f,0xff85ab);
        f.focus().ifPresent(focus->plot.box(Layer.FOCUS,focus.cell(),1.07f,0xffe24c));
        f.levels().forEach((c,n)->plot.box(Layer.LOD,c,1.015f+n.ordinal()*.012f,new int[]{0x777777,0x5097ff,0x79ea98,0xffcd36}[n.ordinal()]));
        int index=0;
        for(var end:f.scan().ends()) if(plot.room(Layer.RAYS)) plot.add(new Mark(Layer.RAYS,eye,end,0,index++<f.passive()?0x4bb5dc:0xffaa48));
        var hud=new ArrayList<String>();
        hud.add("RPE   #"+resident.body.getId()+"  R "+r+"  v"+f.revision()+"  Возраст "+(now-view.observedAt().value())+"t  Δ "+f.change().dirty().size());
        hud.add("Лучи "+f.scan().raysStarted()+"   Ячейки "+known.size()+"   Силуэты "+current+"   Звуки "+p.sounds.size());
        hud.add("Solid "+graph.solid().nodes().size()+"   Void "+graph.air().nodes().size()+"   Links "+graph.links().size()+"   Опоры? "+f.options().size());
        hud.add("Сенсор "+(p.criticalAt<0?"—":(now-p.criticalAt)+"t")+"  Память "+p.delta.past().size()+" ≤"+oldest+"t  L1 "+p.structures.records().size());
        hud.add(f.focus().map(a->"Фокус   "+a.reason()+"   "+xyz(a.cell())+"   LOD "+f.levels().get(a.cell()).ordinal()).orElse("Фокус   —"));
        var labels=new ArrayList<String>();
        f.meanings().entrySet().stream().limit(3)
            .forEach(e->e.getValue().stream().limit(3).forEach(h->labels.add(xyz(e.getKey())+"   "+concept(h.concept())+" ? балл "+Math.round(h.support()*100))));
        hud.add("Ячейки с гипотезами   "+f.meanings().size());
        hud.addAll(labels.subList(0,Math.min(3,labels.size())));
        if(resident.travel!=null || resident.experience.experimental!=dev.rebirth.beyondvillagers.awake.Experience.Mode.OFF ||
                resident.mind!=null || resident.demand!=null ||
                resident.experience.communication!=dev.rebirth.beyondvillagers.awake.Experience.Mode.OFF ||
                resident.experience.observation()!=dev.rebirth.beyondvillagers.awake.Experience.Mode.OFF) {
            for(var line:Observer.diagnostics(resident)) hud.add("◆ "+line);
            var mind=resident.mind;
            if(mind!=null && mind.plan!=null) {
                var from=VoxelSensor.cell(resident.body.blockPosition());
                for(int i=mind.index;i<mind.plan.steps().size();i++) {
                    var next=mind.plan.steps().get(i).target();
                    plot.line(Layer.FOCUS,from,next,0x59ffe1);
                    plot.box(Layer.FOCUS,next,.35f,0x59ffe1);
                    from=next;
                }
            }
        }
        if(hud.size()>23) hud.subList(6,6+hud.size()-23).clear();
        hud.add("Pool "+Residents.jobs.size()+"  P2 "+Residents.served+"/"+Residents.limits.structural()+"  Ждут "+Residents.backlog+"  Gap "+p.age+"t");
        hud.add("Server "+p.total/1000+" us   Worker "+p.workerNs/1000+" us  L"+Residents.limits.pressure());
        for(int i=0;i<p.ns.length;i+=2) hud.add(Perception.STAGES[i]+" "+p.ns[i]/1000+"   "+Perception.STAGES[i+1]+" "+p.ns[i+1]/1000+" us");
        return new DebugFrame(resident.body.getId(),view.observedAt().value(),view.space().dimension(),eye,
                plot.sample(),List.copyOf(hud),resident.body.getUUID(),++sequence);
    }
    private static String concept(dev.rebirth.beyondvillagers.perception.Semantics.Concept c) {
        return switch(c) {
            case PLANE -> "плоскость";
            case VERTICAL_BOUNDARY -> "вертикальная граница";
            case OVERHANG -> "навес";
            case UPRIGHT -> "стойка";
        };
    }
    static String xyz(Cell c) { return c.x()+","+c.y()+","+c.z(); }

    public static void encode(DebugFrame f,FriendlyByteBuf out) {
        int offset=out.writerIndex();
        long start=Observer.profile?System.nanoTime():0;
        out.writeInt(f.entity).writeLong(f.tick);
        out.writeUtf(f.dimension,256);
        out.writeDouble(f.eye.x).writeDouble(f.eye.y).writeDouble(f.eye.z);
        out.writeVarInt(f.marks.size());
        for(var m:f.marks) {
            out.writeByte(m.layer.ordinal()).writeInt(m.rgb).writeFloat(m.size);
            offset(out,f.eye,m.a);
            if(m.size<=0) offset(out,f.eye,m.b);
        }
        out.writeVarInt(f.hud.size());
        for(var row:f.hud) out.writeUtf(row,256);
        out.writeUUID(f.body).writeLong(f.serial);
        if(Observer.profile) {
            Observer.bytes.add(out.writerIndex()-offset);
            Observer.encoding.add(System.nanoTime()-start);
        }
    }
    private static void offset(FriendlyByteBuf out,Vec3 origin,Vec3 point) {
        var d=point.subtract(origin);
        out.writeShort((int)Math.round(d.x*1024)).writeShort((int)Math.round(d.y*1024)).writeShort((int)Math.round(d.z*1024));
    }
    private static Vec3 point(FriendlyByteBuf in,Vec3 origin) {
        return origin.add(in.readShort()/1024.,in.readShort()/1024.,in.readShort()/1024.);
    }
    static DebugFrame decode(FriendlyByteBuf in) {
        try { return readFrame(in); }
        catch(IndexOutOfBoundsException | io.netty.handler.codec.DecoderException malformed) {
            throw new IllegalArgumentException("malformed frame",malformed);
        }
    }
    private static DebugFrame readFrame(FriendlyByteBuf in) {
        int id=in.readInt();
        long tick=in.readLong();
        String dim=in.readUtf(256);
        var eye=new Vec3(in.readDouble(),in.readDouble(),in.readDouble());
        if(!Double.isFinite(eye.x) || !Double.isFinite(eye.y) || !Double.isFinite(eye.z)
                || tick<0 || id < -1) throw new IllegalArgumentException("invalid frame header");
        var marks=new ArrayList<Mark>();
        int n=in.readVarInt();
        if(n<0 || n>LIMIT) throw new IllegalArgumentException("mark count");
        var layers=Layer.values();
        for(int i=0;i<n;i++) {
            int ordinal=in.readUnsignedByte();
            if(ordinal>=layers.length) throw new IllegalArgumentException("unknown layer");
            var layer=layers[ordinal];
            int rgb=in.readInt();
            float size=in.readFloat();
            if(!Float.isFinite(size) || (size<0 && size!=-1) || size>2)
                throw new IllegalArgumentException("invalid size");
            var a=point(in,eye);
            marks.add(new Mark(layer,a,size<=0?point(in,eye):a,size,rgb));
        }
        int count=in.readVarInt();
        if(count<0 || count>32) throw new IllegalArgumentException("line count");
        var hud=new ArrayList<String>();
        for(int i=0;i<count;i++) hud.add(in.readUtf(256));
        if(in.readableBytes()!=24) throw new IllegalArgumentException("frame trailer");
        var uuid=in.readUUID();
        long sequence=in.readLong();
        if(sequence<0 || id>=0 && sequence==0) throw new IllegalArgumentException("sequence");
        if(in.isReadable()) throw new IllegalArgumentException("trailing frame bytes");
        var decoded=new DebugFrame(id,tick,dim,eye,List.copyOf(marks),List.copyOf(hud),uuid,sequence);
        if(id==-1 && (tick!=0 || !dim.isEmpty() || !eye.equals(Vec3.ZERO) || n!=0 || count!=0 || !CLEAR.body.equals(uuid))) throw new IllegalArgumentException("invalid reset");
        if(id!=-1 && (count<15 || dim.isBlank())) throw new IllegalArgumentException("incomplete HUD");
        return decoded;
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** Server -> operator only. No handles, hidden NBT, private IDs or world queries. */
public record DebugFrame(int entity,long tick,String dimension,Vec3 eye,List<Mark> marks,List<String> hud) {
    public enum Layer { RAYS, BLOCKS, FREE, UNKNOWN, MEMORY, AVS, SOLID, VOID, UNIFIED, STRUCTURE, MEANING, FOCUS, LOD, COST }
    public record Mark(Layer layer,Vec3 a,Vec3 b,float size,int rgb) {}
    private static final int LIMIT=4608;
    public static final DebugFrame CLEAR=new DebugFrame(-1,0,"",Vec3.ZERO,List.of(),List.of());
    public static volatile DebugFrame received=CLEAR;
    private static Vec3 center(Cell c) { return new Vec3(c.x()+.5,c.y()+.5,c.z()+.5); }
    private static int color(Cell a) { return (a.hashCode()*0x9e3779b9 & 0xbfbfbf)|0x404040; }

    private static class Plot {
        final List<Mark> marks=new ArrayList<>();
        void box(Layer layer,Cell c,float size,int rgb) {
            var p=center(c);
            marks.add(new Mark(layer,p,p,size,rgb));
        }
        void line(Layer layer,Cell a,Cell b,int rgb) {
            marks.add(new Mark(layer,center(a),center(b),0,rgb));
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
        for(var e:view.sightings()) plot.box(Layer.BLOCKS,e.cell(),.6f,0xff7870);
        var origin=new Cell((int)Math.floor(eye.x),(int)Math.floor(eye.y),(int)Math.floor(eye.z));
        int r=Math.min(5,f.radius());
        for(int x=-r;x<=r;x++) for(int y=-r;y<=r;y++) for(int z=-r;z<=r;z++) {
            if(x*x+y*y+z*z>r*r) continue;
            var c=new Cell(origin.x()+x,origin.y()+y,origin.z()+z);
            if(!known.contains(c)) plot.box(Layer.UNKNOWN,c,.09f,0x9c8eb6);
        }
        for(var c:p.delta.past().keySet()) if(center(c).distanceToSqr(eye)<144) plot.box(Layer.MEMORY,c,.3f,0xd990ff);
        for(var part:graph.solid().fragments().parts()) {
            var a=part.anchor();
            plot.box(Layer.SOLID,a,1.05f,0xffc34d);
            for(var c:part.cells()) plot.box(Layer.AVS,c,1.025f,color(a));
            if(part.cells().size()>1) {
                var n=graph.solid().nodes().get(a);
                plot.marks.add(new Mark(Layer.STRUCTURE,center(n.min()),center(n.max()),-1,0xffa761));
            }
        }
        for(var link:graph.solid().links()) plot.line(Layer.SOLID,link.from(),link.to(),0xffc34d);
        for(var region:graph.air().nodes()) plot.box(Layer.VOID,region.anchor(),.36f,0x2efcea);
        for(var edge:graph.air().portals()) plot.line(Layer.VOID,edge.from(),edge.to(),0x2efcea);
        for(var b:graph.links()) plot.line(Layer.UNIFIED,b.fragment(),b.region(),0xafaaff);
        for(var c:f.meanings().keySet()) plot.box(Layer.MEANING,c,1.045f,0xff85ab);
        f.focus().ifPresent(focus->plot.box(Layer.FOCUS,focus.cell(),1.07f,0xffe24c));
        f.levels().forEach((c,n)->plot.box(Layer.LOD,c,1.015f+n*.012f,new int[]{0x777777,0x5097ff,0x79ea98,0xffcd36}[n]));
        for(var end:f.scan().ends()) plot.marks.add(new Mark(Layer.RAYS,eye,end,0,0x4bb5dc));
        var hud=new ArrayList<String>();
        hud.add("RPE   #"+resident.body.getId()+"   T "+view.observedAt().value()+"   Δ "+f.change().dirty().size());
        hud.add("Лучи "+f.scan().raysStarted()+"   Ячейки "+known.size()+"   Силуэты "+view.sightings().size()+"   Звуки "+f.echoes().size());
        hud.add("Solid "+graph.solid().nodes().size()+"   Void "+graph.air().nodes().size()+"   Links "+graph.links().size()+"   Опоры? "+f.options().size());
        hud.add(f.focus().map(a->"Фокус   "+a.reason()+"   "+xyz(a.cell())+"   LOD "+f.levels().get(a.cell())).orElse("Фокус   —"));
        var labels=new ArrayList<String>();
        f.meanings().entrySet().stream().sorted(Map.Entry.comparingByKey(dev.rebirth.beyondvillagers.perception.Avs.ORDER))
            .forEach(e->e.getValue().forEach(h->labels.add(xyz(e.getKey())+"   "+concept(h.concept())+" ? "+Math.round(h.support()*100)+"%")));
        hud.add("Гипотезы   "+labels.size());
        hud.addAll(labels.subList(0,Math.min(3,labels.size())));
        hud.add("Elapsed "+p.total/1000+" us   Wait "+Residents.backlog+"   Gap "+p.age+" t");
        for(int i=0;i<p.ns.length;i+=2) hud.add(Perception.STAGES[i]+" "+p.ns[i]/1000+"   "+Perception.STAGES[i+1]+" "+p.ns[i+1]/1000+" us");
        return new DebugFrame(resident.body.getId(),view.observedAt().value(),view.space().dimension(),eye,
                List.copyOf(plot.marks.subList(0,Math.min(plot.marks.size(),LIMIT))),List.copyOf(hud));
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

    static void encode(DebugFrame f,FriendlyByteBuf out) {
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
    }
    private static void offset(FriendlyByteBuf out,Vec3 origin,Vec3 point) {
        var d=point.subtract(origin);
        out.writeShort((int)Math.round(d.x*1024)).writeShort((int)Math.round(d.y*1024)).writeShort((int)Math.round(d.z*1024));
    }
    private static Vec3 point(FriendlyByteBuf in,Vec3 origin) {
        return origin.add(in.readShort()/1024.,in.readShort()/1024.,in.readShort()/1024.);
    }
    static DebugFrame decode(FriendlyByteBuf in) {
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
        if(count<0 || count>20) throw new IllegalArgumentException("line count");
        var hud=new ArrayList<String>();
        for(int i=0;i<count;i++) hud.add(in.readUtf(256));
        if(in.isReadable()) throw new IllegalArgumentException("trailing frame bytes");
        var decoded=new DebugFrame(id,tick,dim,eye,List.copyOf(marks),List.copyOf(hud));
        if(id==-1 && !decoded.equals(CLEAR)) throw new IllegalArgumentException("invalid reset");
        if(id!=-1 && (count<13 || dim.isBlank())) throw new IllegalArgumentException("incomplete HUD");
        return decoded;
    }
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Identity.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.Directions;
import dev.rebirth.beyondvillagers.perception.Directions.Ray;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.*;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.phys.*;

/** Trusted server adapter. The only input of spatial inference is the immutable view. */
final class VoxelSensor {
    record Scan(AgentView view, int raysStarted, int visits, int intersections, boolean truncated, List<Vec3> ends) {}
    private final ServerLevel level;
    private final Vec3 eye;
    private final BlockPos origin;
    private final Map<Cell,Observation> samples = new LinkedHashMap<>();
    private boolean probe;
    private int sampleLimit=20000;
    private int intersections;
    private final int budget;
    private final boolean night;
    private int visits,light;
    private boolean truncated;
    private double range;
    private Vec3 stop;

    private VoxelSensor(ServerLevel level, LivingEntity body, int budget,int radius) {
        this.level=level;
        eye=body.getEyePosition();
        origin=BlockPos.containing(eye);
        this.budget=budget;
        night=body.hasEffect(MobEffects.NIGHT_VISION);
    }

    static boolean exposed(LivingEntity body,Entity e) {
        var s=new VoxelSensor((ServerLevel)body.level(),body,64,6);
        s.probe=true;
        return !e.isInvisible() && e.isAlive() && s.sees(e,6);
    }

    private boolean sees(Entity e,int radius) {
        var box=e.getBoundingBox();
        // Every occupant competing for this quota has the same optical endpoint.
        var end=Vec3.atCenterOf(SilhouetteIndex.anchor(e)).scale(.25);
        if(!box.contains(end)) return false;
        double distance=eye.distanceTo(end);
        if(distance>radius || distance<.001) return false;
        range=radius;
        visits=0;
        light=0;
        boolean blocked=BlockGetter.traverseBlocks(eye,end,this,(s,pos)->s.visit(pos,end),s->false);
        return !blocked && light>0 && distance<=range && (light>=4 || distance<=3);
    }

    // Rank only visible evidence. No internal ID, candidate count or rejection reason
    // crosses the boundary. A missing sighting never asserts absence.
    private List<Sighting> visible(LivingEntity actor,int radius,long phase) {
        var result=new ArrayList<Sighting>();
        probe=true;
        SilhouetteIndex.candidates(level,origin,radius,phase,e->{
            if(e==actor) return;
            if(sees(e,radius)) {
                var end=Vec3.atCenterOf(SilhouetteIndex.anchor(e)).scale(.25);
                var box=e.getBoundingBox();
                result.add(new Sighting(cell(BlockPos.containing(end)),
                        e instanceof ItemEntity?Appearance.ITEM:e instanceof Player?Appearance.PERSON:Appearance.CREATURE,
                        (int)Math.ceil(box.getYsize())));
            }
        });
        result.sort(Comparator.comparingDouble((Sighting s)->{
            var c=s.cell();
            return eye.distanceToSqr(c.x()+.5,c.y()+.5,c.z()+.5);
        }).thenComparing(Sighting::cell,dev.rebirth.beyondvillagers.perception.Avs.ORDER)
                .thenComparing(Sighting::kind).thenComparingInt(Sighting::heightBand));
        return List.copyOf(result.subList(0,Math.min(32,result.size())));
    }

    static Scan scan(LivingEntity body,AgentId owner,List<Ray> directions,int radius,int budget) {
        return scan(body,owner,directions,radius,budget,false);
    }

    static Scan scan(LivingEntity body,AgentId owner,List<Ray> directions,int radius,int budget,boolean trace) {
        return scan(body,owner,directions,radius,budget,trace,true);
    }

    static Scan scan(LivingEntity body,AgentId owner,List<Ray> directions,int radius,int budget,boolean trace,boolean entities) {
        return scan(body,owner,directions,radius,budget,trace,entities,0);
    }

    static Scan scan(LivingEntity body,AgentId owner,List<Ray> directions,int radius,int budget,
                     boolean trace,boolean entities,int phase) {
        if (!(body.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            throw new IllegalStateException("server thread required");
        if (radius<1 || radius>15 || budget<1 || budget>65536 || directions.size()>Directions.MAX_RAYS)
            throw new IllegalArgumentException("scan limits");
        var clock=WorldClock.of(level.getServer());
        var space=new Space(clock.world(),level.dimension().location().toString());
        var sensor=new VoxelSensor(level,body,budget,radius);
        if(!entities) sensor.sampleLimit=4096;
        int started=0;
        List<Vec3> ends=trace?new ArrayList<>():List.of();
        if (body.isAlive() && !body.isRemoved() && !body.isSleeping()) {
            for (var ray:directions) {
                if (sensor.visits==budget) { sensor.truncated=true; break; }
                started++;
                sensor.range=radius;
                var end=sensor.eye.add(ray.x()*radius,ray.y()*radius,ray.z()*radius);
                sensor.stop=sensor.eye;
                boolean blocked=BlockGetter.traverseBlocks(sensor.eye,end,sensor,(s,pos)->s.visit(pos,end),s->Boolean.FALSE);
                if (trace) ends.add(blocked?sensor.stop:end);
                if (sensor.truncated) break;
            }
        }
        var eye=sensor.eye;
        var pose=new AgentView.Pose(eye.x,eye.y,eye.z,body.getYRot(),body.getXRot());
        var sightings=entities && started>0 && !sensor.truncated ?
                new VoxelSensor(level,body,64,radius).visible(body,radius,phase) : List.<Sighting>of();
        var view=new AgentView(owner,space,clock.tick(),clock.tick().value(),pose,
                List.copyOf(sensor.samples.values()),sightings);
        return new Scan(view,started,sensor.visits,sensor.intersections,sensor.truncated,List.copyOf(ends));
    }

    static Cell cell(BlockPos p) { return new Cell(p.getX(),p.getY(),p.getZ()); }
    private Boolean visit(BlockPos p,Vec3 end) {
        if (visits==budget || samples.size()>=sampleLimit) { truncated=true; return true; }
        visits++;
        if (level.isOutsideBuildHeight(p) || !level.hasChunkAt(p)) return true;
        var state=level.getBlockState(p);
        if (p.equals(origin)) {
            light=night?15:level.getMaxLocalRawBrightness(p);
            if (!state.isAir() || light==0) return true;
            return null;
        }
        double distance=eye.distanceTo(Vec3.atCenterOf(p));
        if (distance>range+.5 || light<4 && distance>3) return true;
        var cell=cell(p);
        if (state.isAir()) {
            light=night?15:level.getMaxLocalRawBrightness(p);
            if (light==0) return true;
            if(!probe) samples.putIfAbsent(cell,new Observation(cell,Truth.FALSE,Surface.AIR,light));
            if(!probe) stop=new AABB(p).clip(eye,end).orElse(stop);
            return null;
        }
        var fluid=state.getFluidState();
        boolean water=fluid.is(FluidTags.WATER) && state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
        if (!fluid.isEmpty() && !water) return true;
        var shape=water?fluid.getShape(level,p):state.getShape(level,p);
        if (shape.isEmpty()) return true;
        intersections++;
        var hit=shape.clip(eye,end,p);
        if (hit==null) return null;
        stop=hit.getLocation();
        var surface=water?Surface.WATER:state.is(BlockTags.LEAVES)?Surface.FOLIAGE:
                state.getBlock() instanceof AbstractGlassBlock && state.propagatesSkylightDown(level,p)?
                        Surface.TRANSLUCENT:shape.bounds().getSize()<.999?Surface.PARTIAL:Surface.OPAQUE;
        if(!probe) samples.putIfAbsent(cell,new Observation(cell,Truth.TRUE,surface,-1));
        if (water || surface==Surface.FOLIAGE || surface==Surface.TRANSLUCENT) {
            if (water) range-=2;
            if (surface==Surface.FOLIAGE) range-=3;
            light=night?15:level.getMaxLocalRawBrightness(p);
            if (light>0) return null;
        }
        return true;
    }
}

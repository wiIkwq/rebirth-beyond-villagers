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
    record Scan(AgentView view, int raysStarted, int visits, boolean truncated, List<Vec3> ends) {}
    private final ServerLevel level;
    private final Vec3 eye;
    private final BlockPos origin;
    private final Map<Cell,Observation> samples = new LinkedHashMap<>();
    private final Map<BlockPos,List<Entity>> candidates=new HashMap<>();
    private final Set<Entity> seen=new LinkedHashSet<>();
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
        if (body.isAlive() && !body.isSleeping() && !body.isRemoved()) {
            for (var e:level.getEntities(body,new AABB(eye,eye).inflate(radius),
                    e->(e instanceof LivingEntity || e instanceof ItemEntity) && !e.isInvisible()
                            && !e.isSpectator() && e.isAlive())) {
                var p=BlockPos.containing(e.getBoundingBox().getCenter());
                candidates.computeIfAbsent(p,k->new ArrayList<>()).add(e);
            }
        }
    }

    static Scan scan(LivingEntity body,AgentId owner,List<Ray> directions,int radius,int budget) {
        return scan(body,owner,directions,radius,budget,false);
    }

    static Scan scan(LivingEntity body,AgentId owner,List<Ray> directions,int radius,int budget,boolean trace) {
        if (!(body.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            throw new IllegalStateException("server thread required");
        if (radius<1 || radius>15 || budget<1 || budget>65536 || directions.size()>Directions.MAX_RAYS)
            throw new IllegalArgumentException("scan limits");
        var clock=WorldClock.of(level.getServer());
        var space=new Space(clock.world(),level.dimension().location().toString());
        var sensor=new VoxelSensor(level,body,budget,radius);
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
        var view=new AgentView(owner,space,clock.tick(),clock.tick().value(),pose,
                List.copyOf(sensor.samples.values()),sensor.seen.stream().map(VoxelSensor::project).toList());
        return new Scan(view,started,sensor.visits,sensor.truncated,List.copyOf(ends));
    }

    static Cell cell(BlockPos p) { return new Cell(p.getX(),p.getY(),p.getZ()); }
    private static int band(double v) { return Math.abs(v)<.025?0:v>0?1:-1; }
    private static Sighting project(Entity e) {
        var v=e.getDeltaMovement();
        return new Sighting(cell(BlockPos.containing(e.getBoundingBox().getCenter())),
                e instanceof ItemEntity?Appearance.ITEM:e instanceof Player?Appearance.PERSON:Appearance.CREATURE,
                (int)Math.ceil(e.getBbHeight()),band(v.x),band(v.y),band(v.z));
    }

    private Boolean visit(BlockPos p,Vec3 end) {
        if (visits==budget || samples.size()>=20000) { truncated=true; return true; }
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
            samples.putIfAbsent(cell,new Observation(cell,Truth.FALSE,Surface.AIR,light));
            var possible=candidates.get(p);
            if (possible!=null) for (var e:possible) {
                if (seen.size()>=32 || seen.contains(e)) continue;
                var box=e.getBoundingBox().intersect(new AABB(p));
                if (box.clip(eye,end).isPresent()) seen.add(e);
            }
            stop=new AABB(p).clip(eye,end).orElse(stop);
            return null;
        }
        var fluid=state.getFluidState();
        boolean water=fluid.is(FluidTags.WATER) && state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
        if (!fluid.isEmpty() && !water) return true;
        var shape=water?fluid.getShape(level,p):state.getShape(level,p);
        if (shape.isEmpty()) return true;
        var hit=shape.clip(eye,end,p);
        if (hit==null) return null;
        stop=hit.getLocation();
        var surface=water?Surface.WATER:state.is(BlockTags.LEAVES)?Surface.FOLIAGE:
                state.getBlock() instanceof AbstractGlassBlock && state.propagatesSkylightDown(level,p)?
                        Surface.TRANSLUCENT:shape.bounds().getSize()<.999?Surface.PARTIAL:Surface.OPAQUE;
        samples.putIfAbsent(cell,new Observation(cell,Truth.TRUE,surface,-1));
        if (water || surface==Surface.FOLIAGE || surface==Surface.TRANSLUCENT) {
            if (water) range-=2;
            if (surface==Surface.FOLIAGE) range-=3;
            light=night?15:level.getMaxLocalRawBrightness(p);
            if (light>0) return null;
        }
        return true;
    }
}

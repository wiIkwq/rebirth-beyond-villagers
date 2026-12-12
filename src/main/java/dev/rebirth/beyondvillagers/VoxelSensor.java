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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.phys.Vec3;

/** Experimental occupancy probe. Only view is suitable for pure computation.
 * Counters belong to the operator. Occupied never implies an entirely solid cube. */
final class VoxelSensor {
    record Scan(AgentView view, int raysStarted, int visits, boolean truncated) {}

    private final ServerLevel level;
    private final Vec3 eye;
    private final BlockPos origin;
    private final Map<Cell,Truth> samples = new LinkedHashMap<>();
    private final int budget;
    private int visits;
    private boolean truncated;
    private boolean lit;

    private VoxelSensor(ServerLevel level, Vec3 eye, int budget) {
        this.level = level;
        this.eye = eye;
        this.origin = BlockPos.containing(eye);
        this.budget = budget;
    }

    static Scan scan(LivingEntity body, AgentId owner, List<Ray> directions, int radius, int budget) {
        if (!(body.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            throw new IllegalStateException("server thread required");
        if (radius<1 || radius>15 || budget<1 || budget>65536 || directions.size()>Directions.MAX_RAYS)
            throw new IllegalArgumentException("scan limits");
        var clock = WorldClock.of(level.getServer());
        var space = new Space(clock.world(),level.dimension().location().toString());
        var sensor = new VoxelSensor(level,body.getEyePosition(),budget);
        int started=0;
        if (body.isAlive() && !body.isRemoved() && !body.isSleeping()) {
            for (var ray:directions) {
                if (sensor.visits==budget) { sensor.truncated=true; break; }
                started++;
                sensor.lit=false;
                var end=sensor.eye.add(ray.x()*radius,ray.y()*radius,ray.z()*radius);
                BlockGetter.traverseBlocks(sensor.eye,end,sensor,(s,pos) -> s.visit(pos,end),s -> Boolean.FALSE);
                if (sensor.truncated) break;
            }
        }
        var observations=new ArrayList<Observation>(sensor.samples.size());
        sensor.samples.forEach((key,value) -> observations.add(new Observation(key,value)));
        var eye=sensor.eye;
        var pose=new Pose(eye.x,eye.y,eye.z,body.getYRot(),body.getXRot());
        var view=new AgentView(owner,space,clock.tick(),clock.tick().value(),pose,observations);
        return new Scan(view,started,sensor.visits,sensor.truncated);
    }

    // Vanilla traversal uses null only as the internal continue signal.
    private Boolean visit(BlockPos p, Vec3 end) {
        if (visits==budget || samples.size()>=4096) { truncated=true; return Boolean.TRUE; }
        visits++;
        if (level.isOutsideBuildHeight(p) || !level.hasChunkAt(p)) return Boolean.TRUE;
        var state=level.getBlockState(p);
        if (p.equals(origin)) {
            lit=state.isAir() && level.getMaxLocalRawBrightness(p)>0;
            return lit ? null : Boolean.TRUE;
        }
        if (!lit || !state.getFluidState().isEmpty()) return Boolean.TRUE;
        var cell=new Cell(p.getX(),p.getY(),p.getZ());
        if (state.isAir()) {
            lit=level.getMaxLocalRawBrightness(p)>0;
            if (lit) samples.put(cell,Truth.FALSE);
            return lit ? null : Boolean.TRUE;
        }
        // Use actual outline geometry. A ray through the gap of a slab proves no free voxel.
        var shape=state.getShape(level,p);
        if (shape.isEmpty()) return Boolean.TRUE;
        if (shape.clip(eye,end,p)==null) return null;
        samples.put(cell,Truth.TRUE);
        if (state.getBlock() instanceof AbstractGlassBlock && state.propagatesSkylightDown(level,p)) {
            lit=level.getMaxLocalRawBrightness(p)>0;
            return lit ? null : Boolean.TRUE;
        }
        return Boolean.TRUE;
    }
}

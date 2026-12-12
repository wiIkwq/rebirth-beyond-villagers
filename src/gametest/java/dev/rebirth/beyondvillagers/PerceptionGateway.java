package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Identity.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/** Phase 00 test instrument: one horizontal line in a lit, full-cube test corridor.
 * Does not infer a traversable volume or expose the identity of a block. */
final class PerceptionGateway {
    static AgentView corridor(LivingEntity actor, AgentId id, long revision) {
        if (!(actor.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            throw new IllegalStateException("server only");
        var clock = WorldClock.of(level.getServer());
        var space = new Space(clock.world(), level.dimension().location().toString());
        var samples = new ArrayList<Observation>();
        var origin = BlockPos.containing(actor.getEyePosition());
        for (int i = 1; i <= 4 && actor.isAlive() && !actor.isSleeping(); i++) {
            BlockPos pos = origin.relative(actor.getDirection(), i);
            if (!level.hasChunkAt(pos) || level.getMaxLocalRawBrightness(pos) == 0) break;
            var state = level.getBlockState(pos);
            if (!state.isAir() && !state.isSolidRender(level, pos)) break;
            var value = state.isAir() ? Truth.FALSE : Truth.TRUE;
            samples.add(new Observation(new Cell(pos.getX(),pos.getY(),pos.getZ()), value));
            if (value == Truth.TRUE) break;
        }
        var eye=actor.getEyePosition();
        var pose=new Pose(eye.x,eye.y,eye.z,actor.getYRot(),actor.getXRot());
        return new AgentView(id, space, clock.tick(), revision, pose, samples);
    }
}

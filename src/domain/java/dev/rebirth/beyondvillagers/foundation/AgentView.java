package dev.rebirth.beyondvillagers.foundation;

import java.util.*;
import dev.rebirth.beyondvillagers.foundation.Identity.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;

/** Only this immutable projection crosses into pure computation. No server revision or handle. */
public record AgentView(AgentId owner, Space space, SimulationTick observedAt,
                        long visibleRevision, Pose pose, List<Observation> samples, List<Sighting> sightings) {
    public AgentView(AgentId owner,Space space,SimulationTick at,long version,Pose pose,List<Observation> samples) {
        this(owner,space,at,version,pose,samples,List.of());
    }
    public enum Surface { AIR, OPAQUE, TRANSLUCENT, FOLIAGE, WATER, PARTIAL, UNSPECIFIED }
    public enum Appearance { PERSON, CREATURE, ITEM }
    public record Sighting(Cell cell, Appearance kind, int heightBand) {}
    public record Pose(double eyeX, double eyeY, double eyeZ, float yaw, float pitch) {
        public Pose {
            if (!Double.isFinite(eyeX) || !Double.isFinite(eyeY) || !Double.isFinite(eyeZ)
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch)) throw new IllegalArgumentException("pose");
        }
    }
    public record Cell(int x, int y, int z) {}
    public record Observation(Cell cell, Truth occupied, Surface surface, int light) {
        public Observation(Cell cell,Truth occupied) { this(cell,occupied,Surface.UNSPECIFIED,-1); }
        public Observation { Objects.requireNonNull(cell); Objects.requireNonNull(occupied); }
    }

    public AgentView {
        if (!owner.world().equals(space.world()) || visibleRevision < 0) throw new IllegalArgumentException();
        Objects.requireNonNull(observedAt);
        Objects.requireNonNull(pose);
        samples = List.copyOf(samples);
        sightings=List.copyOf(sightings);
        Set<Cell> unique = new HashSet<>();
        for (var sample : samples)
            if (!unique.add(sample.cell)) throw new IllegalArgumentException("conflicting sample");
    }

    public Truth occupied(Cell cell) {
        for (var sample : samples) if (sample.cell.equals(cell)) return sample.occupied;
        return Truth.UNKNOWN;
    }

    /** Silhouettes are positive samples. Even an air observation cannot refute a body. */
    public Truth silhouette(Cell cell) {
        for(var sighting:sightings) if(sighting.cell().equals(cell)) return Truth.TRUE;
        return Truth.UNKNOWN;
    }

    /** A complete input comparison avoids hash-only matches and negative query dependencies. */
    public boolean reusableFor(AgentView next) { return equals(next); }
}

package dev.rebirth.beyondvillagers.foundation;

import java.util.Objects;
import java.util.UUID;

public final class Identity {
    private Identity() {}

    public record AgentId(UUID world, UUID id) {
        public AgentId { Objects.requireNonNull(world); Objects.requireNonNull(id); }
    }

    public record Space(UUID world, String dimension) {
        public Space {
            Objects.requireNonNull(world);
            if (!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("dimension");
        }
    }
}

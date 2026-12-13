package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.AgentView.Pose;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.List;

public record Self(SimulationTick tick, Pose pose, float health, float maxHealth, float width, float height,
                   boolean asleep, boolean grounded, double vx, double vy, double vz, List<Slot> contents) {
    public record Slot(String slot,String ownItem,int quantity) {}
    public Self { contents=List.copyOf(contents); }
}

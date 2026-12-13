package dev.rebirth.beyondvillagers.perception;

import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;

/** Eight horizontal sectors, four-block distance bands, no emitter identity. */
public record Echo(String category,int sector,int distanceBand,int intensity,SimulationTick time,double confidence) {}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;

final class Scene {
    static Cell p(int x,int y,int z) { return new Cell(x,y,z); }
    static Observation solid(int x,int y,int z) { return new Observation(p(x,y,z),Truth.TRUE,Surface.OPAQUE,-1); }
    static Observation air(int x,int y,int z) { return new Observation(p(x,y,z),Truth.FALSE,Surface.AIR,15); }
    static List<Observation> scene() {
        return List.of(solid(0,0,0),solid(1,0,0),air(0,1,0),air(0,2,0),air(1,1,0),air(1,2,0));
    }
}

package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MotorTest {
    final Cell start=new Cell(0,0,0),end=new Cell(3,0,2);
    final Motor.Body body=new Motor.Body(.6,1.95,true);
    final Set<Cell> floor=new HashSet<>();
    MotorTest() {
        for(int x=0;x<=3;x++) for(int z=0;z<=2;z++) floor.add(new Cell(x,0,z));
    }
    @Test void sweptWidthIncludesColumnsMissedByTheCentre() {
        assertTrue(Motor.clear(start,end,floor,Set.of(),body));
        var edge=new Cell(2,0,0);
        // The centre line is already at z=1.5 when x reaches 2.
        assertFalse(Motor.clear(start,end,floor,Set.of(edge),body));
        floor.remove(edge);
        assertFalse(Motor.clear(start,end,floor,Set.of(),body));
        assertTrue(Motor.clear(start,end,floor,Set.of(),new Motor.Body(.1,1.95,true)));
        assertFalse(Motor.clear(start,end,floor,Set.of(),new Motor.Body(.6,2.1,true)));
    }
    @Test void noUnknownCornerOrSlabShortcut() {
        var side=new Cell(1,0,0);
        var diagonal=new Cell(1,0,1);
        var other=new Cell(0,0,1);
        var path=List.of(side,diagonal);
        assertEquals(List.of(diagonal),Motor.smooth(start,path,floor,Set.of(),body));
        assertEquals(path,Motor.smooth(start,path,floor,Set.of(other),body));
        floor.remove(other);
        assertEquals(path,Motor.smooth(start,path,floor,Set.of(),body));
        var bend=Motor.leg(start,path,0,Set.of());
        assertFalse(bend.ordinary());
        var approach=bend.steer(.2,0,side);
        assertTrue(approach.z()>0 && approach.x()>approach.z());
    }
    @Test void normalisedCommandsAndBoundedIntensity() {
        for(int i=0;i<360;i++) {
            double angle=Math.toRadians(i);
            var c=new Motor.Control(Motor.Mode.WALK,7*Math.cos(angle),7*Math.sin(angle),.75);
            assertEquals(.105,Math.hypot(c.x(),c.z())*c.speed(.5),1e-8);
            assertEquals(.02625,c.speed(.1),1e-8);
        }
        assertThrows(IllegalArgumentException.class,()->new Motor.Control(Motor.Mode.WALK,0,0,1));
        assertThrows(IllegalArgumentException.class,()->new Motor.Control(Motor.Mode.WALK,1,1,1.1));
        assertThrows(IllegalArgumentException.class,()->new Motor.Leg(5,null));
    }
}

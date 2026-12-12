package dev.rebirth.beyondvillagers;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Identity.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.foundation.ObservationJobs.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class JobsTest {
    final AgentId agent=new AgentId(UUID.randomUUID(),UUID.randomUUID());

    AgentView view(long version) {
        return new AgentView(agent,new Space(agent.world(),"minecraft:overworld"),new SimulationTick(1),version,new Pose(0,1,0,0,0),
                List.of(new Observation(new Cell(1,2,3),Truth.FALSE),new Observation(new Cell(1,2,4),Truth.TRUE)));
    }

    private Answer await(ObservationJobs jobs,AgentView now) throws InterruptedException {
        for (int i=0;i<2000;i++) {
            var answer=jobs.poll(now);
            if (answer.isPresent()) return answer.get();
            Thread.sleep(1);
        }
        throw new AssertionError("No result");
    }

    @Test void queueBudgetAndStaleness() throws Exception {
        try (var jobs=new ObservationJobs(1)) {
            for (int i=0;i<100;i++) {
                assertTrue(jobs.submit(view(i),2));
                jobs.cancel(agent);
                assertFalse(jobs.submit(view(i+1),2));
                assertEquals(1,jobs.size());
                assertEquals(Result.CANCELLED,await(jobs,view(i)).state());
            }
            assertTrue(jobs.submit(view(1),2));
            assertEquals(Result.STALE,await(jobs,view(2)).state());
            assertTrue(jobs.submit(view(1),1));
            assertEquals(new Answer(Result.BUDGET,Truth.UNKNOWN,1),await(jobs,view(1)));
            assertTrue(jobs.submit(view(1),2));
            assertEquals(new Answer(Result.ACCEPTED,Truth.TRUE,2),await(jobs,view(1)));
            assertTrue(jobs.poll(view(1)).isEmpty());
        }
    }
}

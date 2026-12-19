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

    @Test void isolateLateWorld() throws Exception {
        var released=new java.util.concurrent.CountDownLatch(1);
        var entered=new java.util.concurrent.CountDownLatch(1);
        var view=view(1);
        var req=new Request(view,1,new Scope(1,1,1,false),Priority.P3,1,new SimulationTick(10));
        try(var old=new ObservationJobs(2);var fresh=new ObservationJobs(2)) {
            var late=old.offer(req,1,v->{
                entered.countDown();
                try { released.await(3,java.util.concurrent.TimeUnit.SECONDS); }
                catch(InterruptedException ex) { throw new AssertionError(ex); }
                return "old";
            });
            assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS));
            old.cancel(agent);
            old.close();
            var current=fresh.offer(req,1,v->"new");
            released.countDown();
            for(int i=0;i<2000 && (!late.finished() || !current.finished());i++) Thread.sleep(1);
            assertTrue(late.finished());
            assertTrue(fresh.take(late,req,new SimulationTick(2)).isEmpty());
            assertEquals("new",fresh.take(current,req,new SimulationTick(2)).orElseThrow().value());
        } finally { released.countDown(); }
    }

    @Test void assertionFailureTerminates() throws Exception {
        try(var jobs=new ObservationJobs(1)) {
            var req=new Request(view(1),1,new Scope(1,1,1,false),Priority.P2,2,new SimulationTick(9));
            var job=jobs.offer(req,2,v->{throw new AssertionError("injected");});
            for(int i=0;i<1000;i++) {
                var result=jobs.take(job,req,new SimulationTick(2));
                if(result.isPresent()) {
                    assertEquals(Result.FAILED,result.get().state());
                    assertEquals(0,jobs.reserved());
                    return;
                }
                Thread.sleep(1);
            }
            fail("unterminated reservation: "+jobs.reserved());
        }
    }

    @Test void priorityAndBoundedOvertaking() throws Exception {
        var order=new java.util.concurrent.CopyOnWriteArrayList<Integer>();
        var gate=new java.util.concurrent.CountDownLatch(1);
        var running=new java.util.concurrent.CountDownLatch(1);
        var all=new java.util.concurrent.CountDownLatch(12);
        try(var pool=new ObservationJobs(12)) {
            var sequence=List.of(Priority.P2,Priority.P4,Priority.P3,Priority.P2,
                    Priority.P0,Priority.P0,Priority.P0,Priority.P0,Priority.P0,Priority.P0,Priority.P0,Priority.P0);
            var first=view(1);
            for(int i=0;i<sequence.size();i++) {
                int id=i;
                var input=new AgentView(new AgentId(agent.world(),UUID.randomUUID()),first.space(),
                        first.observedAt(),1,first.pose(),first.samples());
                var req=new Request(input,1,new Scope(1,1,1,false),sequence.get(i),2,new SimulationTick(9));
                assertNotNull(pool.offer(req,2,v->{
                    running.countDown();
                    try { gate.await(3,java.util.concurrent.TimeUnit.SECONDS); }
                    catch(InterruptedException e) { throw new IllegalStateException(e); }
                    order.add(id);
                    all.countDown();
                    return true;
                }));
                if(i==0) assertTrue(running.await(2,java.util.concurrent.TimeUnit.SECONDS));
            }
            gate.countDown();
            assertTrue(all.await(2,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(List.of(0,4,5,1,6,7,8,2,9,10,11,3),order);
        } finally { gate.countDown(); }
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

    @Test void lateResultsAndAdmission() throws Exception {
        var first=view(1);
        var scope=new Scope(5,128,1,false);
        var req=new Request(first,1,scope,Priority.P2,10,new SimulationTick(3));
        var gate=new java.util.concurrent.CountDownLatch(1);
        try(var pool=new ObservationJobs(1,2)) {
            var profile=pool.beginProfile();
            assertNull(pool.offer(req,11,v->true));
            var job=pool.offer(req,10,v->{
                try { gate.await(2,java.util.concurrent.TimeUnit.SECONDS); }
                catch(InterruptedException e) { throw new IllegalStateException(e); }
                return true;
            });
            pool.cancel(agent);
            pool.reapCancelled();
            assertEquals(2,pool.reserved());
            assertNull(pool.offer(req,1,v->true));
            gate.countDown();
            var add=new ArrayList<>(first.samples());
            add.add(new Observation(new Cell(4,1,0),Truth.TRUE));
            var changed=new AgentView(agent,first.space(),first.observedAt(),1,first.pose(),add);
            for(int i=0;i<5;i++) {
                if(i>0) job=pool.offer(req,10,v->true);
                var current=switch(i) {
                    case 1 -> new Request(changed,1,scope,Priority.P2,10,req.deadline());
                    case 2 -> new Request(first,2,scope,Priority.P2,10,req.deadline());
                    case 3 -> new Request(first,1,new Scope(5,128,1,true),Priority.P2,10,req.deadline());
                    default -> req;
                };
                Optional<Outcome<Boolean>> answer=Optional.empty();
                for(int n=0;n<1000 && answer.isEmpty();n++) {
                    answer=pool.take(job,current,new SimulationTick(i==4?4:2));
                    if(answer.isEmpty()) Thread.sleep(1);
                }
                assertEquals(i==0?Result.CANCELLED:Result.STALE,answer.orElseThrow().state());
                assertNull(answer.get().value());
                assertEquals(0,pool.reserved());
                assertTrue(pool.take(job,req,first.observedAt()).isEmpty());
            }
            assertEquals(5,profile.count);
            assertEquals(1,profile.cancelled);
            assertEquals(4,profile.stale);
            assertEquals(profile.executionNs,profile.rejectedNs);
            assertTrue(profile.queueNs>=0 && profile.publicationNs>=0);
        } finally { gate.countDown(); }
    }

    @Test void newSilhouetteInvalidatesSameVersionWorkerInput() throws Exception {
        var a=view(1);
        var c=a.samples().get(0).cell();
        var b=new AgentView(agent,a.space(),a.observedAt(),a.visibleRevision(),a.pose(),a.samples(),
                List.of(new Sighting(c,Appearance.CREATURE,2)));
        assertEquals(Truth.FALSE,a.occupied(c));
        assertEquals(Truth.UNKNOWN,a.silhouette(c));
        assertEquals(Truth.UNKNOWN,a.silhouette(c).not());
        assertEquals(Truth.TRUE,b.silhouette(c));
        assertFalse(a.reusableFor(b));
        try(var pool=new ObservationJobs(1)) {
            assertTrue(pool.submit(a,2));
            var answer=await(pool,b);
            assertEquals(Result.STALE,answer.state());
            assertEquals(Truth.UNKNOWN,answer.occupied());
            assertEquals(0,pool.reserved());
        }
    }
}

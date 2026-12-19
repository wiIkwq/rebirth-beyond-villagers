package dev.rebirth.beyondvillagers;
import dev.rebirth.beyondvillagers.foundation.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Reservations.Slot;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class LeaseTest {
    final AgentId a=new AgentId(UUID.randomUUID(), UUID.randomUUID()), b=new AgentId(a.world(),UUID.randomUUID());
    final Slot x=new Slot(a,0), y=new Slot(b,0);
    final SimulationTick now=new SimulationTick(1);
    final Reservations leases=new Reservations(2);

    @Test void noPartialAcquisitionAndRevocation() {
        var old=leases.acquire(a,Map.of(x,1L),now,2).orElseThrow();
        assertTrue(leases.acquire(b,Map.of(y,1L,x,1L),now,2).isEmpty());
        assertTrue(leases.acquire(b,Map.of(y,1L),now,2).isPresent());
        leases.revoke(a);
        assertFalse(leases.consume(old,old.revisions(),now));
    }

    @Test void lateResultAndReboot() {
        var old=leases.acquire(a,Map.of(x,1L),now,1).orElseThrow();
        var next=leases.acquire(b,old.revisions(),now.next(),4).orElseThrow();
        assertFalse(leases.consume(old,old.revisions(),now.next()));
        assertFalse(new Reservations(2).consume(next,next.revisions(),now.next()));
        assertTrue(leases.consume(next,next.revisions(),now.next()));
        assertFalse(leases.consume(next,next.revisions(),now.next()));
    }

    @Test void releaseOfExpiredTokenCannotRevokeSuccessor() {
        var old=leases.acquire(a,Map.of(x,1L),now,1).orElseThrow();
        var live=leases.acquire(a,Map.of(x,2L),now.next(),2).orElseThrow();
        leases.release(old);
        assertFalse(leases.current(live,old.revisions(),now.next()));
        assertTrue(leases.consume(live,live.revisions(),now.next()));
    }

    @Test void staleSlot() {
        var old=leases.acquire(a,Map.of(x,1L),now,2).orElseThrow();
        assertFalse(leases.consume(old,Map.of(x,2L),now));
        assertFalse(leases.consume(old,old.revisions(),now));
    }
}

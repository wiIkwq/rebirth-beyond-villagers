package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Communication;
import dev.rebirth.beyondvillagers.awake.Communication.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.awake.Communication.*;

class CommunicationTest {
    final AgentId id=new AgentId(UUID.randomUUID(),UUID.randomUUID());
    final Communication.Evidence empty=new Communication.Evidence(List.of());
    final Question q=ask(UUID.randomUUID(),100);
    Memory personal(int n,int ticks) {
        var m=Memory.empty(id);
        for(int i=0;i<n;i++) m=m.observe(id,new Sample(UUID.randomUUID(),UUID.randomUUID(),1,10*i,10,ticks));
        return m;
    }
    @Test void decisionRelevantOnly() {
        var sparse=personal(1,9).estimate(100);
        assertTrue(needsPrice(true,sparse,Context.FLAT_EMPTY));
        assertFalse(needsPrice(false,sparse,Context.FLAT_EMPTY));
        assertFalse(needsPrice(true,sparse,Context.OTHER));
        assertFalse(needsPrice(true,personal(6,9).estimate(100),Context.FLAT_EMPTY));
    }
    @Test void senderEstimateVaries() {
        for(int price:List.of(8,9,10,11,12)) {
            var m=personal(6,price);
            var r=answer(q,m,102);
            var e=empty.receive(q,r,104);
            assertEquals(m.estimate(102).ticks(),e.estimate(104).ticks());
            assertEquals(Basis.REPORTED,e.estimate(104).basis());
            assertEquals(1,e.estimate(104).count());
            assertEquals(6,r.content().support());
        }
        assertNull(answer(q,personal(3,8),102));
        assertNull(answer(ask(UUID.randomUUID(),30000),personal(6,8),30002));
    }
    @Test void noInferredConceptsOrLateTurns() {
        var m=personal(6,8);
        var r=answer(q,m,102);
        for(var unknown:List.of(new Question(q.conversation(),100,new Ref(Kind.ACTION,"test:unknown"),q.context(),RULE),
                new Question(q.conversation(),100,WALK,Context.OTHER,RULE),
                new Question(q.conversation(),100,WALK,q.context(),"old"))) {
            assertNull(answer(unknown,m,102));
            assertSame(empty,empty.receive(unknown,new Reply(q.conversation(),102,unknown,r.content()),104));
        }
        assertSame(empty,empty.receive(q,r,105));
        assertSame(empty,empty.receive(q,new Reply(UUID.randomUUID(),102,q,r.content()),104));
        assertSame(empty,empty.receive(q,new Reply(q.conversation(),102,q,null),104));
    }
    @Test void invalidEvidence() {
        for(var c:List.of(new Claim(null,0,90,6,new Quantity(9,Unit.TICKS),0),
                new Claim(UUID.randomUUID(),0,103,6,new Quantity(9,Unit.TICKS),0),
                new Claim(UUID.randomUUID(),0,90,2,new Quantity(9,Unit.TICKS),0),
                new Claim(UUID.randomUUID(),0,90,6,new Quantity(9,Unit.ITEMS),0),
                new Claim(UUID.randomUUID(),0,90,6,new Quantity(9,Unit.TICKS),Double.NaN),
                new Claim(UUID.randomUUID(),0,90,6,new Quantity(9,Unit.TICKS),2),
                new Claim(UUID.randomUUID(),0,90,6,new Quantity(1,Unit.TICKS),0)))
            assertSame(empty,empty.receive(q,new Reply(q.conversation(),102,q,c),104));
    }
    @Test void conflictAndReplay() {
        var m=personal(6,8);
        var r=answer(q,m,102);
        var e=empty.receive(q,r,104);
        assertSame(e,e.receive(q,r,104));
        var later=ask(UUID.randomUUID(),200);
        assertSame(e,e.receive(later,answer(later,m,202),204));
        assertEquals(Basis.STALE,e.estimate(24100).basis());
        assertSame(empty,empty.receive(later,new Reply(later.conversation(),202,q,r.content()),204));
        for(int i=0;i<8;i++) {
            int t=200+10*i;
            var next=ask(UUID.randomUUID(),t);
            e=e.receive(next,answer(next,personal(6,11),t+2),t+4);
        }
        assertEquals(LIMIT,e.entries().size());
        assertEquals(Basis.DISPUTED,e.estimate(400).basis());
        assertEquals(10,e.estimate(400).ticks());
    }
}

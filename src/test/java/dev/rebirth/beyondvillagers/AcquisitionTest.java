package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Acquisition.*;
import dev.rebirth.beyondvillagers.awake.Concepts;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.*;
import dev.rebirth.beyondvillagers.awake.ConceptGraph;
import dev.rebirth.beyondvillagers.awake.ConceptGraph.*;
import static dev.rebirth.beyondvillagers.awake.Concepts.Label.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AcquisitionTest {
    final Context context=new Context(new Ref(Kind.ITEM,"test:a"),new Ref(Kind.BLOCK,"test:b"),15);
    Fact fact(UUID goal,boolean mine,int ticks,int time) {
        return new Fact(goal,goal,UUID.randomUUID(),UUID.randomUUID(),mine?UUID.randomUUID():null,context,
                mine,19,20,ticks,0,1,1,time,1,Outcome.VERIFIED);
    }
    Book data() {
        var a=UUID.randomUUID();
        var b=UUID.randomUUID();
        return new Book(List.of(fact(a,true,29,50),fact(a,false,1,80),fact(b,false,1,110),fact(b,true,29,160)));
    }
    final dev.rebirth.beyondvillagers.foundation.Identity.AgentId owner=
            new dev.rebirth.beyondvillagers.foundation.Identity.AgentId(UUID.randomUUID(),UUID.randomUUID());
    @Test void inheritance() {
        var c=Concepts.derive(owner,data(),context,200).orElseThrow();
        var graph=ConceptGraph.project(c);
        assertEquals(Set.of(UNIT_SOURCE,LOWER_HANDLING),graph.parents(DIRECT,context));
        assertTrue(graph.parents(DIRECT,new Context(context.output(),context.block(),20)).isEmpty());
        assertTrue(graph.alternatives(TRANSFORMED,DIRECT,context));
        assertFalse(graph.alternatives(TRANSFORMED,UNIT_SOURCE,context));
        assertThrows(IllegalArgumentException.class,()->new ConceptGraph(c,Set.of(
                new Edge(DIRECT,Relation.IS_A,TRANSFORMED),new Edge(TRANSFORMED,Relation.IS_A,DIRECT))));
        assertThrows(IllegalArgumentException.class,()->new ConceptGraph(c,Set.of(
                new Edge(TRANSFORMED,Relation.IS_A,LOWER_HANDLING))));
        assertThrows(IllegalArgumentException.class,()->new Edge(TRANSFORMED,Relation.ENABLES,DIRECT));
    }
    @Test void formation() {
        var b=data();
        assertTrue(Concepts.derive(owner,Book.EMPTY,context,180).isEmpty());
        var one=Concepts.derive(owner,new Book(b.facts().subList(0,2)),context,180).orElseThrow();
        assertEquals(Concepts.Status.HYPOTHESIS,one.status());
        assertTrue(one.classify(context.output(),context,true).isEmpty());
        var c=Concepts.derive(owner,b,context,180).orElseThrow();
        assertEquals(one.id(),c.id());
        assertEquals(Concepts.Status.SUPPORTED,c.status());
        var left=c.match(context.block(),context,true).orElseThrow();
        var right=c.match(context.output(),context,true).orElseThrow();
        assertTrue(left.sameEffect(right));
        assertNotEquals(left.requires(),right.requires());
        assertEquals(2,left.support().size());
        assertTrue(c.match(context.output(),context,false).isEmpty());
        var x=UUID.randomUUID();
        var y=UUID.randomUUID();
        var reversed=new Book(List.of(fact(x,true,19,1),fact(x,false,34,2),fact(y,false,39,3),fact(y,true,18,4)));
        var other=Concepts.derive(owner,reversed,context,5).orElseThrow();
        var o=new Offer(new dev.rebirth.beyondvillagers.awake.Planning.Source(null,context.block()),
                new dev.rebirth.beyondvillagers.awake.Planning.Source(null,context.output()),context,0,0);
        assertEquals(19,Concepts.apply(other,o).a());
        assertEquals(39,Concepts.apply(other,o).b());
        assertTrue(other.classify(context.block(),context,true).contains(LOWER_HANDLING));
        assertFalse(c.classify(context.block(),context,true).contains(LOWER_HANDLING));
        assertFalse(o.utility(1).worthwhile());
        assertTrue(new Offer(o.mined(),o.loose(),context,0,19).utility(2).worthwhile());
        assertEquals(3,c.classify(context.output(),context,true).size());
        assertEquals(2,c.classify(context.block(),context,true).size());
        assertTrue(c.classify(context.block(),context,false).isEmpty());
        assertTrue(c.classify(context.block(),new Context(context.output(),context.block(),16),true).isEmpty());
        assertTrue(c.classify(new Ref(Kind.ITEM,"test:c"),context,true).isEmpty());
        assertEquals(Concepts.Status.STALE,Concepts.derive(owner,b,context,25000).orElseThrow().status());
    }
    @Test void localSeal() {
        var tag=new net.minecraft.nbt.CompoundTag();
        var m=new IndividualMemory(tag,owner,300);
        m.concept=dev.rebirth.beyondvillagers.awake.Experience.Mode.ON;
        assertTrue(m.concepts.record(data().facts()));
        var clean=new IndividualMemory(tag,owner,300);
        assertEquals(m.concepts.book,clean.concepts.book);
        assertFalse(clean.concepts.record(data().facts()));
        var raw=tag.getByteArray(m.concepts.key).clone();
        raw[100]^=1;
        tag.putByteArray(m.concepts.key,raw);
        var bad=new IndividualMemory(tag,owner,300);
        assertFalse(bad.concepts.error.isEmpty());
        assertTrue(bad.supply.error.isEmpty());
        assertEquals(Book.EMPTY,bad.concepts.book);
        assertArrayEquals(raw,tag.getByteArray(m.concepts.key));
    }
    @Test void revise() {
        var b=data();
        var d=Concepts.derive(owner,b,context,210).orElseThrow();
        var extra=b.append(List.of(fact(UUID.randomUUID(),false,1,220)));
        var newer=Concepts.derive(owner,extra,context,230).orElseThrow();
        assertEquals(newer,Concepts.merge(d,newer).orElseThrow());
        assertEquals(d,Concepts.merge(d,d).orElseThrow());
        assertTrue(Concepts.merge(d,Concepts.derive(owner,data(),context,210).orElseThrow()).isEmpty());
        var next=extra.append(List.of(fact(UUID.randomUUID(),false,22,250)));
        var revised=Concepts.derive(owner,next,context,251).orElseThrow();
        assertEquals(d.id(),revised.id());
        assertEquals(Concepts.Status.CONFLICT,revised.status());
        assertEquals(1,revised.exceptions().size());
        assertTrue(Concepts.merge(d,revised).isEmpty());
        assertTrue(ConceptGraph.project(revised).parents(DIRECT,context).isEmpty());
    }
    @Test void support() {
        var b=data();
        var o=new Offer(null,null,context,0,19);
        for(long now:new long[]{160,12050,24050,24051,24161}) {
            var price=b.experimental(o,now);
            var changed=b.experimental(new Offer(null,null,context,0,20),now);
            assertEquals(now<=24050,price!=null);
            assertNull(changed);
            System.out.println("FRESHNESS "+now+" "+(price==null?"abstain":Math.abs(price.b()-1)+" "+Math.abs(price.b()-22))+" changed=abstain");
        }
        assertEquals(2,b.pairs(context,200));
        assertEquals(0,b.pairs(context,25000));
        assertSame(b,b.append(b.facts()));
        assertThrows(IllegalArgumentException.class,()->new Context(context.block(),context.output(),1));
        var full=b;
        for(int i=0;i<28;i++) full=full.append(List.of(fact(UUID.randomUUID(),false,1,200+i)));
        assertEquals(32,full.facts().size());
        var beyond=full.append(List.of(fact(UUID.randomUUID(),false,32,300)));
        assertEquals(33,beyond.facts().size());
        assertEquals(Concepts.Status.CONFLICT,Concepts.derive(owner,beyond,context,301).orElseThrow().status());
        var tag=new net.minecraft.nbt.CompoundTag();
        var m=new IndividualMemory(tag,owner,400);
        m.concept=dev.rebirth.beyondvillagers.awake.Experience.Mode.ON;
        assertTrue(m.concepts.record(beyond.facts()));
        assertEquals(beyond,new IndividualMemory(tag,owner,400).concepts.book);
        assertFalse(m.concepts.record(b.facts()));
        for(int i=0;i<200;i++) beyond=beyond.append(List.of(fact(UUID.randomUUID(),false,1,301+i)));
        assertSame(beyond,beyond.append(List.of(fact(UUID.randomUUID(),false,1,600))));
        assertEquals(Concepts.Status.CONFLICT,Concepts.derive(owner,beyond,context,601).orElseThrow().status());
    }
}

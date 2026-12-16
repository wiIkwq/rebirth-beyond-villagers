package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Acquisition.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.*;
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
    @Test void support() {
        var b=data();
        assertEquals(2,b.pairs(context,200));
        assertEquals(0,b.pairs(context,25000));
        assertSame(b,b.append(b.facts()));
        assertThrows(IllegalArgumentException.class,()->new Context(context.block(),context.output(),1));
        var full=b;
        for(int i=0;i<28;i++) full=full.append(List.of(fact(UUID.randomUUID(),false,1,200+i)));
        assertEquals(32,full.facts().size());
        assertSame(full,full.append(List.of(fact(UUID.randomUUID(),false,1,300))));
    }
}

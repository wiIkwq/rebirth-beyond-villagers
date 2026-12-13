package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import dev.rebirth.beyondvillagers.perception.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.rebirth.beyondvillagers.Scene.*;

class GeometryCacheTest {
    @Test void completeInput() {
        var cache=new GeometryCache(8);
        var k=new GeometryCache.Key(scene());
        var g=Spatial.join(Solid.build(Avs.segment(scene()),scene()),VoidGraph.build(scene()));
        var out=new GeometryCache.Geometry(g,Fingerprint.build(g));
        cache.put(k,out);
        var reverse=new ArrayList<>(scene());
        Collections.reverse(reverse);
        assertSame(out,cache.get(new GeometryCache.Key(reverse)));
        var changed=new GeometryCache.Key(scene().subList(0,4));
        assertNull(cache.get(changed));
        var sub=changed.cells();
        var subG=Spatial.join(Solid.build(Avs.segment(sub),sub),VoidGraph.build(sub));
        cache.put(changed,new GeometryCache.Geometry(subG,Fingerprint.build(subG)));
        assertNull(cache.get(k));
        assertTrue(cache.weight()<=8);
        assertEquals(1,cache.hits());
    }
}

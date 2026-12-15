package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;
import java.util.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class CatalogTests {
    @GameTest(template="lab")
    public static void catalog(GameTestHelper h) {
        var manager=h.getLevel().getServer().getServerResources().managers();
        var active=RebirthBeyondVillagers.FKB.forResources(manager);
        var pick=new Ref(Kind.ITEM,"minecraft:iron_pickaxe");
        var absent=new Ref(Kind.ITEM,"rebirth_beyond_villagers:missing");
        h.assertTrue(active.stackLimits().get(pick)==1,"registry import");
        h.assertTrue(active.definition(absent)==Evidence.UNSUPPORTED,"unsupported");
        h.assertTrue(active.harvest().size()==3,"unexpected loot profile "+active.harvest());
        var dirt=new Ref(Kind.ITEM,"minecraft:dirt");
        var test=new Fundamentals();
        test.publish(manager,List.of(dirt),VanillaHarvest.DEFINITIONS);
        var verified=test.forResources(manager);
        test.publish(manager,List.of(dirt),VanillaHarvest.DEFINITIONS);
        h.assertTrue(verified.harvest().size()==1 && test.forResources(manager)==verified,"unstable semantics");
        try {
            var changed=new java.io.ByteArrayInputStream("{\"pools\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            h.assertTrue(!VanillaHarvest.DEFINITIONS.get(1).matches(changed),"changed loot accepted");
        } catch(java.io.IOException ex) { throw new AssertionError(ex); }
        test.publish(manager,List.of(dirt),List.of());
        h.assertTrue(test.forResources(manager).harvest().isEmpty() && test.forResources(manager).revision()>verified.revision(),
                "stale prediction");
        var copy=new Fundamentals();
        copy.publish(manager,List.of(pick));
        var before=copy.forResources(manager);
        try {
            copy.publish(manager,List.of(new Ref(Kind.ITEM,"minecraft:apple"),absent));
            h.fail("bad catalog accepted");
        } catch (IllegalArgumentException expected) {
            h.assertTrue(before==copy.forResources(manager),"mixed revisions");
        }
        try { copy.publish(manager,List.of()); h.fail("empty FKB"); }
        catch(IllegalArgumentException expected) { h.assertTrue(copy.forResources(manager)==before,"empty replaced valid"); }
        copy.publish(manager,List.of(new Ref(Kind.ITEM,"minecraft:apple")));
        h.assertTrue(copy.forResources(manager).revision()==2 && before.stackLimits().size()==1,"old snapshot");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void invalidKnowledge(GameTestHelper h) {
        for (String s:List.of("{}", "{", "{\"items\":[],\"version\":2}",
                "{\"version\":1,\"version\":1,\"items\":[]}",
                "{\"version\":1,\"items\":[\"a:b\",\"a:b\"]}", " ".repeat(16385))) {
            try {
                Fundamentals.parse(new java.io.ByteArrayInputStream(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                h.fail("bad schema");
            } catch (java.io.IOException | IllegalArgumentException | IllegalStateException expected) {
                // rejected before publication
            }
        }
        h.succeed();
    }

    @GameTest(template="lab")
    public static void dataOwner(GameTestHelper h) {
        var server=h.getLevel().getServer();
        var owner=server.getServerResources().managers();
        var other=new net.minecraft.server.ReloadableServerResources(server.registryAccess(),
                h.getLevel().enabledFeatures(),net.minecraft.commands.Commands.CommandSelection.INTEGRATED,2);
        var fkb=new Fundamentals();
        var apple=new Ref(Kind.ITEM,"minecraft:apple");
        fkb.publish(owner,List.of(apple));
        var previous=fkb.active(server);
        try { fkb.forResources(other); h.fail("borrowed a catalog"); }
        catch(IllegalStateException expected) { /* no implicit fallback */ }
        fkb.publish(other,List.of(new Ref(Kind.ITEM,"minecraft:stone")));
        h.assertTrue(fkb.active(server)==previous && !fkb.forResources(other).stackLimits().containsKey(apple),"crossed owners");
        fkb.stopped(server);
        try { fkb.active(server); h.fail("retained stopped world"); }
        catch(IllegalStateException expected) { h.assertTrue(fkb.forResources(other).revision()==2,"removed another world"); }
        h.succeed();
    }
}

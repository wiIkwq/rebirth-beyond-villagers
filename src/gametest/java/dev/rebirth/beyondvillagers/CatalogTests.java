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
        var manager=h.getLevel().getServer().getResourceManager();
        var active=RebirthBeyondVillagers.FKB.forResources(manager);
        var pick=new Ref(Kind.ITEM,"minecraft:iron_pickaxe");
        var absent=new Ref(Kind.ITEM,"rebirth_beyond_villagers:missing");
        h.assertTrue(active.stackLimits().get(pick)==1,"registry import");
        h.assertTrue(active.definition(absent)==Evidence.UNSUPPORTED,"unsupported");
        var copy=new Fundamentals();
        copy.apply(List.of(pick),manager,null);
        var before=copy.forResources(manager);
        try {
            copy.apply(List.of(new Ref(Kind.ITEM,"minecraft:apple"),absent),manager,null);
            h.fail("bad catalog accepted");
        } catch (IllegalArgumentException expected) {
            h.assertTrue(before==copy.forResources(manager),"mixed revisions");
        }
        copy.apply(List.of(),manager,null);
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
}

package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.Kind;
import dev.rebirth.beyondvillagers.foundation.Rcm.Ref;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/** Dedicated lab only. Start with an empty pack, then reload changed and invalid inputs. */
final class IntegrityTrial {
    private static final Ref DIRT=new Ref(Kind.BLOCK,"minecraft:dirt");
    private static CompletableFuture<Void> reload;
    private static Fundamentals.Catalog previous;

    static void clock(ServerLevel level,int tick,BlockPos base) {
        if(tick<40 || !level.hasChunkAt(base)) return;
        var villagers=level.getEntitiesOfClass(Villager.class,new AABB(base).inflate(7));
        if(villagers.isEmpty()) return;
        Lab.require(villagers.size()==1,"one resident");
        var v=villagers.get(0);
        var before=v.getPersistentData().copy();
        Lab.require(!WorldClock.available(level.getServer()),"adopted world");
        Lab.require(Residents.enable(v)==null && !Residents.active.containsKey(v.getUUID()),"activated");
        Lab.require(v.getPersistentData().equals(before),"rewrote memory");
        Lab.require(v.getInventory().countItem(Items.OAK_LOG)==2,"changed stock");
        Lab.finish(level,"clock rejected active=false nbt=unchanged stock=2");
    }

    static void loot(ServerLevel level,int tick) {
        if(tick<40 || reload!=null && !reload.isDone()) return;
        var server=level.getServer();
        var book=RebirthBeyondVillagers.FKB.active(server);
        if(reload==null) {
            Lab.require(book.harvest().size()==3 && book.harvest().containsKey(DIRT),"vanilla baseline");
            writeFixture("minecraft/loot_tables/blocks/dirt.json","{\"type\":\"minecraft:block\",\"pools\":[]}");
        } else if(previous.harvest().size()==3) {
            Lab.require(!reload.isCompletedExceptionally() && book.revision()!=previous.revision()
                    && book.harvest().size()==2 && !book.harvest().containsKey(DIRT),"stale forecast");
            writeFixture("rebirth_beyond_villagers/fkb/catalog.json","{}");
        } else {
            Lab.require(reload.isCompletedExceptionally() && book==previous,"published invalid catalog");
            Lab.finish(level,"loot baseline=3 changed=2 dirt=unsupported failed_reload_retained=true");
            return;
        }
        previous=book;
        reload=server.reloadResources(server.getPackRepository().getSelectedIds());
    }

    private static void writeFixture(String file,String json) {
        var root=Path.of("world/datapacks/integrity");
        Lab.require(Files.isRegularFile(root.resolve(".fixture")),"missing disposable pack");
        var path=root.resolve("data").resolve(file);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path,json,StandardOpenOption.CREATE_NEW);
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }
}

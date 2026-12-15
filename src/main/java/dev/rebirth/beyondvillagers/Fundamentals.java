package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Harvest;
import com.google.gson.stream.*;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.registries.ForgeRegistries;

/** Server pack supplies static definitions. It cannot grant executable capabilities. */
final class Fundamentals {
    private static final ResourceLocation FILE = ResourceLocation.tryBuild(RebirthBeyondVillagers.ID,"fkb/catalog.json");
    record Catalog(long revision, Map<Ref,Integer> stackLimits,Map<Ref,Harvest> harvest,Set<String> recipes) {
        Catalog { stackLimits=Map.copyOf(stackLimits); harvest=Map.copyOf(harvest); recipes=Set.copyOf(recipes); }
        Evidence definition(Ref id) {
            return stackLimits.containsKey(id) ? Evidence.OBSERVED : Evidence.UNSUPPORTED;
        }
    }
    // Creating a world replaces the file reader but retains the loaded server data.
    // Values never reference keys. Abandoned previews and failed reloads can be collected.
    private final Map<ReloadableServerResources,Catalog> versions=new WeakHashMap<>();
    private long revision;

    private record Prepared(List<Ref> items,List<VanillaHarvest> harvest) {}

    void register(AddReloadListenerEvent event) {
        var owner=event.getServerResources();
        event.addListener(new SimplePreparableReloadListener<Prepared>() {
            @Override protected Prepared prepare(ResourceManager files,ProfilerFiller profiler) {
                try (var stream=files.open(FILE)) { return new Prepared(parse(stream),VanillaHarvest.verified(files)); }
                catch (IOException e) { throw new UncheckedIOException("Unable to load "+FILE,e); }
            }
            @Override protected void apply(Prepared ids,ResourceManager files,ProfilerFiller profiler) {
                publish(owner,ids.items(),ids.harvest());
            }
        });
    }

    Catalog active(MinecraftServer server) {
        return forResources(server.getServerResources().managers());
    }

    synchronized void stopped(MinecraftServer server) {
        versions.remove(server.getServerResources().managers());
    }

    synchronized Catalog forResources(ReloadableServerResources active) {
        var catalog=versions.get(active);
        if (catalog==null) throw new IllegalStateException("Missing validated FKB for active server data: "+FILE);
        return catalog;
    }

    static List<Ref> parse(InputStream input) throws IOException {
        byte[] bytes=input.readNBytes(16385);
        if (bytes.length>16384) throw new IOException("FKB size bound");
        var items=new LinkedHashSet<Ref>();
        var fields=new HashSet<String>();
        try (var r=new JsonReader(new StringReader(new String(bytes,StandardCharsets.UTF_8)))) {
            r.beginObject();
            while (r.hasNext()) {
                var field=r.nextName();
                if (!fields.add(field)) throw new IOException("Duplicate field");
                switch(field) {
                    case "version" -> {
                        if (r.peek()!=JsonToken.NUMBER || r.nextInt()!=1) throw new IOException("FKB version");
                    }
                    case "items" -> {
                        r.beginArray();
                        while (r.hasNext()) {
                            if (r.peek()!=JsonToken.STRING || items.size()>=256 ||
                                    !items.add(new Ref(Kind.ITEM,r.nextString()))) throw new IOException("FKB item");
                        }
                        r.endArray();
                    }
                    default -> throw new IOException("Unknown FKB field");
                }
            }
            r.endObject();
            if (fields.size()!=2 || r.peek()!=JsonToken.END_DOCUMENT) throw new IOException("FKB schema");
            return List.copyOf(items);
        }
    }

    synchronized void publish(ReloadableServerResources owner,List<Ref> ids) {
        publish(owner,ids,List.of());
    }

    synchronized void publish(ReloadableServerResources owner,List<Ref> ids,List<VanillaHarvest> verified) {
        Objects.requireNonNull(owner);
        if(ids.isEmpty()) throw new IllegalArgumentException("Required FKB has no definitions");
        var limits=new HashMap<Ref,Integer>();
        for (var id:ids) {
            id.require(Kind.ITEM);
            var key=ResourceLocation.tryParse(id.key());
            if (key==null || !ForgeRegistries.ITEMS.containsKey(key)) throw new IllegalArgumentException("Missing "+id);
            var item=Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(key));
            if (limits.put(id,item.getMaxStackSize())!=null) throw new IllegalArgumentException("Duplicate "+id);
        }
        var rules=new HashMap<Ref,Harvest>();
        for(var prediction:verified) {
            String name=prediction.name();
            var block=new Ref(Kind.BLOCK,"minecraft:"+name);
            var item=new Ref(Kind.ITEM,"minecraft:"+prediction.output());
            if(!limits.containsKey(item)) continue;
            var b=Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(ResourceLocation.tryParse(block.key())));
            var tool=b.defaultBlockState().requiresCorrectToolForDrops()?new Ref(Kind.ITEM,"minecraft:iron_pickaxe"):null;
            if(tool!=null && !limits.containsKey(tool)) continue;
            rules.put(block,new Harvest(block,item,tool,prediction.ticks()));
        }
        var recipes=new TreeSet<String>();
        for(var id:List.of("oak_planks","iron_pickaxe","furnace"))
            owner.getRecipeManager().byKey(ResourceLocation.tryParse("minecraft:"+id))
                    .ifPresent(recipe->recipes.add(recipe.getId().toString()));
        var old=versions.get(owner);
        if(old!=null && old.stackLimits.equals(limits) && old.harvest.equals(rules) && old.recipes.equals(recipes)) return;
        var next=new Catalog(Math.incrementExact(revision),limits,rules,recipes);
        versions.put(owner,next);
        revision=next.revision();
    }
}

package dev.rebirth.beyondvillagers;

import java.io.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Static predictions for audited 1.20.1 tables. Never a block-breaking permission. */
record VanillaHarvest(String name,String output,int ticks,String digest) {
    static final List<VanillaHarvest> DEFINITIONS=List.of(
        new VanillaHarvest("stone","cobblestone",8,"934ee4d1e7997ef36c5f9cf3e15398ffdaef088e526d7d8b09051bc3b8fb10a9"),
        new VanillaHarvest("dirt","dirt",15,"9222e5df0ffbb258af7ad3c42a563b432d46bdaf398bf505eccd1df89db24d25"),
        new VanillaHarvest("oak_log","oak_log",60,"73d2b883a075328225ff657f54b9f3ebd8f38c5c5a3806b8673498eb2985c5df"));

    boolean matches(InputStream stream) throws IOException {
        var bytes=stream.readNBytes(16385);
        return bytes.length<=16384 && HexFormat.of().formatHex(GuardFile.digest().digest(bytes)).equals(digest);
    }
    static List<VanillaHarvest> verified(ResourceManager files) throws IOException {
        var allowed=new ArrayList<VanillaHarvest>();
        for(var rule:DEFINITIONS) {
            var file=files.getResource(ResourceLocation.tryParse("minecraft:loot_tables/blocks/"+rule.name+".json"));
            if(file.isPresent()) try(var stream=file.get().open()) {
                if(rule.matches(stream)) allowed.add(rule);
            }
        }
        return List.copyOf(allowed);
    }
}

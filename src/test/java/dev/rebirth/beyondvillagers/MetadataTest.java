package dev.rebirth.beyondvillagers;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class MetadataTest {
    @Test void forgeIdMatchesEntryPoint() throws Exception {
        try (var input = getClass().getResourceAsStream("/META-INF/mods.toml")) {
            assertNotNull(input);
            String metadata = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(metadata.contains("modId=\"" + RebirthBeyondVillagers.ID + "\""));
            assertFalse(metadata.contains("${"));
        }
    }
}

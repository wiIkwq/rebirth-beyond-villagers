package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class IntentTest {
    @Test void corruptedOrUnavailable(@TempDir Path dir) throws Exception {
        var intent=new Intent(new AgentId(UUID.randomUUID(),UUID.randomUUID()),UUID.randomUUID());
        var path=dir.resolve("intent");
        assertThrows(IOException.class, () -> intent.reserve(dir.resolve("missing/intent")));
        assertEquals(Intent.Admission.NEW,intent.reserve(path));
        assertEquals(intent,Intent.recover(path));
        Files.writeString(path,"v1 corrupt");
        assertThrows(IOException.class, () -> Intent.recover(path));
        assertEquals(Intent.Admission.NEEDS_RECONCILIATION,intent.reserve(path));
        assertEquals("v1 corrupt",Files.readString(path));
    }
}

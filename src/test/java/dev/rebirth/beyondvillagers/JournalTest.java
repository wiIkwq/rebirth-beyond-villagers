package dev.rebirth.beyondvillagers;

import java.nio.file.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class JournalTest {
    @TempDir Path folder;

    @Test void cannotAdoptOrRecreateMarker() throws IOException {
        Path path=folder.resolve("a.pending");
        var journal=new OperationGuard.Journal();
        var intent=journal.append(path,"intent");
        assertTrue(journal.append(path,"close").join());
        assertTrue(intent.join());
        assertFalse(new OperationGuard.Journal().append(path,"retry").join());
        assertEquals("intent\nclose\n",Files.readString(path));
        Files.delete(path);
        assertFalse(journal.append(path,"new").join());
        assertFalse(Files.exists(path));
    }

    @Test void failedWriteLatchesAndCannotBeClearedByLaterSuccess() throws IOException {
        Path path=Files.createDirectory(folder.resolve("a.pending"));
        var journal=new OperationGuard.Journal();
        assertFalse(journal.append(path,"intent").join());
        Files.delete(path);
        assertFalse(journal.append(path,"retry").join());
        assertFalse(Files.exists(path));
    }

    @Test void noCompactionOrDeletionAtLimit() throws IOException {
        Path path=folder.resolve("a.pending");
        var journal=new OperationGuard.Journal();
        assertTrue(journal.append(path,"intent").join());
        Files.write(path,new byte[1048576],StandardOpenOption.APPEND);
        assertFalse(journal.append(path,"close").join());
        assertEquals(1048583,Files.size(path));
        assertFalse(new OperationGuard.Journal().append(path,"retry").join());
    }
}

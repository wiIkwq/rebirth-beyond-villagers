package dev.rebirth.beyondvillagers;

import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;

/** Single-operation fixture, deliberately fail closed. Invoke on the I/O worker only. */
record Intent(AgentId owner, UUID operation) {
    enum Admission { NEW, NEEDS_RECONCILIATION }

    Admission reserve(Path path) throws IOException {
        String value="v1 "+owner.world()+" "+owner.id()+" "+operation;
        try {
            Files.writeString(path,value,StandardOpenOption.CREATE_NEW,StandardOpenOption.SYNC);
            return Admission.NEW;
        } catch (FileAlreadyExistsException existing) {
            return Admission.NEEDS_RECONCILIATION;
        }
    }

    static Intent recover(Path path) throws IOException {
        try (InputStream input=Files.newInputStream(path)) {
            byte[] data=input.readNBytes(161);
            if (data.length>160) throw new IOException("Oversized intent");
            String[] fields=new String(data,java.nio.charset.StandardCharsets.US_ASCII).split(" ",-1);
            if (fields.length!=4 || !fields[0].equals("v1")) throw new IOException("Invalid intent");
            try {
                return new Intent(new AgentId(UUID.fromString(fields[1]),UUID.fromString(fields[2])),
                        UUID.fromString(fields[3]));
            } catch (IllegalArgumentException ex) { throw new IOException(ex); }
        }
    }
}

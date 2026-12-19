package dev.rebirth.beyondvillagers;

import java.nio.file.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class JournalTest {
    @TempDir Path folder;

    @Test void intentAloneDoesNotFitLifecycle() throws IOException {
        String op=java.util.UUID.randomUUID().toString();
        String intent="3 INTENT world/agent/dim goal "+op+" 1 dim/item 0 inventory PICKUP_ITEM minecraft:oak_log\n";
        Path file=folder.resolve("edge.pending");
        Files.writeString(file,"x".repeat((1<<20)-intent.length()-1)+"\n");
        long before=Files.size(file);
        boolean began=GuardFile.write(file,false,intent,null);
        boolean finished=began && GuardFile.write(file,false,"UNCERTAIN "+op+" inventory OUTCOME_UNCERTAIN\n",null);
        assertFalse(began,"INTENT="+began+" UNCERTAIN="+finished+" bytes="+Files.size(file));
        assertEquals(before,Files.size(file));
    }

    @Test void reserveCoversWorstOutcomeAndSeal() throws IOException {
        String id=java.util.UUID.randomUUID().toString(), hash="1".repeat(64);
        String intent="3 INTENT w/a/d goal "+id+" 1 dim/item 0 "+hash+" PICKUP_ITEM minecraft:oak_log\n";
        Path file=folder.resolve("exact.pending");
        String prefix="x".repeat(GuardFile.LIMIT-GuardFile.required(intent)-1)+"\n";
        Files.writeString(file,prefix);
        assertTrue(GuardFile.write(file,false,intent,null));
        String outcome="UNCERTAIN "+id+" "+hash+" OUTCOME_UNCERTAIN\n";
        assertTrue(GuardFile.write(file,false,outcome,null));
        // Measure the reserved tail without ever sealing an uncertain history.
        assertEquals(GuardFile.size("SEALED w/a/d "+id+" "+hash+" "+hash+"\n"),GuardFile.LIMIT-Files.size(file));
        assertFalse(GuardFile.review(file,new GuardFile.Snapshot("w/a/d",id,hash)).clean());
    }

    @Test void lateOwnerWithinOneSession() throws Exception {
        var path=folder.resolve("reload.pending");
        var old=new OperationGuard.Journal();
        assertTrue(old.append(path,"intent").join());
        old.retire();
        Files.writeString(path,"new lifetime\n");
        assertFalse(old.append(path,"late").join());
        assertEquals("new lifetime\n",Files.readString(path));
    }

    @Test void samePathCannotAdoptLateAppend() throws Exception {
        var path=folder.resolve("same.pending");
        var old=new OperationGuard.Journal();
        assertTrue(old.append(path,"intent").join());
        OperationGuard.reset();
        // Simulate a different checkpoint already published in this directory.
        Files.writeString(path,"next generation\n");
        assertFalse(old.append(path,"late close").join());
        assertEquals("next generation\n",Files.readString(path));
    }

    @Test void delayedWriteStaysInItsWorld() throws Exception {
        var first=Files.createDirectory(folder.resolve("first")).resolve("same.pending");
        var second=Files.createDirectory(folder.resolve("second")).resolve("same.pending");
        var blocked=new java.util.concurrent.CompletableFuture<Void>();
        var old=new OperationGuard.Journal();
        var late=blocked.thenCompose(v->old.append(first,"old"));
        var fresh=new OperationGuard.Journal();
        assertTrue(fresh.append(second,"new").join());
        blocked.complete(null);
        assertTrue(late.join());
        assertEquals("new\n",Files.readString(second));
        assertEquals("old\n",Files.readString(first));
    }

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

    @Test void oversizeFirstRecordCannotBypassLimit() {
        var path=folder.resolve("overflow.pending");
        assertFalse(GuardFile.write(path,true,"x".repeat((1<<20)+1),null));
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

    @Test void fullJournalKeepsEveryUnsealedTail() throws IOException {
        String id=java.util.UUID.randomUUID().toString();
        String intent="3 INTENT world/agent/dim goal "+id+" 1 dim/item 0 inventory PICKUP_ITEM minecraft:oak_log\n";
        var owner=new GuardFile.Snapshot("world/agent/dim","nonce","inventory");
        for(String state:java.util.List.of("OPEN","CLOSED","UNCERTAIN")) {
            Path file=folder.resolve(state+".pending");
            String tail=intent+switch(state) {
                case "CLOSED" -> "CLOSED "+id+" inventory COMPLETED\n";
                case "UNCERTAIN" -> "UNCERTAIN "+id+" inventory OUTCOME_UNCERTAIN\n";
                default -> "";
            };
            String full="x".repeat((1<<20)-tail.length()-1)+"\n"+tail;
            Files.writeString(file,full);
            var review=GuardFile.review(file,owner);
            assertFalse(review.clean());
            assertTrue(review.summary().startsWith(state+" "),review.summary());
            assertFalse(GuardFile.write(file,false,"more\n",null));
            assertFalse(GuardFile.checkpoint(file,owner,GuardFile.hash(full)));
            assertFalse(GuardFile.write(file,true,"retry\n",owner));
            assertEquals(full,Files.readString(file));
        }
    }

    @Test void onlyMatchingSealedHistoryAdmitsNewIntent() throws IOException {
        var file=folder.resolve("a.pending");
        var state=new GuardFile.Snapshot("world/agent/dim","nonce","inventory");
        String history="intent\nclose\n";
        Files.writeString(file,history);
        assertFalse(GuardFile.checkpoint(file,state,"wrong"));
        assertFalse(GuardFile.review(file,state).clean());
        assertTrue(GuardFile.checkpoint(file,state,GuardFile.hash(history)));
        assertTrue(GuardFile.review(file,state).clean());
        var saved=Files.readString(file);
        for(var other:java.util.List.of(new GuardFile.Snapshot("other","nonce","inventory"),
                new GuardFile.Snapshot("world/agent/dim","old","inventory"),
                new GuardFile.Snapshot("world/agent/dim","nonce","changed"))) {
            assertFalse(GuardFile.write(file,true,"bad\n",other));
            assertEquals(saved,Files.readString(file));
        }
        Files.writeString(file,saved.replace("intent","altered"));
        assertFalse(GuardFile.write(file,true,"bad\n",state));
        Files.writeString(file,saved);
        assertTrue(GuardFile.write(file,true,"fresh\n",state));
        assertEquals("fresh\n",Files.readString(file));
        assertFalse(GuardFile.write(file,true,"replay\n",state));
    }

    @Test void ambiguousInventoryMatchIsNotACommit() throws IOException {
        var file=folder.resolve("a.pending");
        var state=new GuardFile.Snapshot("world/agent/dim","","inventory");
        String id=java.util.UUID.randomUUID().toString();
        String intent="3 INTENT world/agent/dim goal "+id+" 1 dim/item 0 inventory PICKUP_ITEM minecraft:oak_log\n";
        Files.writeString(file,intent+"UNCERTAIN "+id+" inventory OUTCOME_UNCERTAIN\n");
        var review=GuardFile.review(file,state);
        assertTrue(review.summary().contains("inventory_before=match after=match"));
        assertFalse(review.clean());
        assertFalse(GuardFile.write(file,true,"retry\n",state));
        Files.writeString(file,"2 INTENT old\nCLOSED old\n");
        assertFalse(GuardFile.review(file,state).clean());
        assertFalse(GuardFile.write(file,true,"retry\n",state));
        Files.writeString(file,intent.strip());
        assertEquals("TRUNCATED",GuardFile.review(file,state).summary());
    }
}

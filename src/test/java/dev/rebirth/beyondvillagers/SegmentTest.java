package dev.rebirth.beyondvillagers;

import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SegmentTest {
    @TempDir Path folder;
    private static final String owner="world/agent/dim";
    private static final String bag="a".repeat(64);
    private static final GuardFile.Snapshot fresh=new GuardFile.Snapshot(owner,"",bag);
    private static final GuardFile.Snapshot saved=new GuardFile.Snapshot(owner,UUID.randomUUID().toString(),bag);

    static String intent(String op,int pad) {
        return "3 INTENT "+owner+" goal "+op+" 1 dim/item 0 "+bag+" PICKUP_ITEM minecraft:oak_log"+"x".repeat(pad)+"\n";
    }
    static void pair(GuardFile.Cursor cursor,Path path,boolean first,GuardFile.Snapshot proof,int pad) {
        String id=UUID.randomUUID().toString();
        assertTrue(cursor.append(path,first,intent(id,pad),proof));
        assertTrue(cursor.append(path,false,"CLOSED "+id+" "+bag+" COMPLETED\n",proof));
    }
    @Test void verifyEveryAncestorAndRejectOrphans() throws Exception {
        Path path=folder.resolve("a.pending"), root=folder.resolve("a.pending.seg.0"), second=folder.resolve("a.pending.seg.1");
        var cursor=new GuardFile.Cursor();
        for(int i=0;i<3;i++) pair(cursor,path,i==0,fresh,600000);
        assertTrue(GuardFile.checkpoint(path,saved,cursor.fingerprint()));
        String first=Files.readString(root), next=Files.readString(second);
        assertTrue(GuardFile.review(path,saved).clean());
        Files.delete(root);
        assertFalse(GuardFile.review(path,saved).clean());
        for(String replacement:new String[]{next,first.substring(0,100),first.replace("oak_log","oak_fog")}) {
            Files.writeString(root,replacement);
            assertFalse(GuardFile.review(path,saved).clean());
        }
        Files.writeString(second,first);
        Files.writeString(root,next);
        assertFalse(GuardFile.review(path,saved).clean());
        Files.writeString(second,next);
        Files.writeString(root,first);
        assertTrue(GuardFile.review(path,saved).clean());
        for(String orphan:new String[]{"a.pending.seg.2","a.pending.next","a.pending.seg.40"}) {
            var temp=folder.resolve(orphan);
            Files.copy(path,temp);
            assertFalse(GuardFile.review(path,saved).clean());
            assertFalse(new GuardFile.Cursor().append(path,true,intent(UUID.randomUUID().toString(),0),saved));
            Files.delete(temp);
        }
        var resumed=new GuardFile.Cursor();
        var prior=Files.readString(path);
        pair(resumed,path,true,saved,0);
        assertEquals(prior,Files.readString(folder.resolve("a.pending.seg.2")));
        assertFalse(GuardFile.review(path,saved).clean());
        assertTrue(GuardFile.checkpoint(path,saved,resumed.fingerprint()));
        assertTrue(GuardFile.review(path,saved).clean());
    }

    @Test void storagePressureAndFairShare() {
        long reserve=JournalSpace.EMERGENCY, mib=GuardFile.LIMIT;
        var full=new JournalSpace.Usage(reserve,8192*mib,0,0,1);
        assertFalse(full.permits(512,false));
        assertTrue(full.permits(512,true));
        assertFalse(new JournalSpace.Usage(0,8192*mib,0,0,1).permits(1,true));
        // World allowance 64 MiB, 64 owners get up to 8 MiB each.
        long free=reserve+1024*mib;
        assertFalse(new JournalSpace.Usage(free,8192*mib,64*mib,0,64).permits(1,false));
        assertFalse(new JournalSpace.Usage(free,8192*mib,32*mib,8*mib,64).permits(1,false));
        assertTrue(new JournalSpace.Usage(free,8192*mib,32*mib,8*mib,4).permits(mib,false));
        assertTrue(new JournalSpace.Usage(free,8192*mib,32*mib,mib,64).permits(mib,false));
    }

    @Test void custodyCannotBeReplayedOrDerivedFromLegacyTail() throws Exception {
        Path path=folder.resolve("loan.pending");
        UUID operation=UUID.randomUUID();
        String start=intent(operation.toString(),0).replace("PICKUP_ITEM","BREAK_BLOCK");
        String evidence="retained actual object";
        String digest=GuardFile.hash(evidence);
        var cursor=new GuardFile.Cursor();
        assertTrue(cursor.append(path,true,start,fresh));
        var request=new GuardFile.Transfer(UUID.randomUUID(),operation,owner,digest,bag,"[1,2]");
        assertFalse(GuardFile.transfer(path,request,null));
        assertTrue(cursor.append(path,false,"UNCERTAIN "+operation+" "+bag+" "+digest+" OUTCOME_UNCERTAIN\n",fresh,evidence));
        String before=Files.readString(path);
        assertFalse(GuardFile.checkpoint(path,saved,cursor.fingerprint()));
        var side=folder.resolve("loan.pending-custody");
        Files.writeString(side,"corrupt");
        assertFalse(GuardFile.transfer(path,request,null));
        Files.writeString(side,evidence);
        Files.writeString(path,before.replace("goal","coal"));
        assertFalse(GuardFile.transfer(path,request,null));
        Files.writeString(path,before.replace(" "+digest+"."+GuardFile.hash(start+bag+digest),""));
        assertFalse(GuardFile.transfer(path,request,null));
        Files.writeString(path,before);
        for(var wrong:java.util.List.of(
                new GuardFile.Transfer(request.id(),UUID.randomUUID(),owner,digest,bag,"[1,2]"),
                new GuardFile.Transfer(request.id(),operation,"other",digest,bag,"[1,2]"),
                new GuardFile.Transfer(request.id(),operation,owner,bag,bag,"[1,2]")))
            assertFalse(GuardFile.transfer(path,wrong,null));
        assertTrue(GuardFile.transfer(path,request,null));
        assertFalse(GuardFile.transfer(path,request,null));
        assertTrue(GuardFile.transfer(path,request,request.result(true,bag)));
        assertFalse(GuardFile.transfer(path,request,null));
        assertFalse(GuardFile.transfer(path,request,request.result(true,bag)));
        assertTrue(Files.readString(path).startsWith(before));
        assertFalse(GuardFile.review(path,saved).clean());
    }

    @Test void cannotSealDuplicateMismatchOrOpenTail() throws Exception {
        Path path=folder.resolve("unsafe.pending");
        String op=UUID.randomUUID().toString(), start=intent(op,0);
        String end="CLOSED "+op+" "+bag+" COMPLETED\n";
        for(String history:java.util.List.of(start+end+start, start+end+start+end,
                start+end.replace(op,"other"),start+end.replace("COMPLETED","OUTCOME_UNCERTAIN"))) {
            Files.writeString(path,history);
            assertFalse(GuardFile.checkpoint(path,saved,GuardFile.hash(history)));
            assertEquals(history,Files.readString(path));
        }
    }

    @Test void onlyOneSuccessorCanPublish() throws Exception {
        Path path=folder.resolve("race.pending");
        var old=new GuardFile.Cursor();
        pair(old,path,true,fresh,0);
        assertTrue(GuardFile.checkpoint(path,saved,old.fingerprint()));
        var parent=Files.readString(path);
        var gate=new java.util.concurrent.CompletableFuture<Void>();
        java.util.function.Function<Void,Boolean> publish=ignored->
                new GuardFile.Cursor().append(path,true,intent(UUID.randomUUID().toString(),0),saved);
        var a=gate.thenApplyAsync(publish);
        var b=gate.thenApplyAsync(publish);
        gate.complete(null);
        assertNotEquals(a.join(),b.join());
        assertEquals(parent,Files.readString(folder.resolve("race.pending.seg.0")));
        assertFalse(GuardFile.review(path,saved).clean());
        assertFalse(Files.exists(folder.resolve("race.pending.seg.1")));
    }

    @Test void rejectRepeatedIssueInActiveSegment() throws Exception {
        Path path=folder.resolve("duplicate.pending");
        String op=UUID.randomUUID().toString();
        var cursor=new GuardFile.Cursor();
        assertTrue(cursor.append(path,true,intent(op,0),fresh));
        assertTrue(cursor.append(path,false,"CLOSED "+op+" "+bag+" COMPLETED\n",fresh));
        var previous=Files.readString(path);
        assertFalse(cursor.append(path,false,intent(op,0),fresh));
        assertEquals(previous,Files.readString(path));
    }

    @Test void fingerprintAndOutcomeFences() throws Exception {
        var path=folder.resolve("x.pending");
        var cursor=new GuardFile.Cursor();
        var id=UUID.randomUUID().toString();
        assertTrue(cursor.append(path,true,intent(id,1),fresh));
        assertFalse(cursor.append(path,false,intent(id,1),fresh));
        assertFalse(cursor.append(path,false,"CLOSED other "+bag+" COMPLETED\n",fresh));
        Files.writeString(path,Files.readString(path).replace("goal","coal"));
        assertFalse(cursor.append(path,false,"CLOSED "+id+" "+bag+" COMPLETED\n",fresh));
        assertFalse(GuardFile.checkpoint(path,saved,cursor.fingerprint()));
    }
}

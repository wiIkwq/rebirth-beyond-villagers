package dev.rebirth.beyondvillagers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;
import java.util.UUID;
import static java.nio.file.StandardOpenOption.*;

/** File side only. A seal permits a new intent, never a replay or an inventory repair. */
final class GuardFile {
    static final int LIMIT=1<<20;
    static int size(String line) { return line.getBytes(StandardCharsets.UTF_8).length; }

    // One outstanding operation per owner. The result and shutdown seal can never
    // be crowded out by another intent in this segment.
    static int required(String line) {
        if(!line.startsWith("3 INTENT ")) return size(line);
        var fields=line.split(" ",5);
        if(fields.length!=5) return Integer.MAX_VALUE;
        var uuid=new UUID(0,0).toString();
        var hash="0".repeat(64);
        int terminal=size("UNCERTAIN "+uuid+" "+hash+" OUTCOME_UNCERTAIN\n");
        int checkpoint=size(seal("",new Snapshot(fields[2],uuid,hash)));
        return Math.addExact(size(line),terminal+checkpoint);
    }
    record Snapshot(String owner,String token,String inventory) {}
    record Review(boolean clean,String summary) {}
    private GuardFile() {}

    static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    static String hash(String text) {
        return HexFormat.of().formatHex(digest().digest(text.getBytes(StandardCharsets.UTF_8)));
    }
    private static String read(Path path) throws IOException {
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw new IOException("not a regular journal");
        try(var stream=Files.newInputStream(path,READ,LinkOption.NOFOLLOW_LINKS)) {
            byte[] data=stream.readNBytes(LIMIT+1);
            if(data.length>LIMIT) throw new IOException("journal limit");
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString();
        }
    }
    private static String seal(String history,Snapshot snapshot) {
        return "SEALED "+snapshot.owner+" "+snapshot.token+" "+snapshot.inventory+" "+hash(history)+"\n";
    }
    static Review review(Path path,Snapshot now) {
        try {
            if(Files.notExists(path) && now.token.isEmpty()) return new Review(false,"NO_JOURNAL");
            var text=read(path);
            if(!text.endsWith("\n")) return new Review(false,"TRUNCATED");
            int start=text.lastIndexOf("SEALED ");
            if(start>0) {
                var expected=seal(text.substring(0,start),now);
                boolean verified=!now.token.isEmpty() && text.substring(start).equals(expected);
                return new Review(verified,verified?"CLEAN_MATCH":"CHECKPOINT_MISMATCH");
            }
            var lines=text.split("\n");
            if(lines.length==0) return new Review(false,"INVALID");
            var last=lines[lines.length-1];
            boolean open=last.startsWith("3 INTENT ");
            var fields=lines[open?lines.length-1:Math.max(0,lines.length-2)].split(" ");
            if(fields.length==0 || !fields[0].equals("3")) return new Review(false,"LEGACY_OR_INVALID");
            if(fields.length!=11 || !fields[2].equals(now.owner)) return new Review(false,"OWNER_OR_FORMAT_MISMATCH");
            var end=last.split(" ");
            if(end.length==0) return new Review(false,"INVALID");
            String before=now.inventory.equals(fields[8])?"match":"different";
            String after=!open && end.length==4 && end[1].equals(fields[4])?
                    (now.inventory.equals(end[2])?"match":"different"):"unknown";
            long at=Long.parseLong(fields[7]);
            String point=(at>>38)+","+(at<<52>>52)+","+(at<<26>>38);
            return new Review(false,(open?"OPEN":end[0])+" "+UUID.fromString(fields[4])+" "+fields[9]+" "+fields[10]
                    +" @"+point+" inventory_before="+before+" after="+after+" SAVE_UNPROVEN");
        } catch(IOException | SecurityException | IllegalArgumentException e) { return new Review(false,"UNREADABLE"); }
    }
    static boolean write(Path path,boolean first,String line,Snapshot previous) {
        try {
            int bytes=required(line);
            if(bytes>LIMIT) return false;
            if(first) {
                Files.createDirectories(path.getParent());
                if(previous!=null && !previous.token.isEmpty()) {
                    if(!review(path,previous).clean) return false;
                    // No delete/create gap. Loss of atomic rename support closes admission.
                    Path temp=path.resolveSibling(path.getFileName()+"."+UUID.randomUUID()+".tmp");
                    Files.writeString(temp,line,CREATE_NEW,SYNC);
                    Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    return true;
                }
            } else if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                    || Files.size(path)>LIMIT-bytes) return false;
            Files.writeString(path,line,first?CREATE_NEW:APPEND,SYNC,LinkOption.NOFOLLOW_LINKS);
            return true;
        } catch(IOException | SecurityException e) { return false; }
    }
    static boolean checkpoint(Path path,Snapshot saved,String digest) {
        try {
            String history=read(path);
            if(!hash(history).equals(digest) || saved.token.isEmpty()) return false;
            return write(path,false,seal(history,saved),null);
        } catch(IOException | SecurityException e) { return false; }
    }
}

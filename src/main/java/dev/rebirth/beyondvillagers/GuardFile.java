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
    private static Path part(Path path,long generation) {
        return path.resolveSibling(path.getFileName()+".seg."+generation);
    }

    private static long ancestors(Path path) throws IOException {
        if(Files.notExists(path.getParent())) return 0;
        String prefix=path.getFileName()+".";
        long count=0;
        try(var files=Files.newDirectoryStream(path.getParent())) {
            for(Path file:files) if(file.getFileName().toString().startsWith(prefix)) count++;
        }
        return count;
    }

    // Walk backwards with at most two segment bodies live. The active header
    // commits the entire prefix. Orphans, temporary files and gaps fail closed.
    private static long verify(Path path,String active,String owner) throws IOException {
        long count=ancestors(path);
        String child=active;
        for(long n=count;n>0;n--) {
            if(!child.startsWith("4 LINK "+n+" "+owner+" ")) throw new IOException("chain gap");
            String parent=read(part(path,n-1));
            if(!child.startsWith(link(n,owner,parent)) || !parent.endsWith("\n"))
                throw new IOException("parent changed");
            child=parent;
        }
        if(child.startsWith("4 LINK ")) throw new IOException("missing root");
        return count;
    }

    private static String link(long generation,String owner,String parent) {
        return "4 LINK "+generation+" "+owner+" "+hash(parent)+"\n";
    }

    private static void syncDirectory(Path path) throws IOException {
        try(var directory=java.nio.channels.FileChannel.open(path.getParent(),READ)) { directory.force(true); }
    }

    private static String publish(Path path,String old,String owner,String line) throws IOException {
        long n=verify(path,old,owner);
        String header=link(n+1,owner,old);
        if(size(header)>LIMIT-required(line)) throw new IOException("segment full");
        Path archive=part(path,n), next=path.resolveSibling(path.getFileName()+".next");
        Files.writeString(archive,old,CREATE_NEW,SYNC);
        syncDirectory(path);
        String content=header+line;
        Files.writeString(next,content,CREATE_NEW,SYNC);
        if(!read(archive).equals(old) || !read(path).equals(old) || !read(next).equals(content))
            throw new IOException("publication mismatch");
        Files.move(next,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        syncDirectory(path);
        return content;
    }

    // Publication and accounting share one short worker-side critical section.
    // A cursor belongs to one journal, never to a path or to a resumed plan.
    static final class Cursor {
        private String fingerprint;
        private String pending;
        String fingerprint() { return fingerprint; }

        boolean append(Path path,boolean first,String line,Snapshot proof) {
            synchronized(GuardFile.class) {
                try {
                    if(first!=(fingerprint==null) || required(line)>LIMIT) return false;
                    Files.createDirectories(path.getParent());
                    boolean intent=line.startsWith("3 INTENT ");
                    boolean terminal=line.startsWith("CLOSED ") || line.startsWith("UNCERTAIN ");
                    if(terminal && (pending==null || !line.split(" ")[1].equals(pending))) return false;
                    if(intent && pending!=null) return false;
                    String old="";
                    boolean resumed=first && proof!=null && !proof.token.isEmpty();
                    if(resumed && !review(path,proof).clean) return false;
                    if(!first || resumed) {
                        old=read(path);
                        if(!first && !hash(old).equals(fingerprint)) return false;
                    } else if(ancestors(path)!=0 || !Files.notExists(path,LinkOption.NOFOLLOW_LINKS)) return false;

                    boolean rotate=resumed || size(old)>LIMIT-required(line);
                    if(rotate && !intent) return false;
                    if(intent) {
                        String[] fields=line.strip().split(" ");
                        if(fields.length!=11 || proof==null || !fields[2].equals(proof.owner)) return false;
                        if(!JournalSpace.permits(path,required(line)+(rotate?size(old)+size(link(Long.MAX_VALUE,proof.owner,old)):0),false))
                            return false;
                        pending=fields[4];
                    }
                    String result;
                    if(rotate) result=publish(path,old,proof.owner,line);
                    else {
                        if(!write(path,first,line,null)) return false;
                        result=old+line;
                    }
                    fingerprint=hash(result);
                    if(terminal) pending=null;
                    return true;
                } catch(IOException | RuntimeException ex) { return false; }
            }
        }
    }

    static synchronized Review review(Path path,Snapshot now) {
        try {
            if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS) && now.token.isEmpty() && ancestors(path)==0) return new Review(false,"NO_JOURNAL");
            var text=read(path);
            if(!text.endsWith("\n")) return new Review(false,"TRUNCATED");
            verify(path,text,now.owner);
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
    static synchronized boolean write(Path path,boolean first,String line,Snapshot previous) {
        try {
            int bytes=required(line);
            if(bytes>LIMIT) return false;
            if(first) {
                Files.createDirectories(path.getParent());
                if(previous!=null && !previous.token.isEmpty()) {
                    if(!review(path,previous).clean) return false;
                    // Low-level legacy writer. Retain its sealed bytes too. Production
                    // intents must go through Cursor for generation and space checks.
                    if(line.startsWith("3 INTENT ")) return false;
                    Files.writeString(part(path,0),read(path),CREATE_NEW,SYNC);
                    syncDirectory(path);
                    Path temp=path.resolveSibling(path.getFileName()+".next");
                    Files.writeString(temp,line,CREATE_NEW,SYNC);
                    Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    syncDirectory(path);
                    return true;
                }
            } else if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                    || Files.size(path)>LIMIT-bytes) return false;
            Files.writeString(path,line,first?CREATE_NEW:APPEND,SYNC,LinkOption.NOFOLLOW_LINKS);
            if(first) syncDirectory(path);
            return true;
        } catch(IOException | SecurityException e) { return false; }
    }
    static synchronized boolean checkpoint(Path path,Snapshot saved,String digest) {
        try {
            String history=read(path);
            verify(path,history,saved.owner);
            if(!hash(history).equals(digest) || saved.token.isEmpty()
                    || history.contains("UNCERTAIN ") || history.contains("RELEASE ")
                    || history.startsWith("3 INTENT ") && !history.contains("\nCLOSED ")) return false;
            return write(path,false,seal(history,saved),null);
        } catch(IOException | SecurityException e) { return false; }
    }
}

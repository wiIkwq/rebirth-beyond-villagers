package dev.rebirth.beyondvillagers;

import java.io.IOException;
import java.nio.file.*;
import static dev.rebirth.beyondvillagers.GuardFile.LIMIT;

/** Called on the file worker under the publication lock. All worlds in a JVM
 * share that lock. External writers and the filesystem can still cause ENOSPC. */
final class JournalSpace {
    private JournalSpace() {}
    // 64 outstanding writes, each with room for a full segment of recovery
    // information and another for custody. Never debit this for ordinary work.
    static final long EMERGENCY=2L*64*LIMIT;

    record Usage(long free,long total,long world,long owner,int agents) {
        boolean permits(long extra,boolean recovery) {
            if(extra<=0 || extra>free) return false;
            if(recovery) return true;
            // Leave seven shares of remaining space outside the journal. Hold
            // half of world capacity for other owners. As the population grows,
            // unused shares can be borrowed but no one can take them all.
            long available=free-EMERGENCY;
            long global=Math.min(total/32,available/8);
            long group=global/2;
            long fair=group/Math.max(2,(long)Math.ceil(Math.sqrt(agents)));
            return extra<=available && world<=group-extra && owner<=fair-extra;
        }
    }

    static boolean permits(Path path,long growth,boolean recovery) throws IOException {
        Path directory=path.getParent();
        var disk=Files.getFileStore(directory);
        long block=Math.max(4096,disk.getBlockSize());
        long used=0,owner=0;
        int agents=0;
        String name=path.getFileName().toString();
        try(var files=Files.newDirectoryStream(directory)) {
            for(Path file:files) {
                var info=Files.readAttributes(file,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                if(!info.isRegularFile()) throw new IOException("unexpected journal entry");
                String entry=file.getFileName().toString();
                long cost=Math.addExact(info.size(),2*block); // allocation rounding and metadata
                if(entry.endsWith(".pending")) {
                    agents++;
                    // Include a checkpoint and a custody allowance even across restart.
                    cost+=LIMIT+block;
                }
                used=Math.addExact(used,cost);
                if(entry.equals(name) || entry.startsWith(name+".") || entry.equals(name+"-custody")) owner=Math.addExact(owner,cost);
            }
        }
        if(owner==0) { agents++; growth+=LIMIT+3*block; }
        return new Usage(disk.getUsableSpace(),disk.getTotalSpace(),used,owner,agents)
                .permits(growth+4*block,recovery);
    }
}

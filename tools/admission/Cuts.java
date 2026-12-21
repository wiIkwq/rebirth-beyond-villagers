package dev.rebirth.beyondvillagers;

import java.nio.file.Path;
import java.util.concurrent.*;

final class Cuts {
    static final ConcurrentMap<Path,Cuts> paths=new ConcurrentHashMap<>();
    static final java.util.Set<String> outside=ConcurrentHashMap.newKeySet();
    static final java.util.Set<java.util.UUID> paused=ConcurrentHashMap.newKeySet();
    volatile boolean deny, fail, failClose, hold, pauseRelease, moveBorder, failSnapshot;
    volatile int denied, published, refused;
    volatile boolean timeout;
    volatile CountDownLatch retryGate;
    CompletableFuture<GuardFile.Publication> receipt;
    boolean failReceipt;
    volatile CountDownLatch resume=new CountDownLatch(1);

    static String serialization(Path file) {
        var cut=paths.get(file);
        if(cut!=null && cut.failSnapshot) throw new IllegalStateException("terminal serialization");
        return "";
    }
    static long space(Path path,long free) throws java.io.IOException {
        var cut=paths.get(path);
        if(cut!=null && cut.deny) {
            if(cut.moveBorder) outside.add(path.getFileName().toString());
            cut.denied++;
            if(cut.denied>1 && cut.retryGate!=null) cut.resume=cut.retryGate;
            if(cut.hold) cut.await();
            cut.refused++;
            return 0;
        }
        return free;
    }
    static void after(Path path,String line) throws java.io.IOException {
        var cut=paths.get(path);
        if(cut==null) return;
        cut.published++;
        if(cut.pauseRelease && line.startsWith("4 RELEASE ")) cut.await();
        if(cut.fail || cut.failClose && line.startsWith("CLOSED ")
                || cut.failReceipt && line.startsWith("UNCERTAIN ")) throw new java.io.IOException("after SYNC");
        if(cut.hold && line.startsWith("CLOSED ")) cut.await();
    }
    private void await() throws java.io.IOException {
        try {
            if(!resume.await(5,TimeUnit.SECONDS)) throw new java.io.IOException("late release");
        } catch(InterruptedException | java.io.IOException e) {
            timeout=true;
            throw new java.io.IOException(e);
        }
    }
}

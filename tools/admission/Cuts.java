package dev.rebirth.beyondvillagers;

import java.nio.file.Path;
import java.util.concurrent.*;

final class Cuts {
    static final ConcurrentMap<Path,Cuts> paths=new ConcurrentHashMap<>();
    volatile boolean deny, fail, failClose, hold;
    volatile int denied, published;
    final CountDownLatch resume=new CountDownLatch(1);

    static long space(Path path,long free) throws java.io.IOException {
        var cut=paths.get(path);
        if(cut!=null && cut.deny) { cut.denied++; if(cut.hold) cut.await(); return 0; }
        return free;
    }
    static void after(Path path,String line) throws java.io.IOException {
        var cut=paths.get(path);
        if(cut==null) return;
        cut.published++;
        if(cut.fail || cut.failClose && line.startsWith("CLOSED ")) throw new java.io.IOException("after SYNC");
        if(cut.hold && line.startsWith("CLOSED ")) cut.await();
    }
    private void await() throws java.io.IOException {
        try {
            if(!resume.await(5,TimeUnit.SECONDS)) throw new java.io.IOException("late release");
        } catch(InterruptedException e) { throw new java.io.IOException(e); }
    }
}

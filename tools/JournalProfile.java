package dev.rebirth.beyondvillagers;

import java.nio.file.*;
import java.util.*;
import java.lang.management.ManagementFactory;

/** Standalone Java 17 storage control. No Minecraft tick or artificial resources. */
public final class JournalProfile {
    public static void main(String[] argv) throws Exception {
        Path dir=Files.createTempDirectory(Path.of(argv[0]),"journal-");
        var threads=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long thread=Thread.currentThread().getId();
        String world=UUID.randomUUID().toString(), bag=GuardFile.hash("fixture");
        var agents=new GuardFile.Cursor[4];
        var counts=new int[4];
        var files=new Path[4];
        var snapshots=new GuardFile.Snapshot[4];
        for(int i=0;i<4;i++) {
            var owner=UUID.randomUUID();
            agents[i]=new GuardFile.Cursor();
            files[i]=dir.resolve(owner+".pending");
            snapshots[i]=new GuardFile.Snapshot(world+"/"+owner+"/minecraft:overworld","",bag);
        }
        System.out.println("seq,owner,intent_ns,finish_ns,cpu_ns,allocated_B,active_B");
        for(int n=0;n<Integer.parseInt(argv[1]);n++) {
            int i=n%16<13?0:n%16-12;
            var path=files[i];
            var snapshot=snapshots[i];
            String op=UUID.randomUUID().toString();
            String intent="3 INTENT "+snapshot.owner()+" "+UUID.randomUUID()+" "+op+" 1 minecraft:overworld/0 0 "+bag+
                    " BREAK_BLOCK minecraft:dirt\n";
            String end="CLOSED "+op+" "+bag+" COMPLETED\n";
            long cpu=threads.getCurrentThreadCpuTime(), allocation=threads.getThreadAllocatedBytes(thread);
            long start=System.nanoTime();
            if(!agents[i].append(path,counts[i]++==0,intent,snapshot)) throw new IllegalStateException("intent "+n);
            long mid=System.nanoTime();
            if(!agents[i].append(path,false,end,snapshot)) throw new IllegalStateException("result "+n);
            long finish=System.nanoTime();
            System.out.println(n+","+i+","+(mid-start)+","+(finish-mid)+","+(threads.getCurrentThreadCpuTime()-cpu)
                    +","+(threads.getThreadAllocatedBytes(thread)-allocation)+","+Files.size(path));
        }
        for(int i=0;i<4;i++) {
            var state=new GuardFile.Snapshot(snapshots[i].owner(),UUID.randomUUID().toString(),bag);
            if(!GuardFile.checkpoint(files[i],state,agents[i].fingerprint())) throw new IllegalStateException("seal");
            long start=System.nanoTime();
            if(!GuardFile.review(files[i],state).clean()) throw new IllegalStateException("review");
            long elapsed=System.nanoTime()-start;
            long archives=0;
            try(var parts=Files.newDirectoryStream(dir,files[i].getFileName()+".seg.*")) {
                for(Path p:parts) archives+=Files.size(p);
            }
            System.err.println("agent="+i+" pairs="+counts[i]+" active="+Files.size(files[i])+" archive="+archives+" reviewNs="+elapsed);
        }
    }
}

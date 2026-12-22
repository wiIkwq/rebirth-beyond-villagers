import java.nio.file.Path;
import java.util.*;
import jdk.jfr.consumer.*;

/** java tools/admission/ProfileSamples.java run/hardware/game.jfr ...
 * Inclusive sampled stacks. Allocation weights are estimates, never sum overlapping groups.
 */
class ProfileSamples {
    public static void main(String[] args) throws Exception {
        System.out.println("file,event,thread,all,cycle,guard,bench,spatial");
        for(String file:args) {
            Map<String,long[]> totals=new TreeMap<>();
            try(var input=new RecordingFile(Path.of(file))) {
                while(input.hasMoreEvents()) {
                    var e=input.readEvent();
                    var type=e.getEventType().getName();
                    boolean cpu=type.equals("jdk.ExecutionSample");
                    if(!cpu && !type.equals("jdk.ObjectAllocationSample")) continue;
                    var t=cpu?e.getThread("sampledThread"):e.getThread();
                    String key=(cpu?"samples":"weightBytes")+","+
                            (t!=null && "Server thread".equals(t.getJavaName())?"server":"other");
                    long amount=cpu?1:e.getLong("weight");
                    var counts=totals.computeIfAbsent(key,k->new long[5]);
                    counts[0]+=amount;
                    var trace=e.getStackTrace();
                    if(trace==null) continue;
                    boolean cycle=false,guard=false,bench=false,spatial=false;
                    for(var frame:trace.getFrames()) {
                        var m=frame.getMethod();
                        if(m==null) continue;
                        var name=m.getType().getName();
                        if(!name.startsWith("dev.rebirth.beyondvillagers.")) continue;
                        cycle|=name.endsWith(".Residents") && m.getName().equals("cycle");
                        guard|=name.contains("OperationGuard") || name.contains("GuardFile")
                                || name.contains("JournalSpace") || name.contains("Custody") || name.contains("Reservation");
                        bench|=name.contains("BenchTrial") || name.contains("BenchMeter");
                        spatial|=name.contains("Spatial") || name.contains("VoxelSensor") || name.contains("WorkSight");
                    }
                    if(cycle) counts[1]+=amount;
                    if(guard) counts[2]+=amount;
                    if(bench) counts[3]+=amount;
                    if(spatial) counts[4]+=amount;
                }
            }
            for(var e:totals.entrySet()) {
                System.out.print(file+","+e.getKey());
                for(long v:e.getValue()) System.out.print(","+v);
                System.out.println();
            }
        }
    }
}

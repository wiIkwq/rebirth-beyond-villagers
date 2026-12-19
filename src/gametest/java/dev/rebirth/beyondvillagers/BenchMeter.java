package dev.rebirth.beyondvillagers;

import java.lang.management.*;
import java.nio.file.*;
import java.util.*;
import javax.management.ObjectName;

/** JVM-only sampler. Also built as a local MBean reader for a vanilla reference server. */
public final class BenchMeter {
    private static final com.sun.management.OperatingSystemMXBean os=
            (com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
    private static final com.sun.management.ThreadMXBean threads=
            (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    private final long[] values=new long[100000];
    private int count;
    private long peak;
    private static long heap() { return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(); }
    private static long gc(boolean time) {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(b->time?b.getCollectionTime():b.getCollectionCount()).sum();
    }
    private static long allocated() {
        return threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled()
                ?threads.getTotalThreadAllocatedBytes():-1;
    }
    private static long currentCpu() {
        return threads.isCurrentThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled()?threads.getCurrentThreadCpuTime():-1;
    }
    private final long startCpu=currentCpu();
    private final long startGc=gc(false),pause=gc(true),alloc=allocated(),mem=heap(),
            cpu=os.getProcessCpuTime(),start=System.nanoTime();
    long elapsed() { return System.nanoTime()-start; }
    void add(long ns) {
        if(ns<=0 || count>=values.length) throw new IllegalStateException("tick ring unavailable");
        values[count++]=ns;
        if(count%20==0) peak=Math.max(peak,heap());
    }
    void print(String kind) {
        long time=elapsed(),end=os.getProcessCpuTime(),bytes=allocated(),last=heap();
        Arrays.sort(values,0,count);
        String flags=String.join(",",ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(s->s.startsWith("-Xm") || s.startsWith("-XX:")).filter(s->!s.contains("/") && !s.contains(" ")).toList());
        System.out.println("BENCH "+kind+" ticks="+count+" wall_ns="+time+" cpu_ns="+(end-cpu)+" meter_thread_ns="+(startCpu<0?-1:currentCpu()-startCpu)+
                " p50_ns="+values[(count-1)/2]+" p95_ns="+values[(count*95-1)/100]+" p99_ns="+values[(count*99-1)/100]+
                " heap_start="+mem+" heap_end="+last+" heap_peak="+Math.max(peak,Math.max(mem,last))+
                " heap_limit="+Runtime.getRuntime().maxMemory()+" nonheap_end="+ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed()+
                " gc_count="+(gc(false)-startGc)+" gc_ms="+(gc(true)-pause)+" allocated="+(alloc<0 || bytes<0?-1:bytes-alloc)+
                " jvm="+System.getProperty("java.runtime.version")+" vendor="+System.getProperty("java.vendor").replace(' ','_')+
                " flags="+(flags.isEmpty()?"default":flags)+" arch="+os.getArch()+" processors="+os.getAvailableProcessors());
    }
    public static void premain(String args) {
        var reader=new Thread(()->{
            try {
                var beans=ManagementFactory.getPlatformMBeanServer();
                var name=new ObjectName("net.minecraft.server:type=Server");
                while(!beans.isRegistered(name) || !Files.exists(Path.of(".measure"))) Thread.sleep(50);
                long[] last=((long[])beans.getAttribute(name,"tickTimes")).clone();
                long until=Long.parseLong(args)*1_000_000_000L;
                var meter=new BenchMeter();
                while(meter.elapsed()<until) {
                    Thread.sleep(100);
                    long[] ticks=((long[])beans.getAttribute(name,"tickTimes")).clone();
                    int differences=0;
                    for(int i=0;i<ticks.length;i++) if(last[i]!=ticks[i]) { meter.add(ticks[i]); differences++; }
                    if(differences==ticks.length) throw new IllegalStateException("ring overrun");
                    last=ticks;
                }
                meter.print("vanilla");
            } catch(Exception e) { e.printStackTrace(); }
        },"local-benchmark");
        reader.setDaemon(true);
        reader.start();
    }
}

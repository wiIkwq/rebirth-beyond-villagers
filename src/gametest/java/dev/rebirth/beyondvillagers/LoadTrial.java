package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.*;
import java.lang.management.*;
import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** One disposable flat world, no players. No acceleration, spawning or navigation logic under test. */
final class LoadTrial {
    static final int[] POPULATION={0,1,10,50,100,500};
    static final int WARMUP=30, WINDOW=100, ROUNDS=3;
    static final ArrayList<ProbeMob> agents=new ArrayList<>();
    static final ObservationJobs jobs=new ObservationJobs(64);
    static final Map<ProbeMob,AgentView> running=new HashMap<>();
    static final com.sun.management.OperatingSystemMXBean cpu =
            (com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
    static final long[] ticks=new long[WINDOW], overhead=new long[WINDOW];
    static int index, stage, round, offset, accepted, refused, maxAge, highWater;
    static long startCpu, startTime, gc;
    static final Map<ProbeMob,Long> last=new HashMap<>();

    static long collections() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
    }

    static void tick(ServerLevel level) {
        int count=POPULATION[index];
        if (stage==0) {
            for (int z=99;z<=101;z++)
                for (int x=99;x<=101;x++) level.setChunkForced(x,z,true);
        }
        if (stage==10) {
            for (int i=agents.size();i<count;i++) {
                var agent=ProbeMob.type.create(level);
                agent.moveTo(1585.5+2*(i%23),-60,1585.5+2*(i/23),0,0);
                Lab.require(level.addFreshEntity(agent),"load spawn");
                agents.add(agent);
            }
        }
        if (stage==WARMUP) {
            startCpu=cpu.getProcessCpuTime();
            startTime=System.nanoTime();
            gc=collections();
            accepted=refused=maxAge=highWater=0;
            for (var mob:agents) last.put(mob,mob.active());
        }
        var server=level.getServer();
        int step=stage-WARMUP;
        if (step>=0 && step<WINDOW) ticks[step]=server.tickTimes[server.getTickCount()%100];
        if (step==WINDOW) {
            long duration=System.nanoTime()-startTime;
            double cores=(cpu.getProcessCpuTime()-startCpu)/(double)duration;
            long heap=ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
            long nativeUse=ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed();
            int starved=0;
            for (var mob:agents) {
                Lab.require(mob.isAlive() && mob.active()-last.get(mob)==WINDOW,"entity lost or skipped");
                if (!served.contains(mob)) starved++;
            }
            Lab.require(starved==0,"starvation");
            System.out.printf(Locale.ROOT,"SAMPLE %d %d %.4f %.4f %d %d %d %d %d %d %d %d %s %s%n",
                    count,round+1,WINDOW*1e9/duration,cores,heap,nativeUse,collections()-gc,
                    accepted,refused,highWater,maxAge,starved,Arrays.toString(ticks),Arrays.toString(overhead));
            served.clear();
            stage=0;
            if (++round==ROUNDS) {
                round=0;
                if (++index==POPULATION.length) {
                    jobs.close();
                    Lab.finish(level,"benchmark complete");
                }
            }
            return;
        }

        long begin=System.nanoTime();
        var iter=running.entrySet().iterator();
        while (iter.hasNext()) {
            var entry=iter.next();
            var result=jobs.poll(entry.getValue());
            if (result.isEmpty()) continue;
            Lab.require(result.get().state()==ObservationJobs.Result.ACCEPTED,"job failure");
            maxAge=Math.max(maxAge,(int)(WorldClock.of(server).tick().value()-entry.getValue().observedAt().value()));
            // Benchmark historical snapshot queries only. No decision is applied to a moving agent.
            iter.remove();
            if (step>=0) { accepted++; served.add(entry.getKey()); }
        }
        for (int i=0;i<Math.min(16,agents.size());i++) {
            var agent=agents.get(offset++%agents.size());
            if (running.containsKey(agent)) { refused++; continue; }
            var input=PerceptionGateway.corridor(agent,agent.identity(),agent.active());
            if (jobs.submit(input,4)) running.put(agent,input); else refused++;
        }
        highWater=Math.max(highWater,jobs.size());
        if (step>=0) overhead[step]=System.nanoTime()-begin;
        stage++;
    }

    static final Set<ProbeMob> served=new HashSet<>();
}

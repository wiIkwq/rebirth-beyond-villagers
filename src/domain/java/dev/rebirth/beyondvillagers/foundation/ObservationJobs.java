package dev.rebirth.beyondvillagers.foundation;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/** Single owner, bounded admission. Tasks are one-shot. No retry, blocking join or world handle. */
public final class ObservationJobs implements AutoCloseable {
    public enum Result { ACCEPTED, CANCELLED, STALE, BUDGET, FAILED }
    public enum Priority { P0,P1,P2,P3,P4 }
    public record Scope(int radius,int rays,int algorithm,boolean complete) {}
    public record Request(AgentView input,long generation,Scope scope,Priority priority,
                          int operations,SimulationTick deadline) {
        public Request {
            Objects.requireNonNull(scope);
            Objects.requireNonNull(priority);
            if(operations<0 || deadline.value()<input.observedAt().value()) throw new IllegalArgumentException();
        }
    }
    public record Answer(Result state, Truth occupied, int operations) {}
    public record Outcome<T>(Result state,T value,long nanos) {}
    public static final class Job<T> {
        public final long id;
        public final Request request;
        private volatile boolean cancelled;
        private final long submittedNs=System.nanoTime();
        private volatile long beganNs,endedNs;
        public long queueNs() { return beganNs==0?-1:beganNs-submittedNs; }
        public long publishWaitNs() { return endedNs==0?-1:System.nanoTime()-endedNs; }
        private volatile Outcome<T> done;
        private Job(long id,Request request) { this.id=id; this.request=request; }
        public boolean finished() { return done!=null; }
        private void run(Function<AgentView,T> compute) {
            long start=beganNs=System.nanoTime();
            try {
                T value=cancelled?null:Objects.requireNonNull(compute.apply(request.input));
                endedNs=System.nanoTime();
                done=new Outcome<>(cancelled?Result.CANCELLED:Result.ACCEPTED,value,System.nanoTime()-start);
            } catch(Throwable ex) {
                endedNs=System.nanoTime();
                done=new Outcome<>(Result.FAILED,null,System.nanoTime()-start);
                if(ex instanceof Error fatal && !(fatal instanceof AssertionError)) throw fatal;
            }
        }
    }
    private final Thread owner=Thread.currentThread();
    private final ThreadPoolExecutor worker;
    private final int capacity;
    private final Map<AgentId,Job<?>> pending=new HashMap<>();
    private final Map<AgentId,Job<Answer>> queries=new HashMap<>();
    private record Work(Priority priority,Runnable task) {}
    private final List<Work> ready=new ArrayList<>();
    private int dispatched;
    private long serial;

    // Admission already bounds the sum of queued, running and uncollected jobs.
    // One FIFO turn in four bounds overtaking even if critical work keeps arriving.
    private void dispatch() {
        Work work;
        synchronized(ready) {
            int next=0;
            if((++dispatched&3)!=0)
                for(int i=1;i<ready.size();i++)
                    if(ready.get(i).priority.compareTo(ready.get(next).priority)<0) next=i;
            work=ready.remove(next);
        }
        work.task.run();
    }
    private int reserved;

    public ObservationJobs(int capacity) { this(capacity,1); }
    public ObservationJobs(int capacity,int threads) {
        if (capacity<1 || capacity>256 || threads<1 || threads>4) throw new IllegalArgumentException();
        this.capacity=capacity;
        worker=new ThreadPoolExecutor(threads,threads,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(capacity),r -> {
            var t=new Thread(r,"Rebirth observations");
            t.setDaemon(true);
            return t;
        });
    }

    private void serverOnly() { if(Thread.currentThread()!=owner) throw new IllegalStateException("owner thread"); }
    public int size() { serverOnly(); return pending.size(); }
    public int busy() { serverOnly(); return worker.getActiveCount(); }
    public int reserved() { serverOnly(); return reserved; }
    public long oldest(long now) {
        serverOnly();
        long age=0;
        for(var j:pending.values()) age=Math.max(age,now-j.request.input.observedAt().value());
        return age;
    }

    // Charge the complete, bounded operation up front. A rejected request is never requeued.
    public <T> Job<T> offer(Request request,int required,Function<AgentView,T> computation) {
        serverOnly();
        var input=request.input;
        int count=input.samples().size();
        if(worker.isShutdown() || required<0 || required>request.operations || pending.size()>=capacity ||
                pending.containsKey(input.owner()) || count>4096 || reserved+count>32768) return null;
        var job=new Job<T>(++serial,request);
        pending.put(input.owner(),job);
        reserved+=count;
        synchronized(ready) { ready.add(new Work(request.priority,()->job.run(computation))); }
        worker.execute(this::dispatch);
        return job;
    }

    public void cancel(AgentId id) {
        serverOnly();
        var job=pending.get(id);
        if(job!=null) job.cancelled=true;
    }
    // Opt-in, server-owned totals for jobs collected during the measurement interval.
    public static final class Profile {
        public long count,queueNs,executionNs,publicationNs,cancelled,stale,rejectedNs,failed;
        private void collect(Job<?> job,Result state) {
            count++;
            queueNs+=job.queueNs();
            executionNs+=job.done.nanos;
            publicationNs+=job.publishWaitNs();
            if(state!=Result.ACCEPTED) rejectedNs+=job.done.nanos;
            if(state==Result.CANCELLED) cancelled++;
            if(state==Result.STALE) stale++;
            if(state==Result.FAILED) failed++;
        }
    }
    private Profile profile;
    public Profile beginProfile() {
        serverOnly();
        return profile=new Profile();
    }
    private void release(Job<?> job,Result state) {
        if(profile!=null) profile.collect(job,state);
        var in=job.request.input;
        pending.remove(in.owner());
        queries.remove(in.owner());
        reserved-=in.samples().size();
    }
    public void reapCancelled() {
        serverOnly();
        for(var job:List.copyOf(pending.values())) if(job.cancelled && job.done!=null) release(job,Result.CANCELLED);
    }

    public <T> Optional<Outcome<T>> take(Job<T> job,Request current,SimulationTick now) {
        serverOnly();
        var done=job.done;
        if(done==null || pending.get(job.request.input.owner())!=job) return Optional.empty();
        var state=job.cancelled?Result.CANCELLED:
                !job.request.equals(current) || now.value()>job.request.deadline.value()?Result.STALE:done.state;
        release(job,state);
        return Optional.of(new Outcome<>(state,state==Result.ACCEPTED?done.value:null,done.nanos));
    }

    private static Request test(AgentView input,int total) {
        return new Request(input,0,new Scope(0,0,1,false),Priority.P2,total,new SimulationTick(Long.MAX_VALUE));
    }
    public boolean submit(AgentView input,int totalOperations) {
        if(totalOperations<0) return false;
        var job=offer(test(input,totalOperations),0,v->compute(v,totalOperations));
        if(job==null) return false;
        queries.put(input.owner(),job);
        return true;
    }

    public Optional<Answer> poll(AgentView now) {
        serverOnly();
        var job=queries.get(now.owner());
        if(job==null) return Optional.empty();
        return take(job,test(now,job.request.operations),now.observedAt())
                .map(o->o.state==Result.ACCEPTED?o.value:new Answer(o.state,Truth.UNKNOWN,0));
    }
    static Answer compute(AgentView view,int budget) {
        int used=0;
        for (var sample:view.samples()) {
            if (used==budget) return new Answer(Result.BUDGET,Truth.UNKNOWN,used);
            used++;
            if (sample.occupied()==Truth.TRUE) return new Answer(Result.ACCEPTED,Truth.TRUE,used);
        }
        // The visible sample is an incomplete domain.
        return new Answer(Result.ACCEPTED,Truth.UNKNOWN,used);
    }
    @Override public void close() {
        serverOnly();
        pending.values().forEach(j->j.cancelled=true);
        worker.shutdown(); // drain cancellations, never block server or release a live worker slot early
        reapCancelled();
    }
}

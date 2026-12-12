package dev.rebirth.beyondvillagers.foundation;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Rcm.Truth;
import java.util.*;
import java.util.concurrent.*;

/** One bounded worker for finite existential queries. Poll only on the owning server thread. */
public final class ObservationJobs implements AutoCloseable {
    public enum Result { ACCEPTED, CANCELLED, STALE, BUDGET, FAILED }
    public record Answer(Result state, Truth occupied, int operations) {}
    private static final class Task {
        final AgentView input;
        boolean cancelled;
        volatile Answer answer;
        Task(AgentView view) { input=view; }
    }
    private final Thread owner=Thread.currentThread();
    private final ThreadPoolExecutor worker;
    private final int capacity;
    private final Map<AgentId,Task> pending=new HashMap<>();

    public ObservationJobs(int capacity) {
        if (capacity<1) throw new IllegalArgumentException();
        this.capacity=capacity;
        worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(capacity),r -> {
            var t=new Thread(r,"Rebirth observations");
            t.setDaemon(true);
            return t;
        });
    }

    private void serverOnly() { if (Thread.currentThread()!=owner) throw new IllegalStateException("owner thread"); }

    public boolean submit(AgentView input,int totalOperations) {
        serverOnly();
        if (worker.isShutdown() || totalOperations<0 || pending.size()>=capacity
                || pending.containsKey(input.owner()) || input.samples().size()>4096) return false;
        var task=new Task(input);
        pending.put(input.owner(),task);
        worker.execute(() -> {
            try { task.answer=compute(input,totalOperations); }
            catch (RuntimeException problem) { task.answer=new Answer(Result.FAILED,Truth.UNKNOWN,0); }
        });
        return true;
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

    public void cancel(AgentId id) {
        serverOnly();
        var task=pending.get(id);
        if (task!=null) task.cancelled=true;
    }

    public Optional<Answer> poll(AgentView now) {
        serverOnly();
        var task=pending.get(now.owner());
        if (task==null || task.answer==null) return Optional.empty();
        pending.remove(now.owner());
        var answer=task.answer;
        if (task.cancelled) return Optional.of(new Answer(Result.CANCELLED,Truth.UNKNOWN,answer.operations));
        if (!task.input.reusableFor(now)) return Optional.of(new Answer(Result.STALE,Truth.UNKNOWN,answer.operations));
        return Optional.of(answer);
    }

    public int size() { serverOnly(); return pending.size(); }
    @Override public void close() {
        serverOnly();
        worker.shutdownNow();
        pending.clear();
    }
}

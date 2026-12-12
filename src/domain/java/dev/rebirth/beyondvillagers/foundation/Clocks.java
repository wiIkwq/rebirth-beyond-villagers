package dev.rebirth.beyondvillagers.foundation;

public final class Clocks {
    private Clocks() {}
    public record SimulationTick(long value) {
        public SimulationTick { if (value < 0) throw new IllegalArgumentException(); }
        public SimulationTick next() { return new SimulationTick(Math.incrementExact(value)); }
    }
    public record CalendarTime(long dayTime) {}
    public record WallTime(long nanos) {
        public static WallTime now() { return new WallTime(System.nanoTime()); }
        public long elapsed() { return System.nanoTime() - nanos; }
    }

    /** Only the entity's actual server tick may advance active time. */
    public record AgentTime(long active, SimulationTick last) {
        public AgentTime {
            if (active < 0 || active > last.value()) throw new IllegalArgumentException("active time");
        }
        public AgentTime step(SimulationTick tick) {
            if (tick.value() < last.value()) throw new IllegalStateException("clock regression");
            return last.equals(tick) ? this : new AgentTime(Math.incrementExact(active), tick);
        }
    }
}

package dev.rebirth.beyondvillagers.foundation;

import java.util.List;
import java.util.Objects;

/** Small finite subset used by the inventory and observation probes. */
public final class Rcm {
    private Rcm() {}
    public enum Truth {
        TRUE, FALSE, UNKNOWN;

        public Truth not() { return this == TRUE ? FALSE : this == FALSE ? TRUE : UNKNOWN; }
        public Truth and(Truth other) {
            Objects.requireNonNull(other);
            if (this == FALSE || other == FALSE) return FALSE;
            return this == TRUE && other == TRUE ? TRUE : UNKNOWN;
        }
        public Truth or(Truth other) { return not().and(other.not()).not(); }
    }

    public enum Evidence {
        OBSERVED, ABSENT, STALE, CONFLICT, UNSUPPORTED, NOT_APPLICABLE
    }
    public enum Kind { BLOCK, ITEM, ACTION, GOAL }
    public enum Unit { ITEMS, BLOCKS, TICKS }
    public record Ref(Kind kind, String key) {
        public Ref {
            Objects.requireNonNull(kind);
            if (key.length() > 256 || !key.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("invalid key");
        }
        public void require(Kind expected) {
            if (kind != expected) throw new IllegalArgumentException("wrong kind");
        }
    }
    public record Quantity(long value, Unit unit) {
        public Quantity {
            Objects.requireNonNull(unit);
            if (value < 0) throw new IllegalArgumentException("negative quantity");
        }
        public Quantity plus(Quantity other) {
            if (unit != other.unit) throw new IllegalArgumentException("unit mismatch");
            return new Quantity(Math.addExact(value, other.value), unit);
        }
    }

    /** A missing witness only proves absence on a complete domain. */
    public static Truth exists(List<Truth> results, boolean complete) {
        Truth answer = complete ? Truth.FALSE : Truth.UNKNOWN;
        for (var result : results) answer = answer.or(result);
        return answer;
    }
    public static Truth all(List<Truth> results, boolean complete) {
        Truth answer = complete ? Truth.TRUE : Truth.UNKNOWN;
        for (var result : results) answer = answer.and(result);
        return answer;
    }

    public record HasAtLeast(Ref item, Quantity minimum) {
        public HasAtLeast {
            item.require(Kind.ITEM);
            if (minimum.unit != Unit.ITEMS) throw new IllegalArgumentException("expected items");
        }
        public Truth evaluate(Quantity observed, Evidence evidence, boolean complete) {
            if (Objects.requireNonNull(evidence) != Evidence.OBSERVED) return Truth.UNKNOWN;
            if (observed.unit != minimum.unit) throw new IllegalArgumentException("unit mismatch");
            if (observed.value >= minimum.value) return Truth.TRUE;
            return complete ? Truth.FALSE : Truth.UNKNOWN;
        }
    }

    public record Goal(Ref id, HasAtLeast desired) {
        public Goal { id.require(Kind.GOAL); Objects.requireNonNull(desired); }
    }
    public record Action(Ref id, HasAtLeast precondition, Quantity predictedCost, int revision) {
        public Action {
            id.require(Kind.ACTION);
            Objects.requireNonNull(precondition);
            if (predictedCost.unit != Unit.ITEMS || revision < 1) throw new IllegalArgumentException();
        }
    }
}

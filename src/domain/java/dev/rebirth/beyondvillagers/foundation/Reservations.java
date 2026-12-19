package dev.rebirth.beyondvillagers.foundation;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.*;

/** Server-thread only, exclusive whole slots. Token identity fences a previous runtime. */
public final class Reservations {
    public record Slot(AgentId inventory, int index) {
        public Slot { Objects.requireNonNull(inventory); if (index<0 || index>=41) throw new IllegalArgumentException(); }
    }
    public record Token(AgentId owner, Map<Slot,Long> revisions, long deadline, UUID operation) {
        public Token { revisions=Map.copyOf(revisions); }
    }
    private final int capacity;
    private final Map<Slot,Token> held=new HashMap<>();

    public Reservations(int capacity) {
        if (capacity<1) throw new IllegalArgumentException();
        this.capacity=capacity;
    }

    public Optional<Token> acquire(AgentId owner, Map<Slot,Long> versions, SimulationTick now, int duration) {
        if (duration<1 || versions.isEmpty() || versions.size()>capacity) return Optional.empty();
        held.values().removeIf(t -> t.deadline<=now.value());
        if (held.size()+versions.size()>capacity) return Optional.empty();
        for (var key:versions.keySet())
            if (!key.inventory.world().equals(owner.world()) || held.containsKey(key)) return Optional.empty();
        var token=new Token(owner,versions,Math.addExact(now.value(),duration),UUID.randomUUID());
        token.revisions.keySet().forEach(key -> held.put(key,token));
        return Optional.of(token);
    }

    public boolean current(Token token, Map<Slot,Long> versions, SimulationTick now) {
        return now.value()<token.deadline && versions.equals(token.revisions) && !versions.isEmpty()
                && versions.keySet().stream().allMatch(k -> held.get(k)==token);
    }

    public void release(Token token) {
        held.values().removeIf(t -> t==token);
    }

    /** Consume before entering the callback so the same attempt cannot re-enter. */
    public boolean consume(Token token, Map<Slot,Long> current, SimulationTick now) {
        boolean allowed=current(token,current,now);
        release(token);
        return allowed;
    }

    public void revoke(AgentId actor) {
        held.values().removeIf(t -> t.owner.equals(actor)
                || t.revisions.keySet().stream().anyMatch(k -> k.inventory.equals(actor)));
    }
}

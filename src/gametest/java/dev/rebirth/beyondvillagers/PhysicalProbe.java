package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import net.minecraft.world.entity.item.ItemEntity;

/** Existing direct adapter tests isolate Minecraft mechanics from the asynchronous guard.
 * Never shipped. Integration tests use Awakening or GuardTrial with real journal admission. */
final class PhysicalProbe extends BodyAction {
    PhysicalProbe(Residents owner,Area area,Step step,ItemEntity loose) {
        super(owner,area,step,loose);
    }
    @Override boolean admitted() { return true; }
    @Override boolean commit() { return state==State.EXECUTING && valid(); }
}

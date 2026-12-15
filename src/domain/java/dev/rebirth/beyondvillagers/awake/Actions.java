package dev.rebirth.beyondvillagers.awake;

import java.util.*;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;

public final class Actions {
    private Actions() {}
    public enum Channel { LOCOMOTION, ORIENTATION, MAIN_HAND, OFF_HAND, COMMUNICATION, ATTENTION, BODY }
    public enum Predicate { STAND, AT, FACING, VISIBLE, BLOCK, LOOSE, CAPACITY, OWNED, EQUIPPED, STOCK, ELAPSED }
    public enum Effect { CONFIRMED, PARTIAL, REJECTED, UNRESOLVED, CANCELLED }
    public enum Cause { NONE, AGENT, EXTERNAL, INFORMATION, TECHNICAL, UNKNOWN }
    // A missing observation or a failed interaction alone cannot establish fault.
    public enum Detail {
        OK(Cause.NONE), INVALID_STEP(Cause.AGENT), TARGET_CHANGED(Cause.EXTERNAL),
        NO_EVIDENCE(Cause.INFORMATION), POLICY(Cause.TECHNICAL), TIME_LIMIT(Cause.TECHNICAL),
        CANCELLED(Cause.TECHNICAL), UNVERIFIED(Cause.UNKNOWN), UNRESOLVED(Cause.UNKNOWN);
        public final Cause cause;
        Detail(Cause cause) { this.cause=cause; }
    }
    public record ActionResult(Effect effect,Detail detail) {
        public static ActionResult classify(Definition action,State state,Detail rejection) {
            return switch(state) {
                case COMPLETED -> new ActionResult(action==Definition.BREAK_BLOCK?Effect.PARTIAL:Effect.CONFIRMED,Detail.OK);
                case CANCELLED -> new ActionResult(Effect.CANCELLED,Detail.CANCELLED);
                case FAILED -> new ActionResult(Effect.REJECTED,rejection);
                default -> new ActionResult(Effect.UNRESOLVED,Detail.UNRESOLVED);
            };
        }
    }
    public enum State { REQUESTED, VALIDATING, PREPARING, EXECUTING, VERIFYING, COMPLETED, FAILED,
        CANCELLED, SUSPENDED, OUTCOME_UNCERTAIN }
    public record Step(Definition action, Cell target, Ref object,boolean half,Motor.Leg leg) {
        public Step(Definition action,Cell target,Ref object,boolean half) {
            this(action,target,object,half,Motor.Leg.UNIT);
        }
        public Step(Definition action,Cell target,Ref object) { this(action,target,object,false); }
        public Step {
            Objects.requireNonNull(target);
            Objects.requireNonNull(leg);
            if(action==Definition.BREAK_BLOCK) object.require(Kind.BLOCK);
            if(action==Definition.PICKUP_ITEM || action==Definition.EQUIP_ITEM) object.require(Kind.ITEM);
        }
    }
    public static final double WALK_CAP=.14, WALK_FACTOR=.35, ARRIVAL=.15;
    public enum Definition {
        MOVE_TO(Channel.LOCOMOTION,10,Predicate.AT,Predicate.STAND),
        LOOK_AT(Channel.ORIENTATION,2,Predicate.FACING,Predicate.AT),
        OBSERVE(Channel.ATTENTION,1,Predicate.VISIBLE,Predicate.FACING),
        BREAK_BLOCK(Channel.MAIN_HAND,60,Predicate.LOOSE,Predicate.BLOCK,Predicate.FACING,Predicate.EQUIPPED),
        PICKUP_ITEM(Channel.MAIN_HAND,1,Predicate.STOCK,Predicate.LOOSE,Predicate.AT,Predicate.CAPACITY),
        EQUIP_ITEM(Channel.MAIN_HAND,1,Predicate.EQUIPPED,Predicate.OWNED),
        WAIT(Channel.BODY,5,Predicate.ELAPSED);
        public final Channel channel;
        public final int ticks;
        public final Predicate effect;
        public final List<Predicate> requires;
        Definition(Channel channel,int ticks,Predicate effect,Predicate... requires) {
            this.channel=channel;
            this.ticks=ticks;
            this.effect=effect;
            this.requires=List.of(requires);
        }
        public boolean material() { return channel==Channel.MAIN_HAND; }
    }
}

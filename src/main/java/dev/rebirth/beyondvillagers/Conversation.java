package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Communication;
import dev.rebirth.beyondvillagers.awake.Communication.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.awake.Planning.Plan;
import dev.rebirth.beyondvillagers.foundation.AgentView.Cell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Server-side transport for one directed two-turn exchange, scoped to a live goal.
 * No capability, identity, lookup outcome or remote state is published to the planner. */
final class Conversation {
    private Question question;
    private Residents endpoint;
    private Reply pending;
    private long previous;
    private boolean waiting;
    int delivered,rejected;
    long elapsedNs;
    boolean asked() { return question!=null; }
    boolean waiting() { return waiting; }
    int depth() { return waiting?1:0; }

    boolean start(Residents actor,Plan proposal,Estimate estimate,UUID goal,long now) {
        var memory=actor.experience;
        if(asked() || memory.communication!=Mode.ON || !memory.reportError().isEmpty()
                || !Communication.needsPrice(proposal.priceSensitive(),estimate,BodyAction.startContext(actor.body))) return false;
        long start=System.nanoTime();
        question=Communication.ask(goal,now);
        previous=now;
        waiting=true;
        // The address is a visible cell. Bind it to a transport endpoint only after attention selects it.
        var focus=actor.perception.interlocutor(actor);
        if(focus!=null) {
            var peer=resolve(actor,focus);
            if(connected(actor,peer,now) && peer.listeningUntil<now) {
                endpoint=peer;
                peer.listeningUntil=now+Communication.DURATION;
            }
        }
        elapsedNs+=System.nanoTime()-start;
        return true;
    }
    private static Residents resolve(Residents actor,Cell focus) {
        var body=actor.body;
        // Match the same optical endpoint as VoxelSensor. No search of resident profiles.
        var visible=new java.util.ArrayList<net.minecraft.world.entity.Entity>(2);
        SilhouetteIndex.candidates((ServerLevel)body.level(),BlockPos.containing(body.getEyePosition()),4,0,e->{
            if(e==body || visible.size()==2) return;
            var end=Vec3.atCenterOf(SilhouetteIndex.anchor(e)).scale(.25);
            if(VoxelSensor.cell(BlockPos.containing(end)).equals(focus) && VoxelSensor.exposed(body,e))
                visible.add(e);
        });
        if(visible.size()!=1) return null;
        var entity=visible.get(0);
        var active=Residents.active.get(entity.getUUID());
        return active!=null && active.body==entity?active:null;
    }
    private static boolean connected(Residents a,Residents b,long now) {
        return b!=null && a!=b && Residents.active.get(b.id.id())==b && b.clock.last().value()==now
                && a.body.level()==b.body.level() && a.body.distanceToSqr(b.body)<=16
                && a.experience.communication==Mode.ON && b.experience.communication==Mode.ON
                && !a.body.isSleeping() && !b.body.isSleeping() && !b.body.isTrading()
                && b.demand==null && (b.mind==null || b.mind.phase==Awakening.Phase.COMPLETED)
                && VoxelSensor.exposed(a.body,b.body) && VoxelSensor.exposed(b.body,a.body);
    }

    // Always consume the same interval, including silence, interruption and unavailable peers.
    void advance(Residents actor,long now) {
        long start=System.nanoTime();
        if(now-previous!=1 || !connected(actor,endpoint,now)) {
            endpoint=null;
            pending=null;
        }
        previous=now;
        long age=now-question.sent();
        if(age==2 && endpoint!=null) pending=endpoint.answer(question,now);
        if(age>=Communication.DURATION) {
            if(pending!=null && age==Communication.DURATION) {
                delivered++;
                if(!actor.experience.receive(question,pending,now)) rejected++;
            }
            cancel();
        }
        elapsedNs+=System.nanoTime()-start;
    }
    void cancel() {
        waiting=false;
        endpoint=null;
        pending=null;
    }
}

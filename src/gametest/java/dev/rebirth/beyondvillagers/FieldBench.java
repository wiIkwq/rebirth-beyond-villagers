package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.item.Items;

/** Count actual operations and receipts, including cases where a study did not finish. */
final class FieldBench {
    static final Set<BlockPos> sites=new HashSet<>();
    private static final Map<Residents,Integer> sequence=new HashMap<>();
    private static final Map<Residents,Integer> ready=new HashMap<>();
    static int assigned,completed,began,integrated,observations,applied,paired,concept,charged,elapsed,errors,predictions;
    private static final Set<Residents> confirmed=new HashSet<>();
    private static int peakStudies;
    static long worker,reasoning,server,guardWait;
    static void work(List<Residents> cohort,int step,boolean offer) {
        int simultaneous=0;
        for(var a:cohort) {
            var m=a.mind;
            int i=sequence.getOrDefault(a,0);
            if(m!=null) {
                if(m.supply.study!=null && !m.supply.closed) simultaneous++;
                if(m.phase!=Awakening.Phase.COMPLETED) continue;
                var s=m.supply;
                if(s.study!=null) {
                    began++;
                    if(s.study.phase()==Experiment.Phase.INTEGRATED) integrated++;
                    observations+=s.study.observed();
                    charged+=m.elapsedTicks;
                }
                if(s.choice!=null && s.choice.price()!=null) {
                    applied++;
                    if(s.choice.reason().equals("PAIRED")) paired++;
                    else concept++;
                }
                for(var f:s.samples) if(f.outcome()==Acquisition.Outcome.VERIFIED) {
                    errors+=Math.abs(f.handling()+f.movement()-f.forecast());
                    predictions++;
                    guardWait+=f.guard();
                }
                if(!s.samples.isEmpty() && !confirmed.contains(a)) {
                    var last=s.samples.get(s.samples.size()-1);
                    Concepts.derive(a.id,a.experience.concepts.book,last.context(),last.at()).ifPresent(definition->{
                        if(definition.status()==Concepts.Status.SUPPORTED) confirmed.add(a);
                    });
                }
                elapsed+=m.elapsedTicks;
                worker+=m.workerNs;
                reasoning+=s.reasoningNs;
                server+=m.serverNs;
                completed++;
                a.mind=null;
                ready.put(a,step+(i<3?3:1200));
                continue;
            }
            if(!offer || step<ready.getOrDefault(a,1) || a.body.getInventory().countItem(Items.DIRT)>=62 || !a.journal.idle()) continue;
            var p=a.body.blockPosition();
            // Reverse the direction toward the initial work area, never relocate the body.
            var dir=i<2?(i==0?Direction.NORTH:Direction.WEST):p.getZ()<1590?Direction.SOUTH:Direction.NORTH;
            var target=p.relative(dir,2);
            var block=p.relative(dir.getClockWise());
            if(!a.body.level().isEmptyBlock(block) || !a.body.level().isEmptyBlock(target)) continue;
            ResourceTrial.scene(a,dir,2,2);
            sites.add(block);
            sequence.put(a,i+1);
            assigned++;
        }
        peakStudies=Math.max(peakStudies,simultaneous);
    }
    static String summary(List<Residents> agents,long now) {
        int formed=0,supported=0,records=0,started=began;
        for(var a:agents) {
            var book=a.experience.concepts.book;
            records+=book.facts().size();
            if(a.mind!=null && a.mind.supply.study!=null) started++;
            if(book.facts().isEmpty()) continue;
            var c=Concepts.derive(a.id,book,book.facts().get(0).context(),now).orElseThrow();
            if(c.status()==Concepts.Status.SUPPORTED) supported++;
            if(confirmed.contains(a) || c.status()==Concepts.Status.SUPPORTED) formed++;
        }
        return " peakCohortStudies="+peakStudies+" participants="+sequence.size()+" assignedGoals="+assigned+" doneGoals="+completed+
                " studiesStarted="+started+" studiesCompleted="+integrated+" trials="+observations+
                " acquired="+formed+" supported="+supported+" records="+records+" applied="+applied+
                " pairedUses="+paired+" conceptUses="+concept+" researchGoalTicks="+charged+
                " totalTicks="+elapsed+" workerNs="+worker+" reasoningNs="+reasoning+" serverNs="+server+
                " guardWait="+guardWait+" absError="+errors+" predictions="+predictions;
    }
}

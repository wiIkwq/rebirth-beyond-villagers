package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import dev.rebirth.beyondvillagers.awake.Concepts;
import java.util.*;

final class ConceptTrace {
    static void configure(Residents a) {
        var el=a.experience;
        Lab.require(el.mode==Mode.OFF && el.observation()==Mode.OFF && el.communication==Mode.OFF &&
                el.concept==Mode.OFF && el.concepts.error.isEmpty() && el.supply.error.isEmpty(),"channels");
        el.experimental=switch(Lab.mode) {
            case "conceptTrain","conceptReview" -> Mode.ON;
            case "conceptPair","conceptBoth" -> Mode.FROZEN;
            default -> Mode.OFF;
        };
        el.concept=switch(Lab.mode) {
            case "conceptTrain","conceptRevise" -> Mode.ON;
            case "conceptOff","conceptReview","conceptPair","conceptShiftOff" -> Mode.OFF;
            default -> Mode.FROZEN;
        };
    }
    static void trace(Residents a) {
        var s=a.mind.supply;
        var el=a.experience;
        var book=el.concepts.book;
        var d=book.facts().isEmpty()?null:Concepts.derive(a.id,book,book.facts().get(0).context(),
                WorldClock.of(a.body.getServer()).tick().value()).orElseThrow();
        System.out.println("LAB_CLASS "+Lab.mode+" "+ConceptTrial.stage+" "+a.id.id()+" "+el.experimental+" "+el.concept+
                " "+s.reason+" "+(s.choice==null?"NONE":s.choice.reason())+" "+s.reasoningNs+" "+el.supply.book.facts().size()+
                " "+book.facts().size()+" "+(d==null?"NONE":d.status()+" "+d.id()+" "+d.revision()+" "+d.exceptions().size()));
        System.out.println("LAB_FACTS "+a.id.id()+" "+s.choice+" "+s.samples);
    }
}

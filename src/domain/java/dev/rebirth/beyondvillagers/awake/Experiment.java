package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import java.util.function.BooleanSupplier;

/** One server-owned episode. Neither forecasts nor partial trials are publishable. */
public final class Experiment {
    public enum Domain { ROUTE, STOCK }
    public enum Phase { DESIGN, READY, ATTEMPT, OBSERVED, INTEGRATED, STOPPED }
    public enum Origin { OBSERVATION, OWN, OTHER, REPORT, INFERENCE, FORECAST, RULE }
    public enum Relation { SAME, DEPENDENT, INDEPENDENT, UNKNOWN }
    public enum Aspect { OPERATION, GOAL, STUDY, STATISTICAL }
    public record Evidence(AgentId owner,Origin origin,UUID operation,UUID goal,long observedAt,
                           Long learnedAt,String semantics,UUID study) {
        public Relation compare(Evidence other) {
            return compare(other,Aspect.OPERATION);
        }
        public Relation compare(Evidence other,Aspect aspect) {
            if(!owner.world().equals(other.owner.world())) return Relation.UNKNOWN;
            if(operation!=null && operation.equals(other.operation)) return Relation.SAME;
            if(goal!=null && goal.equals(other.goal) && aspect==Aspect.GOAL ||
                    study!=null && study.equals(other.study) && aspect==Aspect.STUDY) return Relation.DEPENDENT;
            if(origin!=Origin.OWN || other.origin!=Origin.OWN || operation==null || other.operation==null)
                return Relation.UNKNOWN;
            return switch(aspect) {
                case OPERATION -> Relation.INDEPENDENT;
                case GOAL -> goal!=null && other.goal!=null?Relation.INDEPENDENT:Relation.UNKNOWN;
                case STUDY -> study!=null && other.study!=null?Relation.INDEPENDENT:Relation.UNKNOWN;
                case STATISTICAL -> Relation.UNKNOWN;
            };
        }
        public static Evidence stock(AgentId owner,Acquisition.Fact f) {
            return new Evidence(owner,Origin.OWN,f.operation(),f.goal(),f.at(),null,Acquisition.RULE,f.study());
        }
        public static Evidence personal(AgentId owner,Experience.Sample s) {
            return new Evidence(owner,Origin.OWN,s.operation(),s.goal(),s.tick(),null,Experience.RULE,null);
        }
        public static Evidence crossing(AgentId owner,ObservedMotion.Episode e) {
            return new Evidence(owner,Origin.OTHER,null,null,e.last(),null,ObservedMotion.RULE,null);
        }
        public static Evidence report(AgentId owner,Communication.Report r) {
            return new Evidence(owner,Origin.REPORT,r.claim().origin(),null,r.claim().last(),r.learned(),Communication.RULE,null);
        }
    }
    public record Design(Domain domain,int forecastA,int forecastB,int minGain,int maxTrials) {
        public Design {
            if(forecastA<1 || forecastB<1 || minGain<1 || maxTrials<2 || maxTrials>8 || maxTrials%2!=0)
                throw new IllegalArgumentException("comparison");
        }
    }
    public final AgentId owner;
    public final UUID id,goal;
    public final Design design;
    public final long start;
    private Phase phase=Phase.DESIGN;
    private String reason="";
    private UUID attempt;
    private final Set<UUID> operations=new HashSet<>();
    private int observed;
    private long last;
    public Experiment(AgentId owner,UUID id,UUID goal,long start,Design design) {
        this.owner=Objects.requireNonNull(owner);
        this.id=Objects.requireNonNull(id);
        this.goal=Objects.requireNonNull(goal);
        this.start=last=start;
        this.design=design;
    }
    public Phase phase() { return phase; }
    public String reason() { return reason; }
    public int observed() { return observed; }
    public int remaining(long now) { return (int)Math.max(0,Routes.LIMIT-(now-start)); }
    public boolean stop(String why) {
        if(phase!=Phase.INTEGRATED && phase!=Phase.STOPPED) { reason=why; phase=Phase.STOPPED; }
        return false;
    }
    private boolean valid(long now) {
        if(now<last || remaining(now)==0) return stop("BUDGET");
        last=now;
        return true;
    }
    public boolean admit(long now,boolean gap,boolean safe,int expectedCost) {
        if(phase!=Phase.DESIGN || !valid(now)) return stop("ADMISSION");
        if(!safe || !gap || expectedCost<=0 || expectedCost>=remaining(now)) return stop("UTILITY");
        phase=Phase.READY;
        return true;
    }
    public UUID begin(long now) {
        if(!valid(now) || phase!=Phase.READY && phase!=Phase.OBSERVED || observed>=design.maxTrials) {
            stop("LIMIT");
            return null;
        }
        phase=Phase.ATTEMPT;
        return attempt=UUID.randomUUID();
    }
    public boolean observe(UUID trial,List<UUID> ids,long now) {
        if(!valid(now) || phase!=Phase.ATTEMPT || !attempt.equals(trial) || ids.isEmpty() || ids.size()>6)
            return stop("INCOMPLETE");
        for(var op:ids) if(op==null || !operations.add(op)) return stop("DUPLICATE");
        observed++;
        phase=Phase.OBSERVED;
        return true;
    }
    public boolean publish(long now,AgentId target,BooleanSupplier sink) {
        if(!valid(now) || !owner.equals(target) || phase!=Phase.OBSERVED || observed<2 || observed%2!=0)
            return stop("INCOMPLETE");
        if(!sink.getAsBoolean()) return stop("STORAGE");
        phase=Phase.INTEGRATED;
        return true;
    }
}

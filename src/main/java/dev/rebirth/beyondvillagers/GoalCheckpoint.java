package dev.rebirth.beyondvillagers;

import java.util.UUID;

/** Persistence projection only. No restoration of authority, lease or plan. */
final class GoalCheckpoint {
    static final String KEY=RebirthBeyondVillagers.ID+"_awakening";
    static void persist(Awakening m,UUID operation,String result) {
        var owner=m.owner;
        var data=owner.body.getPersistentData();
        var tag=data.getCompound(KEY);
        tag.putInt("schema",1);
        tag.putUUID("world",owner.id.world());
        tag.putUUID("agent",owner.id.id());
        tag.putLong("generation",owner.perception.generation);
        tag.putUUID("goal",m.goalId);
        tag.putInt("low",owner.demand==null?0:owner.demand.low);
        tag.putString("item",m.goal.desired().item().key());
        tag.putLong("target",m.goal.desired().minimum().value());
        tag.putLong("catalog",m.rules);
        tag.putString("phase",m.phase.name());
        tag.putInt("observed",m.count());
        if(operation!=null) {
            tag.putUUID("operation",operation);
            tag.putString("outcome",result);
        }
        data.put(KEY,tag);
    }
    static boolean compatible(Residents owner) {
        var data=owner.body.getPersistentData();
        if(!owner.journal.valid() || OperationGuard.isolated(owner.body)) return false;
        if(!data.contains(KEY)) return true;
        var tag=data.getCompound(KEY);
        return tag.getInt("schema")==1 && tag.hasUUID("world") && owner.id.world().equals(tag.getUUID("world"))
                && tag.hasUUID("agent") && owner.id.id().equals(tag.getUUID("agent"))
                && !tag.getString("outcome").equals("OUTCOME_UNCERTAIN");
    }
}

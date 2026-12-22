package dev.rebirth.beyondvillagers;

import java.util.UUID;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

// Disposable server only. Freeze values at accepted WorkSight, before the walk and journal wait.
record PickupTrace(long tick, UUID identity, Vec3 position, int count) {
    static PickupTrace accepted(long tick, ItemEntity item) {
        return item==null ? null : new PickupTrace(tick,item.getUUID(),item.position(),item.getItem().getCount());
    }

    static String before(BodyAction op,long tick) {
        var m=op.owner.mind;
        var v=op.body;
        var item=op.loose;
        var seen=m==null ? null : m.fs02;
        String row="FS02_PICK tick="+tick+" actor="+v.getUUID()+" operation="+op.operation
                +" body="+v.position()+" target="+op.target.toShortString()+" guardWait="+op.guardWait
                +(m==null ? " direct" : " attempt="+m.attempts+" observed="+seen);
        if(item==null) return row+" missing=true";
        return row+" item="+item.getUUID()+" position="+item.position()+" stack="+item.getItem()
                +" removed="+item.isRemoved()+" sameLevel="+(item.level()==op.area.level())
                +" sameCell="+op.target.equals(item.blockPosition())
                +(seen==null ? "" : " sameId="+seen.identity.equals(item.getUUID())+" age="+(tick-seen.tick)
                    +" displacement="+item.position().subtract(seen.position))
                +" contact="+v.getBoundingBox().inflate(1,.5,1).intersects(item.getBoundingBox())
                +" visible="+VoxelSensor.exposed(v,item)+" ray="+v.hasLineOfSight(item)
                +" matches="+BodyAction.matches(item.getItem(),op.step.object())
                +" tagged="+item.getItem().hasTag()+" delay="+item.hasPickUpDelay();
    }
}

package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

/** Server-thread transfer adapter for the entity's one authoritative escrow. */
final class Custody {
    private Custody() {}

    static int[] destination(Villager v,CompoundTag tag) {
        if(tag.contains("additional") && (!(tag.get("additional") instanceof ListTag list)
                || list.getElementType()!=Tag.TAG_COMPOUND || list.size()>40)) return null;
        int count=1+tag.getList("additional",Tag.TAG_COMPOUND).size();
        int[] result=new int[count];
        var bag=v.getInventory();
        int n=0;
        for(int slot=0;slot<bag.getContainerSize() && n<count;slot++)
            if(bag.getItem(slot).isEmpty()) result[n++]=slot;
        return n==count?result:null;
    }

    static boolean deliver(Residents owner,int[] slots) {
        var v=owner.body;
        CompoundTag data=v.getPersistentData();
        CompoundTag source=data.getCompound(OperationGuard.ESCROW);
        if(!Arrays.equals(destination(v,source),slots)) return false;
        var bag=v.getInventory();
        List<CompoundTag> records=new ArrayList<>();
        records.add(source.getCompound("stack"));
        for(Tag tag:source.getList("additional",Tag.TAG_COMPOUND)) records.add((CompoundTag)tag);
        var stacks=new ArrayList<ItemStack>();
        for(var record:records) {
            ItemStack stack=ItemStack.of(record.copy());
            if(stack.isEmpty() || stack.getCount()>Math.min(stack.getMaxStackSize(),bag.getMaxStackSize())
                    || !record.equals(stack.save(new CompoundTag()))) return false;
            for(var equipment:v.getAllSlots()) if(ItemStack.isSameItemSameTags(stack,equipment)) return false;
            for(int i=0;i<bag.getContainerSize();i++)
                if(ItemStack.isSameItemSameTags(stack,bag.getItem(i))) return false;
            stacks.add(stack);
        }
        // Retire each source BEFORE SimpleContainer calls listeners. A callback
        // can claim the following slot, unload the body, or throw after insert.
        // Never regenerate the dispatched stack on any of those paths.
        CompoundTag remainder=source.copy();
        remainder.remove("digest");
        remainder.putInt("schema",3); // interrupted delivery, no further admission
        for(int i=0;i<slots.length;i++) {
            if(!OperationGuard.liveOwner(owner) || !bag.getItem(slots[i]).isEmpty()
                    || data.get(OperationGuard.ESCROW)!=source) return false;
            CompoundTag next=remainder.copy();
            if(i+1<slots.length) {
                var extras=next.getList("additional",Tag.TAG_COMPOUND);
                next.put("stack",extras.remove(0));
            } else next.remove("stack");
            next.putInt("sent",i+1);
            data.put(OperationGuard.ESCROW,next);
            source=next;
            remainder=next.copy();
            bag.setItem(slots[i],stacks.get(i));
            if(!next.equals(remainder)) return false;
        }
        for(int i=0;i<slots.length;i++)
            if(bag.getItem(slots[i])!=stacks.get(i)
                    || !records.get(i).equals(stacks.get(i).save(new CompoundTag()))) return false;
        if(data.get(OperationGuard.ESCROW)!=source || !OperationGuard.liveOwner(owner)) return false;
        data.remove(OperationGuard.ESCROW);
        return true;
    }
}

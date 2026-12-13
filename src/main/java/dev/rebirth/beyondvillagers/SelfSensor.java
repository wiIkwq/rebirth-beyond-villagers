package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.AgentView.Pose;
import dev.rebirth.beyondvillagers.perception.Self;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

final class SelfSensor {
    static Self read(Villager v) {
        if (!(v.level() instanceof ServerLevel l) || !l.getServer().isSameThread()) throw new IllegalStateException();
        var items=new ArrayList<Self.Slot>();
        for(int i=0;i<v.getInventory().getContainerSize();i++) add(items,"bag/"+i,v.getInventory().getItem(i));
        for(var slot:EquipmentSlot.values()) add(items,slot.getName(),v.getItemBySlot(slot));
        var eye=v.getEyePosition();
        var d=v.getDeltaMovement();
        return new Self(WorldClock.of(l.getServer()).tick(),new Pose(eye.x,eye.y,eye.z,v.getYRot(),v.getXRot()),
                v.getHealth(),v.getMaxHealth(),v.getBbWidth(),v.getBbHeight(),v.isSleeping(),v.onGround(),
                d.x,d.y,d.z,items);
    }
    private static void add(List<Self.Slot> items,String slot,ItemStack s) {
        if(!s.isEmpty()) items.add(new Self.Slot(slot,BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),s.getCount()));
    }
}

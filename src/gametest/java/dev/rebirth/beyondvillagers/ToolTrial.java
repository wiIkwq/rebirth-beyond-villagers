package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Normal GOAP and journal, including an actual server restart. */
final class ToolTrial {
    static final boolean veto=Lab.mode.startsWith("veto");
    static final Ref COBBLE=new Ref(Kind.ITEM,"minecraft:cobblestone");
    static final class Interference {
        final Residents a;
        final BlockPos target;
        final ItemStack tool=new ItemStack(Items.IRON_PICKAXE);
        final ItemStack apple=new ItemStack(Items.APPLE);
        FakePlayer proxy;
        int calls,denied;
        @SubscribeEvent public void deny(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
            if(veto && event.getEntity() instanceof ItemEntity item && (item.getItem()==tool || Lab.mode.equals("vetoMoved") && item.getItem().is(Items.FLINT))) {
                denied++;
                event.setCanceled(true);
            }
        }
        Interference(Residents a,BlockPos target) {
            this.a=a;
            this.target=target;
            tool.setDamageValue(11);
            if(veto) {
                tool.enchant(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING,2);
                tool.getOrCreateTag().putString("fixture","original");
            }
            var bag=a.body.getInventory();
            for(int i=1;i<bag.getContainerSize();i++) bag.setItem(i,new ItemStack(Items.DIRT,64));
            bag.setItem(0,new ItemStack(Items.COBBLESTONE,63));
            a.body.setItemSlot(EquipmentSlot.MAINHAND,tool);
        }
        @SubscribeEvent public void interrupt(PlayerInteractEvent.LeftClickBlock event) {
            if(!event.getPos().equals(target) || !(event.getEntity() instanceof FakePlayer player)) return;
            calls++;
            proxy=player;
            Lab.require(player.getMainHandItem()==tool && a.body.getMainHandItem().isEmpty(),"loan");
            // External fixture supplies the last unit and fills the vacated hand.
            a.body.getInventory().getItem(0).grow(1);
            a.body.setItemSlot(EquipmentSlot.MAINHAND,apple);
            if(veto) a.body.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.STICK));
            if(Lab.mode.equals("vetoMoved")) {
                var proxyBag=player.getInventory();
                proxyBag.setItem(7,proxyBag.removeItemNoUpdate(0));
                proxyBag.setItem(0,new ItemStack(Items.FLINT,2));
                Lab.require(proxyBag.getItem(7)==tool,"relocation");
            }
            event.setCanceled(true);
        }
    }
    static Residents agent;
    static Interference hook;
    static CompletableFuture<GuardFile.Review> review;
    static int stopped;
    static void release(ServerLevel level,int t,BlockPos base) {
        if(t<45) return;
        Lab.require(t<260,"release timeout");
        boolean verify=Lab.mode.equals("releaseVerify");
        boolean replay=Lab.mode.equals("releaseReplay");
        boolean crash=Lab.mode.equals("releaseCrash");
        boolean fault=Lab.mode.equals("releaseThrow");
        boolean death=Lab.mode.equals("releaseDeath");
        if(agent==null) {
            var found=level.getEntitiesOfClass(Villager.class,new AABB(base).inflate(6));
            if(found.isEmpty()) return;
            Lab.require(found.size()==1,"owner");
            var v=found.get(0);
            v.setNoAi(false);
            agent=Residents.enable(v);
            Lab.require(agent!=null && !GoalCheckpoint.compatible(agent),"no reactivation");
            var bag=v.getInventory();
            if(!verify) {
                Lab.require(OperationGuard.isolated(v) && bag.countItem(Items.DIRT)==448,"source");
                for(int i=1;i<=2;i++) {
                    var external=new ItemEntity(level,base.getX()+3,base.getY(),base.getZ(),bag.removeItemNoUpdate(i));
                    external.setNeverPickUp();
                    Lab.require(level.addFreshEntity(external),"fixture transfer");
                }
                if(crash || fault) bag.addListener(ignored->{
                    if(bag.countItem(Items.IRON_PICKAXE)!=1) return;
                    if(fault) throw new IllegalStateException("fixture interrupted after first insertion");
                    Lab.require(java.nio.file.Files.isRegularFile(java.nio.file.Path.of(".inject-releaseCrash")),"marker");
                    System.out.println("LAB_FAULT_READY releaseCrash "+ProcessHandle.current().pid());
                    System.out.flush();
                    Runtime.getRuntime().halt(73);
                });
                if(death) v.kill();
            }
            stopped=t;
            return;
        }
        if(t-stopped<100) return;
        var v=agent.body;
        var bag=v.getInventory();
        var escrow=v.getPersistentData().getCompound(OperationGuard.ESCROW);
        if(death) {
            Lab.require(!v.isAlive() && !Residents.active.containsKey(v.getUUID()) && OperationGuard.isolated(v),"dead");
            Lab.finish(level,"death no release");
            return;
        }
        Lab.require(!GoalCheckpoint.compatible(agent) && agent.mind==null && bag.countItem(Items.DIRT)==320
                && bag.countItem(Items.COBBLESTONE)==64 && v.getMainHandItem().is(Items.APPLE)
                && v.getOffhandItem().is(Items.STICK),"isolation");
        if(fault) {
            Lab.require(escrow.getInt("schema")==3 && escrow.getInt("sent")==1
                    && escrow.getCompound("stack").getString("id").equals("minecraft:flint")
                    && escrow.getCompound("stack").getByte("Count")==2 && bag.countItem(Items.IRON_PICKAXE)==1
                    && !Residents.active.containsKey(v.getUUID()),"interrupted");
            Lab.finish(level,"partial pick=1 flint=2 isolated");
            return;
        }
        if(replay) {
            Lab.require(OperationGuard.isolated(v) && bag.countItem(Items.IRON_PICKAXE)==0 && bag.countItem(Items.FLINT)==0,"replay");
            Lab.finish(level,"no replay after crash");
            return;
        }
        var pick=bag.getItem(1);
        Lab.require(!OperationGuard.isolated(v) && bag.countItem(Items.IRON_PICKAXE)==1 && pick.is(Items.IRON_PICKAXE)
                && pick.getDamageValue()==11 && pick.getTag().getString("fixture").equals("original")
                && pick.getEnchantmentTags().getCompound(0).getShort("lvl")==2 && bag.countItem(Items.FLINT)==2,"custody "+bag);
        Lab.finish(level,"release pick=1 wear=11 enchant=2 flint=2 origin=UNCERTAIN verify="+verify);
    }

    static void tick(ServerLevel level,int t,BlockPos base) {
        if(t<50) return;
        Lab.require(t<320,"tool timeout "+(agent==null?"absent":Observer.diagnostics(agent)));
        boolean restart=Lab.mode.endsWith("Restart");
        var target=base.south();
        if(agent==null) {
            Villager v;
            if(restart) {
                var found=level.getEntitiesOfClass(Villager.class,new AABB(base).inflate(5));
                if(found.isEmpty()) return;
                Lab.require(found.size()==1,"owner");
                v=found.get(0);
            } else {
                v=BoundaryTests.spawn(level,base);
                level.setBlockAndUpdate(target,Blocks.STONE.defaultBlockState());
            }
            agent=Residents.enable(v);
            if(!restart) {
                hook=new Interference(agent,target);
                MinecraftForge.EVENT_BUS.register(hook);
            }
            agent.mind=new Awakening(agent,AwakeTests.zone(agent),restart?AwakeTests.LOG:COBBLE,restart?1:64);
            return;
        }
        var m=agent.mind;
        Lab.require(m!=null,"session lost during return");
        if(m.phase!=Awakening.Phase.SUSPENDED) return;
        var v=agent.body;
        if(stopped==0) stopped=t;
        if(t-stopped<85) return;
        if(review==null) { review=OperationGuard.review(v); return; }
        if(!review.isDone()) return;
        var result=review.join();
        var tag=v.getPersistentData().getCompound(GoalCheckpoint.KEY);
        var op=tag.getUUID("operation");
        Lab.require(!result.clean() && result.summary().startsWith("UNCERTAIN "+op+" ")
                && tag.getString("outcome").equals("OUTCOME_UNCERTAIN"),"journal "+result);
        if(!restart) {
            MinecraftForge.EVENT_BUS.unregister(hook);
            Lab.require(hook.calls==1 && hook.proxy.getInventory().isEmpty() && v.getMainHandItem()==hook.apple
                    && m.feedback.getLast().operation().equals(op) && m.reason.contains("OUTCOME_UNCERTAIN"),"callback");
        } else Lab.require(m.reason.equals("NEEDS_RECONCILIATION") && m.actions==0,"retry");
        var bag=v.getInventory();
        var off=v.getOffhandItem();
        int drops=level.getEntitiesOfClass(ItemEntity.class,new AABB(base).inflate(5)).size();
        System.out.println("LAB_LOAN restart="+restart+" dirt="+bag.countItem(Items.DIRT)+" cobble="+bag.countItem(Items.COBBLESTONE)
                +" main="+v.getMainHandItem()+" off="+off+" wear="+off.getDamageValue()+" drops="+drops+" "+m.reason+" journal=UNCERTAIN");
        Lab.require(v.getMainHandItem().is(Items.APPLE) && v.getMainHandItem().getCount()==1
                && bag.countItem(Items.DIRT)==448 && bag.countItem(Items.COBBLESTONE)==64 && drops==0
                && level.getBlockState(target).is(Blocks.STONE) && m.wakes==0,"balance");
        if(veto) {
            Lab.require(off.is(Items.STICK) && off.getCount()==1 && (restart || hook.denied==(Lab.mode.equals("vetoMoved")?2:1) && hook.tool.isEmpty()),
                    "drop veto or overwrite");
            var sealed=v.getPersistentData().getCompound(OperationGuard.ESCROW).copy();
            String digest=sealed.getString("digest");
            sealed.remove("digest");
            var stack=sealed.getCompound("stack");
            var nbt=stack.getCompound("tag");
            Lab.require(digest.equals(GuardFile.hash(sealed.toString())) && op.equals(sealed.getUUID("operation"))
                    && agent.id.world().equals(sealed.getUUID("world")) && v.getUUID().equals(sealed.getUUID("agent"))
                    && stack.getString("id").equals("minecraft:iron_pickaxe") && stack.getByte("Count")==1
                    && nbt.getInt("Damage")==11 && nbt.getString("fixture").equals("original")
                    && nbt.getList("Enchantments",10).getCompound(0).getShort("lvl")==2
                    && !GoalCheckpoint.compatible(agent),"escrow "+sealed);
            if(Lab.mode.startsWith("vetoMoved")) {
                var extra=sealed.getList("additional",10);
                Lab.require(extra.size()==1 && extra.getCompound(0).getString("id").equals("minecraft:flint") &&
                        extra.getCompound(0).getByte("Count")==2,"replacement");
                System.out.println("LAB_EXTRA "+extra);
            }
            System.out.println("LAB_ESCROW "+op+" "+stack);
        } else Lab.require(off.is(Items.IRON_PICKAXE) && off.getCount()==1 && off.getDamageValue()==11
                && (restart || off==hook.tool),"missing original pickaxe");
        Lab.finish(level,restart?"loan blocked":"loan stopped");
    }
}

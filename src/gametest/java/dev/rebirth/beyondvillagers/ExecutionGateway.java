package dev.rebirth.beyondvillagers;

import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.util.FakePlayer;
import static net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.*;

/** Single-server-thread lab adapter. Only the operator-supplied fixture block is authorized. */
final class ExecutionGateway {
    enum Feedback { OBSERVED, UNCONFIRMED, UNSUPPORTED }

    private final ProbeMob actor;
    private final ServerLevel world;
    private final FakePlayer hand;
    private final BlockPos authorized;
    private BlockState mining;
    private ItemStack tool;
    private long last = -1;
    private float progress;

    ExecutionGateway(ProbeMob actor, BlockPos authorized) {
        this.actor = actor;
        this.authorized = authorized.immutable();
        world = (ServerLevel)actor.level();
        if (!world.getServer().isSameThread()) throw new IllegalStateException();
        hand = new FakePlayer(world,new GameProfile(actor.identity().id(),"RebirthProbe"));
        hand.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
    }

    private boolean valid() {
        return world.getServer().isSameThread() && actor.isAlive() && !actor.isRemoved()
                && actor.level()==world && world.getEntity(actor.getUUID())==actor
                && !actor.inTransit && !actor.executing && !actor.quarantined && actor.getActiveEffects().isEmpty()
                && hand.gameMode.getGameModeForPlayer()==GameType.SURVIVAL
                && !hand.getAbilities().instabuild && !hand.getAbilities().flying
                && !hand.hasPermissions(1) && !hand.isSpectator();
    }

    // Move ownership of carried slots for a synchronous vanilla call. Never copy a material stack.
    private Feedback invoke(Function<FakePlayer,Feedback> call) {
        if (!valid()) return Feedback.UNCONFIRMED;
        actor.executing=true;
        var inv=hand.getInventory();
        try {
            hand.moveTo(actor.getX(),actor.getY(),actor.getZ(),actor.getYRot(),actor.getXRot());
            hand.setOnGround(actor.onGround());
            var held=actor.getMainHandItem();
            actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            inv.setItem(0,held);
            for (int i=1;i<36;i++) inv.setItem(i,actor.bag.set(i-1,ItemStack.EMPTY));
            return call.apply(hand);
        } catch (RuntimeException ex) {
            actor.quarantined=true;
            throw ex;
        } finally {
            actor.setItemSlot(EquipmentSlot.MAINHAND,inv.removeItemNoUpdate(0));
            for (int i=1;i<36;i++) actor.bag.set(i-1,inv.removeItemNoUpdate(i));
            actor.executing=false;
        }
    }

    private Optional<BlockHitResult> target(BlockPos pos) {
        if (!valid() || !pos.equals(authorized) || !world.hasChunkAt(pos)
                || !world.getWorldBorder().isWithinBounds(pos) || !world.mayInteract(hand,pos))
            return Optional.empty();
        Vec3 from=actor.getEyePosition();
        Vec3 center=Vec3.atCenterOf(pos);
        if (from.distanceTo(center)>hand.getBlockReach() || !actor.onGround() || actor.isInWater())
            return Optional.empty();
        if (!world.hasChunksAt(actor.blockPosition(),pos)) return Optional.empty();
        Vec3 end=from.add(actor.getLookAngle().scale(from.distanceTo(center)));
        var hit=world.clip(new ClipContext(from,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,actor));
        if (hit.getType()!=HitResult.Type.BLOCK || !pos.equals(hit.getBlockPos())) return Optional.empty();
        return Optional.of(hit);
    }

    Feedback place(BlockPos support) {
        var hit=target(support);
        if (hit.isEmpty() || mining!=null || !actor.getMainHandItem().is(Items.COBBLESTONE))
            return Feedback.UNCONFIRMED;
        var dest=support.relative(hit.get().getDirection());
        if (!world.hasChunkAt(dest) || !world.mayInteract(hand,dest) || !world.isEmptyBlock(dest)
                || !world.getWorldBorder().isWithinBounds(dest)) return Feedback.UNCONFIRMED;
        return invoke(p -> {
            int before=p.getMainHandItem().getCount();
            var result=p.gameMode.useItemOn(p,world,p.getMainHandItem(),InteractionHand.MAIN_HAND,hit.get());
            return result.consumesAction() && world.getBlockState(dest).is(Blocks.COBBLESTONE)
                    && p.getMainHandItem().getCount()==before-1 ? Feedback.OBSERVED : Feedback.UNCONFIRMED;
        });
    }

    Feedback mineStep(BlockPos pos) {
        long now=actor.active();
        if (last==now) return Feedback.UNCONFIRMED;
        var hit=target(pos);
        if (hit.isEmpty() || (mining!=null && (last+1!=now || world.getBlockState(pos)!=mining
                || tool!=actor.getMainHandItem()))) {
            mining=null;
            return Feedback.UNCONFIRMED;
        }
        last=now;
        var block=world.getBlockState(pos);
        if (!block.is(Blocks.STONE) || !actor.getMainHandItem().is(Items.IRON_PICKAXE))
            return Feedback.UNSUPPORTED;
        boolean start=mining==null;
        if (start) { mining=block; tool=actor.getMainHandItem(); progress=0; }
        return invoke(p -> {
            var mode=p.gameMode;
            var face=hit.get().getDirection();
            mode.tick();
            if (start) mode.handleBlockBreakAction(pos,START_DESTROY_BLOCK,face,world.getMaxBuildHeight(),0);
            progress+=block.getDestroyProgress(p,world,pos);
            if (progress<1) return Feedback.UNCONFIRMED;
            mining=null;
            mode.handleBlockBreakAction(pos,STOP_DESTROY_BLOCK,face,world.getMaxBuildHeight(),0);
            return world.isEmptyBlock(pos) ? Feedback.OBSERVED : Feedback.UNCONFIRMED;
        });
    }

    Feedback pickup(ItemEntity item) {
        if (!valid() || mining!=null || item.level()!=world || !item.isAlive()
                || item.hasPickUpDelay() || !actor.getBoundingBox().intersects(item.getBoundingBox()))
            return Feedback.UNCONFIRMED;
        return invoke(p -> {
            var type=item.getItem().getItem();
            int before=p.getInventory().countItem(type);
            int count=item.getItem().getCount();
            item.playerTouch(p);
            // Minecraft restores the removed entity's count for subsequent event reporting.
            int taken=count-(item.isRemoved()?0:item.getItem().getCount());
            int gained=p.getInventory().countItem(type)-before;
            if (taken!=gained) actor.quarantined=true;
            return taken>0 && taken==gained ? Feedback.OBSERVED : Feedback.UNCONFIRMED;
        });
    }

    Feedback dropOne() {
        if (mining!=null || !valid() || actor.getMainHandItem().isEmpty()) return Feedback.UNCONFIRMED;
        return invoke(p -> {
            int before=p.getMainHandItem().getCount();
            return p.drop(false) && p.getMainHandItem().getCount()==before-1
                    ? Feedback.OBSERVED : Feedback.UNCONFIRMED;
        });
    }
}

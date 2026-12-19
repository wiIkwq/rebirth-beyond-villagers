package dev.rebirth.beyondvillagers;

import com.mojang.authlib.GameProfile;
import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Actions;
import dev.rebirth.beyondvillagers.awake.Experience.Context;
import dev.rebirth.beyondvillagers.foundation.Rcm.Ref;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.eventbus.api.Event.Result;
import static dev.rebirth.beyondvillagers.awake.Actions.State.*;

/** Server thread. One in-flight primitive. No navigation or target discovery here. */
class BodyAction {
    record Area(ServerLevel level,BlockPos center,int radius,BooleanSupplier authority) {
        Area { if(radius<1 || radius>12) throw new IllegalArgumentException(); }
        boolean contains(BlockPos p) { return center.distManhattan(p)<=radius; }
        boolean permits(Villager v,BlockPos target) {
            return v.level()==level && contains(v.blockPosition()) && contains(target) && authority.getAsBoolean()
                    && level.hasChunksAt(v.blockPosition(),target) && level.getWorldBorder().isWithinBounds(target);
        }
    }
    final Residents owner;
    final Villager body;
    final Area area;
    final Step step;
    final BlockPos target;
    final ItemEntity loose;
    final UUID operation=UUID.randomUUID();
    State state=REQUESTED;
    // Verify only an already completed pickup against this synchronous destruction.
    // This handle is never part of the planner's input or used for target selection.
    private static final ThreadLocal<BodyAction> destroying=new ThreadLocal<>();
    private boolean ambiguous;
    private ItemEntity emitted;
    static void joined(ItemEntity item) {
        var current=destroying.get();
        if(current==null || item.level()!=current.area.level() || !item.blockPosition().equals(current.target)) return;
        if(current.emitted!=null) current.ambiguous=true;
        current.emitted=item;
    }
    ItemEntity soleEmission() { return ambiguous?null:emitted; }
    private FakePlayer hand;
    private BlockState original;
    private ItemStack tool;
    private float progress;
    private int cracks=-1;
    private void clearCracks() {
        if(cracks>=0) {
            area.level.destroyBlockProgress(body.getId(),target,-1);
            cracks=-1;
        }
    }
    private long last=-1;
    private MotorControl motor;
    double distance() { return motor==null?0:motor.distance(); }
    private boolean entered;
    int age,gained,guardWait;
    final Context context;
    final Ref initialHand;
    boolean uninterrupted=true;
    private Vec3 expected;
    static Context walkingContext(Villager v) {
        double speed=v.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        return v.onGround() && !v.isInWater() && !moving(v) && v.getMainHandItem().isEmpty()
                && speed*Actions.WALK_FACTOR>=Actions.WALK_CAP
                && v.getActiveEffects().stream().allMatch(e->e.getEffect()==net.minecraft.world.effect.MobEffects.NIGHT_VISION)
                ?Context.FLAT_EMPTY:Context.OTHER;
    }
    static Context startContext(Villager v) {
        return v.position().distanceToSqr(Vec3.atBottomCenterOf(v.blockPosition()))<=Actions.ARRIVAL*Actions.ARRIVAL
                ?walkingContext(v):Context.OTHER;
    }
    Detail rejection=Detail.UNVERIFIED;
    private State reject(Detail reason) {
        rejection=reason;
        return FAILED;
    }

    BodyAction(Residents owner,Area area,Step step,ItemEntity loose) {
        this.owner=owner;
        this.body=owner.body;
        this.area=area;
        this.step=step;
        var p=step.target();
        target=new BlockPos(p.x(),p.y(),p.z());
        this.loose=loose;
        initialHand=WorkSight.item(body.getMainHandItem());
        expected=body.position();
        context=step.action()==Definition.MOVE_TO && step.leg().ordinary() && !step.half() && target.getY()==body.blockPosition().getY()
                && target.distManhattan(body.blockPosition())==1?startContext(body):Context.OTHER;
    }
    static boolean moving(Villager body) {
        return body.getDeltaMovement().horizontalDistance()>.06;
    }
    boolean valid() {
        return Residents.active.get(body.getUUID())==owner && body.isAlive() && !body.isRemoved()
                && !body.isSleeping() && !body.isPassenger() && !body.isTrading() && !body.isInWater()
                && !body.isBaby() && (step.action()==Definition.MOVE_TO
                ?area.contains(target) && area.permits(body,body.blockPosition()):area.permits(body,target));
    }
    void cancel() {
        clearCracks();
        if(state==REQUESTED || state==EXECUTING || state==PREPARING || state==VALIDATING || state==SUSPENDED)
            state=entered?OUTCOME_UNCERTAIN:CANCELLED;
    }
    State tick(long tick) {
        if(!area.level.getServer().isSameThread()) throw new IllegalStateException();
        if(entered || last==tick || state!=REQUESTED && state!=EXECUTING) return state;
        try {
            if(step.action().material() && !admitted()) return state=FAILED;
            return advance(tick);
        } catch(RuntimeException failure) {
            if(step.action().material()) state=OUTCOME_UNCERTAIN;
            throw failure;
        } finally { if(state!=EXECUTING) clearCracks(); }
    }
    private State advance(long tick) {
        if(last>=0 && tick!=last+1 || ++age>240) return state=reject(Detail.TIME_LIMIT);
        last=tick;
        state=VALIDATING;
        if(!valid() || step.action().material() && OperationGuard.isolated(body)) return state=FAILED;
        state=PREPARING;
        if(step.action().material() && hand==null) {
            hand=step.action()==Definition.PICKUP_ITEM?new PickupHand():new FakePlayer(area.level,new GameProfile(body.getUUID(),"RebirthHand"));
            hand.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }
        if(hand!=null) {
            if(!body.onGround() && !area.level.noCollision(body,body.getBoundingBox().move(0,-.001,0)))
                body.move(MoverType.SELF,new Vec3(0,-.001,0));
            hand.moveTo(body.getX(),body.getY(),body.getZ(),body.getYRot(),body.getXRot());
            hand.setOnGround(body.onGround());
            if(!body.onGround() || moving(body) ||
                    hand.hasPermissions(1) || hand.getAbilities().instabuild || hand.getAbilities().flying
                    || hand.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL
                    || !area.level.mayInteract(hand,loose==null?target:loose.blockPosition())) return state=FAILED;
        }
        state=EXECUTING;
        entered=true;
        try {
            var outcome=switch(step.action()) {
                case MOVE_TO -> walk();
                case LOOK_AT -> { body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                        aim()); yield facing()?COMPLETED:FAILED; }
                case OBSERVE -> !facing()?reject(Detail.INVALID_STEP):
                        owner.perception.inspect(owner,step.target())?COMPLETED:reject(Detail.NO_EVIDENCE);
                case WAIT -> age>=step.action().ticks?COMPLETED:EXECUTING;
                case EQUIP_ITEM -> equip();
                case BREAK_BLOCK -> mine();
                case PICKUP_ITEM -> pickup();
            };
            if(state==OUTCOME_UNCERTAIN) return state;
            if(outcome==COMPLETED) state=VERIFYING;
            return state=outcome;
        } catch(RuntimeException ex) {
            state=OUTCOME_UNCERTAIN;
            throw ex;
        } finally { entered=false; }
    }

    static boolean bottomSlab(BlockState surface) {
        return surface.getBlock() instanceof net.minecraft.world.level.block.SlabBlock &&
                surface.getValue(net.minecraft.world.level.block.SlabBlock.TYPE)==net.minecraft.world.level.block.state.properties.SlabType.BOTTOM
                && surface.getFluidState().isEmpty();
    }
    private double nearest=Double.POSITIVE_INFINITY;
    private int progressed;
    private State walk() {
        var level=area.level;
        if(context==Context.FLAT_EMPTY && (walkingContext(body)!=context || expected.distanceToSqr(body.position())>1e-8))
            uninterrupted=false;
        boolean slab=step.half();
        Vec3 d=Vec3.atBottomCenterOf(target).add(0,slab?.5:0,0).subtract(body.position());
        double dist=d.horizontalDistance();
        if(dist<nearest-.01) { nearest=dist; progressed=age; }
        if(age>36 && (context==Context.FLAT_EMPTY || age>96 || age-progressed>8))
            return reject(Detail.TIME_LIMIT);
        if(dist>step.leg().length()+.6 || Math.abs(d.y)>.55) return FAILED;
        if(motor==null) motor=new MotorControl(body,area,target);
        double endY=target.getY()+(slab?.5:0);
        // A rise onto an adjacent slab needs headroom before the step starts.
        if(slab && step.leg().length()==1 && dist<=1+Actions.ARRIVAL
                && (!level.hasChunkAt(target) || !bottomSlab(level.getBlockState(target))
                    || !level.noCollision(body,body.getBoundingBox().move(d)))) return FAILED;
        if(!body.onGround()) {
            uninterrupted=false;
            return motor.settle(endY)?EXECUTING:FAILED;
        }
        // The remote endpoint is a hypothesis. Validate only the swept body until arrival.
        if(dist<Actions.ARRIVAL) {
            if(Math.abs(d.y)>=.02 || !motor.atRest(endY)) return FAILED;
            var surface=level.getBlockState(target);
            return (slab?bottomSlab(surface):surface.isAir())?COMPLETED:FAILED;
        }
        if(!step.leg().ordinary() && expected.subtract(body.position()).horizontalDistanceSqr()>1e-8) return FAILED;
        var control=step.leg().steer(d.x,d.z,step.target());
        var actual=motor.drive(control,dist,endY);
        if(actual==null) return FAILED;
        expected=body.position();
        if(Math.abs(actual.y)>1e-5 || Math.abs(actual.horizontalDistance()-Math.min(Actions.WALK_CAP,dist))>1e-5)
            uninterrupted=false;
        return EXECUTING;
    }
    private Vec3 aim() {
        var center=Vec3.atCenterOf(target);
        if(step.object()==null || step.object().kind()!=dev.rebirth.beyondvillagers.foundation.Rcm.Kind.BLOCK
                || target.getY()!=body.blockPosition().getY()) return center;
        // From adjacent ground the ray to the centre can enter the log above first.
        var toward=body.position().subtract(center).multiply(1,0,1).normalize();
        return center.add(toward.scale(.18)).add(0,-.22,0);
    }
    private boolean facing() {
        return body.getLookAngle().dot(aim().subtract(body.getEyePosition()).normalize())>.98;
    }
    private BlockHitResult hit() {
        return area.level.clip(new ClipContext(body.getEyePosition(),aim(),
                ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,body));
    }
    OperationGuard guard;
    boolean admitted() {
        return guard!=null && guard.admit(this,WorldClock.of(body.getServer()).tick());
    }
    boolean commit() {
        return state==EXECUTING && valid() && guard.consume(owner.id,WorldClock.of(body.getServer()).tick());
    }
    private State equip() {
        var bag=body.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) {
            var s=bag.getItem(i);
            if(s.is(Items.IRON_PICKAXE) && matches(s,step.object())) {
                if(!commit()) return FAILED;
                var old=body.getMainHandItem();
                body.setItemSlot(EquipmentSlot.MAINHAND,bag.removeItemNoUpdate(i));
                bag.setItem(i,old);
                return body.getMainHandItem()==s?COMPLETED:OUTCOME_UNCERTAIN;
            }
        }
        return FAILED;
    }
    static boolean matches(ItemStack s,Ref id) {
        return !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(id.key());
    }
    private State mine() {
        var l=area.level;
        var b=l.getBlockState(target);
        var held=body.getMainHandItem();
        // Deserialised empty hands need not be the EMPTY singleton. Keep exact
        // identity for every real tool, including one borrowed across ticks.
        if(held.isEmpty()) held=ItemStack.EMPTY;
        // During the admission wait vanilla body yaw can move away from LOOK_AT.
        body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,aim());
        var contact=hit();
        if(target.equals(body.blockPosition().below())) return reject(Detail.INVALID_STEP);
        if(original!=null && original!=b) return reject(Detail.TARGET_CHANGED);
        if(!facing() || body.getEyePosition().distanceTo(Vec3.atCenterOf(target))>hand.getBlockReach()
                || !contact.getBlockPos().equals(target) || contact.getType()!=HitResult.Type.BLOCK
                || !BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString().equals(step.object().key())
                || !(b.is(Blocks.OAK_LOG) || b.is(Blocks.DIRT) || b.is(Blocks.STONE))
                || body.getActiveEffects().stream().anyMatch(e->e.getEffect()!=net.minecraft.world.effect.MobEffects.NIGHT_VISION)
                || !held.isEmpty() && !held.is(Items.IRON_PICKAXE)
                || original!=null && (original!=b || held!=tool)) return FAILED;
        // A hook can claim MAINHAND while the proxy holds the actual stack.
        // Do not start a loan without an independent physical return slot.
        if(!held.isEmpty() && !body.getOffhandItem().isEmpty() && emptySlot()<0)
            return reject(Detail.UNVERIFIED);
        original=b;
        tool=held;
        var before=held.copy();
        try {
            body.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            hand.setItemSlot(EquipmentSlot.MAINHAND,held);
            if(!hand.hasCorrectToolForDrops(b) || b.getDestroySpeed(l,target)<0) return FAILED;
            if(age==1) {
                var event=ForgeHooks.onLeftClickBlock(hand,target,contact.getDirection(),
                        net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
                if(!borrowedIntact(held) || !ItemStack.matches(before,held) || l.getBlockState(target)!=b)
                    return OUTCOME_UNCERTAIN;
                if(event.isCanceled() || event.getUseBlock()==Result.DENY || event.getUseItem()==Result.DENY) return reject(Detail.POLICY);
            }
            progress+=b.getDestroyProgress(hand,l,target);
            int stage=Math.min(9,(int)(progress*10));
            if(cracks!=stage) l.destroyBlockProgress(body.getId(),target,cracks=stage);
            if(age%6==1) body.swing(net.minecraft.world.InteractionHand.MAIN_HAND,true);
            if(progress<1) return EXECUTING;
            if(l.getBlockState(target)!=b || !commit()) return FAILED;
            boolean ok;
            var outer=destroying.get();
            destroying.set(this);
            try { ok=hand.gameMode.destroyBlock(target); }
            finally { if(outer==null) destroying.remove(); else destroying.set(outer); }
            if(!borrowedIntact(held) || !ok && !ItemStack.matches(before,held)) return OUTCOME_UNCERTAIN;
            if(ok && l.isEmptyBlock(target)) return COMPLETED;
            return !ok && l.getBlockState(target)==b?FAILED:OUTCOME_UNCERTAIN;
        } finally {
            returnLoan();
        }
    }

    private int emptySlot() {
        var bag=body.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) if(bag.getItem(i).isEmpty()) return i;
        return -1;
    }

    private boolean owns(ItemStack stack) {
        for(var slot:body.getAllSlots()) if(slot==stack) return true;
        var bag=body.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) if(bag.getItem(i)==stack) return true;
        return false;
    }

    private void returnLoan() {
        if(borrowedIntact(tool)) {
            returnStack(hand.getInventory().removeItemNoUpdate(0));
            return;
        }
        var inventory=hand.getInventory();
        // The proxy starts empty. A hook can move the actual loan to a different slot.
        // Discharge each distinct physical reference once, including a replacement.
        var slots=new java.util.ArrayList<ItemStack>();
        for(int i=0;i<inventory.getContainerSize();i++) {
            var stack=inventory.removeItemNoUpdate(i);
            if(stack.isEmpty() || slots.stream().anyMatch(other->other==stack)) continue;
            if(stack==tool) slots.add(0,stack);
            else slots.add(stack);
        }
        int next=0;
        try {
            while(next<slots.size()) returnStack(slots.get(next++));
        } finally {
            while(next<slots.size()) {
                var pending=slots.get(next++);
                if(!pending.isEmpty() && !owns(pending)) OperationGuard.retain(this,pending);
            }
        }
    }

    private void returnStack(ItemStack returned) {
        if(returned.isEmpty()) return; // Broken or transferred by Forge. Never recreate from the snapshot.
        if(owns(returned)) return;
        var bag=body.getInventory();
        if(body.getMainHandItem().isEmpty()) body.setItemSlot(EquipmentSlot.MAINHAND,returned);
        else {
            int free=emptySlot();
            if(free>=0) bag.setItem(free,returned);
            else if(body.getOffhandItem().isEmpty()) body.setItemSlot(EquipmentSlot.OFFHAND,returned);
            // A second mutation consumed even the spare slot. Transfer only the original stack.
            else {
                // Keep a reference through a cancelled join. A removed or replaced
                // stack is outside our custody and must never be reconstructed.
                state=OUTCOME_UNCERTAIN;
                var drop=new ItemEntity(area.level,body.getX(),body.getY(),body.getZ(),returned);
                drop.setDefaultPickUpDelay();
                try {
                    if(body.captureDrops()!=null) body.captureDrops().add(drop);
                    else area.level.addFreshEntity(drop);
                } finally {
                    if(!drop.isAddedToWorld() && !drop.isRemoved() && drop.getItem()==returned
                            && !returned.isEmpty() && (body.captureDrops()==null || !body.captureDrops().contains(drop))) {
                        drop.setItem(ItemStack.EMPTY);
                        if(!owns(returned)) OperationGuard.retain(this,returned);
                    }
                }
            }
        }
    }

    private boolean borrowedIntact(ItemStack held) {
        var inv=hand.getInventory();
        if(!body.getMainHandItem().isEmpty() || inv.selected!=0 || inv.getItem(0)!=held && !held.isEmpty()) return false;
        if(held.isEmpty() && !inv.getItem(0).isEmpty()) return false;
        for(int i=1;i<inv.getContainerSize();i++) if(!inv.getItem(i).isEmpty()) return false;
        return true;
    }

    private boolean reachableItem() {
        return loose!=null && loose.level()==area.level && loose.isAlive()
                && body.getBoundingBox().inflate(1,.5,1).intersects(loose.getBoundingBox())
                && area.permits(body,loose.blockPosition()) && area.level.mayInteract(hand,loose.blockPosition())
                && VoxelSensor.exposed(body,loose) && body.hasLineOfSight(loose)
                && matches(loose.getItem(),step.object()) && !loose.getItem().hasTag();
    }
    private State pickup() {
        if(loose==null) return reject(Detail.NO_EVIDENCE);
        if(loose.isRemoved()) return reject(Detail.TARGET_CHANGED);
        if(!reachableItem()) return reject(Detail.NO_EVIDENCE);
        if(loose.hasPickUpDelay()) return age<30?EXECUTING:reject(Detail.TIME_LIMIT);
        var bag=body.getInventory();
        var inv=hand.getInventory();
        var stack=loose.getItem();
        var type=stack.getItem();
        int count=stack.getCount(),before=bag.countItem(type),space=0;
        for(int i=0;i<bag.getContainerSize();i++) {
            var slot=bag.getItem(i);
            if(slot.isEmpty() || ItemStack.isSameItemSameTags(slot,stack))
                space+=stack.getMaxStackSize()-slot.getCount();
        }
        if(space<=0 || count>stack.getMaxStackSize()) return FAILED;
        if(!commit()) return FAILED;
        loose.playerTouch(hand);
        gained=bag.countItem(type)-before;
        int removed=count-(loose.isRemoved()?0:loose.getItem().getCount());
        if(removed!=gained || !inv.isEmpty()) return OUTCOME_UNCERTAIN;
        return gained>0?COMPLETED:FAILED;
    }

    // playerTouch retains target, delay, cancellation and notification semantics.
    // Only the actual add call is routed to the villager's real container.
    private final class PickupHand extends FakePlayer {
        private final net.minecraft.world.entity.player.Inventory bridge=new net.minecraft.world.entity.player.Inventory(this) {
            @Override public boolean add(ItemStack s) {
                if(state!=EXECUTING || !valid() || loose.getItem()!=s || !reachableItem()) return false;
                int n=s.getCount();
                var rest=body.getInventory().addItem(s);
                s.setCount(rest.getCount());
                transferred=n-s.getCount();
                return transferred>0;
            }
        };
        // ItemEntity calls take after Inventory.add and before discard. Use the real
        // tracked entity as packet recipient, once, for the verified amount only.
        private int transferred;
        @Override public void take(Entity entity,int amount) {
            if(entity==loose && amount>0 && transferred==amount) {
                transferred=0;
                body.take(entity,amount);
            }
        }
        PickupHand() { super(area.level,new GameProfile(body.getUUID(),"RebirthHand")); }
        @Override public net.minecraft.world.entity.player.Inventory getInventory() {
            return bridge==null?super.getInventory():bridge;
        }
    }
}

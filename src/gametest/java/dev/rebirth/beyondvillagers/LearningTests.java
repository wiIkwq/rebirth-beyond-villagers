package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class LearningTests {
    @GameTest(template="lab",timeoutTicks=260)
    public static void individualMemory(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        v.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(0,-.01,0));
        var level=h.getLevel();
        a.experience.mode=Mode.ON;
        var drop=new ItemEntity(level,v.getX(),v.getY()+.05,v.getZ()+4,new ItemStack(Items.DIRT));
        drop.setDeltaMovement(0,0,0);
        level.addFreshEntity(drop);
        var m=a.mind=new Awakening(a,zone(a),DIRT,1);
        boolean[] retiring={false};
        h.onEachTick(()->{
            if(retiring[0] || m.phase!=Awakening.Phase.COMPLETED) return;
            var learned=a.experience.state();
            h.assertTrue(learned.total()==4 && m.count()==1,"four confirmed steps "+m.feedback);
            var first=m.feedback.getFirst();
            h.assertTrue(first.baseline()==10 && first.prediction()==10 && !first.achieved()
                    && first.step().action()==Definition.MOVE_TO && first.guardWait()==0,"credit");
            h.assertTrue(Observer.diagnostics(a).toString().contains("SUPPORTED"),"support in observer");
            v.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_PICKAXE));
            h.assertTrue(BodyAction.startContext(v)==Context.OTHER,"nonempty hand");
            v.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            retiring[0]=true;
            a.disable();
            h.startSequence()
                    .thenWaitUntil(()->h.assertTrue(a.journal.idle(),"terminal journal still pending"))
                    .thenExecute(()->{
                        var again=Residents.enable(v);
                        h.assertTrue(again!=null && again.experience.state().equals(learned),"deactivation");
                        again.disable();
                        var tag=v.saveWithoutId(new CompoundTag());
                        var restored=EntityType.VILLAGER.create(level);
                        v.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
                        restored.load(tag);
                        var raw=restored.getPersistentData();
                        long now=WorldClock.of(level.getServer()).tick().value();
                        var copy=new IndividualMemory(raw,a.id,now);
                        copy.mode=Mode.ON;
                        copy.accept(first);
                        h.assertTrue(restored.getUUID().equals(a.id.id()) && copy.state().equals(learned),"entity NBT and replay");
                        h.assertTrue(copy.snapshot(now,Context.OTHER).ticks()==10,"context");
                        for(var foreign:List.of(new AgentId(UUID.randomUUID(),a.id.id()),new AgentId(a.id.world(),UUID.randomUUID())))
                            h.assertTrue(!new IndividualMemory(raw,foreign,now).error().isEmpty(),"wrong owner");
                        var bytes=raw.getByteArray(IndividualMemory.KEY);
                        for(int i:new int[]{0,4,80,-1,-2}) {
                            var bad=i==-1?new byte[1025]:i==-2?new byte[10]:bytes.clone();
                            if(i>=0) {
                                bad[i]^=1;
                                if(i<80) {
                                    var digest=GuardFile.digest();
                                    digest.update(bad,0,bad.length-32);
                                    System.arraycopy(digest.digest(),0,bad,bad.length-32,32);
                                }
                            }
                            raw.putByteArray(IndividualMemory.KEY,bad);
                            var invalid=new IndividualMemory(raw,a.id,now);
                            invalid.mode=Mode.ON;
                            invalid.accept(first);
                            h.assertTrue(invalid.snapshot(now,Context.FLAT_EMPTY).basis()==Basis.INCOMPATIBLE
                                    && Arrays.equals(bad,raw.getByteArray(IndividualMemory.KEY)),"quarantine "+i);
                        }
                        System.out.println("EL_RESTORE,"+learned.total()+","+bytes.length+",owner,world,version,rule,checksum,size,replay");
                    }).thenSucceed();
        });
    }

    @GameTest(template="lab",timeoutTicks=180)
    public static void staleWalkingContext(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        v.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(0,-.01,0));
        a.experience.mode=Mode.ON;
        var drop=new ItemEntity(h.getLevel(),v.getX(),v.getY()+.05,v.getZ()+2,new ItemStack(Items.DIRT));
        drop.setDeltaMovement(0,0,0);
        h.getLevel().addFreshEntity(drop);
        var m=a.mind=new Awakening(a,zone(a),DIRT,1);
        var speed=v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        double normal=speed.getBaseValue();
        h.onEachTick(()->{
            if(m.pending!=null) speed.setBaseValue(.1);
            h.assertTrue(m.actions==0 && m.plan==null && a.experience.state().total()==0,"stale walk published");
            if(m.reason.equals("STALE deadline")) speed.setBaseValue(normal);
            if(!m.reason.equals("STALE observations")) return;
            speed.setBaseValue(normal);
            a.disable();
            h.succeed();
        });
    }
}

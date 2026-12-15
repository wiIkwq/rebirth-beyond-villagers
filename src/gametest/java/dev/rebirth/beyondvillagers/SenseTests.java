package dev.rebirth.beyondvillagers;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.sounds.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class SenseTests {
    @GameTest(template="lab")
    public static void hears(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,2,2,3);
        var a=Residents.enable(v);
        var l=h.getLevel();
        var p=BlockPos.containing(v.getEyePosition());
        Runnable sound=()->l.playSound(null,p.east(4),SoundEvents.BELL_BLOCK,SoundSource.BLOCKS,1,1);
        var origin=v.getEyePosition();
        for(int i=0;i<6;i++)
            l.playSound(null,origin.x+3.875,origin.y,origin.z,SoundEvents.BELL_BLOCK,
                    SoundSource.BLOCKS,.25f,1);
        sound.run();
        l.setBlockAndUpdate(p.east(2),Blocks.STONE.defaultBlockState());
        sound.run();
        l.playSound(null,p.east(6),SoundEvents.BELL_BLOCK,SoundSource.BLOCKS,.01f,1);
        var tick=WorldClock.of(l.getServer()).tick().value();
        var list=a.hearing.since(tick);
        h.assertTrue(list.size()==2 && list.get(0).intensity()>list.get(1).intensity(),"sound "+list);
        h.assertTrue(a.hearing.since(tick+41).isEmpty(),"expiration");
        a.disable();
        h.succeed();
    }

    @GameTest(template="lab")
    public static void self(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,2,2,3);
        var first=SelfSensor.read(v);
        v.setHealth(7);
        v.getInventory().setItem(3,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD,2));
        var second=SelfSensor.read(v);
        v.getInventory().clearContent();
        h.assertTrue(first.health()!=second.health() && second.health()==7 && first.contents().isEmpty(),"state");
        h.assertTrue(second.contents().get(0).quantity()==2 && SelfSensor.read(v).contents().isEmpty(),"alias");
        h.succeed();
    }
}

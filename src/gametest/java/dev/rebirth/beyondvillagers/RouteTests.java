package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public final class RouteTests {
    @GameTest(template="lab",batch="routes",timeoutTicks=1100)
    public static void adaptiveTravel(GameTestHelper h) {
        var p=AwakeTests.isolatedFloor(h,true);
        var l=h.getLevel();
        var a=AwakeTests.resident(h,p);
        var area=new BodyAction.Area(l,p,10,()->true);
        var target=VoxelSensor.cell(p.offset(3,0,4));
        var hidden=p.west(3);
        l.setBlockAndUpdate(hidden,Blocks.CHEST.defaultBlockState());
        var chest=(ChestBlockEntity)l.getBlockEntity(hidden);
        var before=WorkSight.travel(a,area);
        chest.setItem(0,new ItemStack(Items.DIAMOND,12));
        var after=WorkSight.travel(a,area);
        h.assertTrue(before.view().equals(after.view()) && before.scene().equals(after.scene()),"hidden inventory");
        var proposal=Planning.travel(before.view(),before.scene(),target,true).orElseThrow();
        h.assertTrue(proposal.comparable() && proposal.equals(Planning.travel(after.view(),after.scene(),target,true)
                .orElseThrow()),"different decision");
        a.experience.experimental=Mode.ON;
        var goal=a.travel=new Travel(a,area,target);
        h.onEachTick(()->{
            if(!goal.terminal()) return;
            h.assertTrue(goal.phase==Travel.Phase.DONE && goal.plannedAt<goal.firstMotion &&
                    goal.published && goal.chosenB && goal.runs.size()>=4 && goal.runs.size()<=8,
                    "research "+goal.reason+" "+goal.status+" "+goal.runs);
            h.assertTrue(goal.owner.body.blockPosition().equals(p.offset(3,0,4)) &&
                    chest.getItem(0).getCount()==12 && a.body.getInventory().isEmpty(),"real effect");
            long now=WorldClock.of(l.getServer()).tick().value();
            var data=a.body.getPersistentData().copy();
            var restored=new IndividualMemory(data,a.id,now);
            var book=restored.routes();
            h.assertTrue(restored.experimental==Mode.OFF && book.equals(a.experience.routes()),"restore");
            restored.experimental=Mode.FROZEN;
            h.assertTrue(!restored.remember(book.pairs(),now),"frozen");
            var bytes=data.getByteArray(IndividualMemory.ROUTE_KEY).clone();
            bytes[bytes.length/2]^=1;
            data.putByteArray(IndividualMemory.ROUTE_KEY,bytes);
            var damaged=new IndividualMemory(data,a.id,now);
            damaged.experimental=Mode.ON;
            h.assertTrue(!damaged.routeError().isEmpty() && damaged.routes().pairs().isEmpty()
                    && !damaged.remember(book.pairs(),now) && Arrays.equals(bytes,data.getByteArray(IndividualMemory.ROUTE_KEY))
                    && damaged.error().isEmpty() && damaged.observationError().isEmpty() && damaged.reportError().isEmpty(),
                    "local quarantine");
            chest.clearContent();
            l.setBlockAndUpdate(hidden,Blocks.AIR.defaultBlockState());
            a.disable();
            a.body.discard();
            AwakeTests.isolatedFloor(h,false);
            h.succeed();
        });
    }
}

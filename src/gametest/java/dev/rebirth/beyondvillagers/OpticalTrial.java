package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.awake.Planning;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

final class OpticalTrial {
    private record Reading(WorkSight sight,Planning.Plan plan) {}

    static void verify(ServerLevel level,BlockPos origin) {
        var v=BoundaryTests.spawn(level,origin);
        var a=Residents.enable(v);
        var target=origin.south(2);
        var area=AwakeTests.zone(a);
        var wanted=new Ref(Kind.ITEM,"minecraft:cobblestone");
        var goal=new Goal(new Ref(Kind.GOAL,"rebirth:stock"),new HasAtLeast(wanted,new Quantity(1,Unit.ITEMS)));
        var catalog=RebirthBeyondVillagers.FKB.active(level.getServer());
        v.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_PICKAXE));
        class Fixture {
            Reading read(BlockState state) {
                level.setBlockAndUpdate(target,state);
                var s=WorkSight.read(a,area,catalog,wanted);
                return new Reading(s,Planning.solve(s.view(),new Planning.Input(goal,s.scene(),catalog.harvest(),Set.of(),Set.of(),512)));
            }
            void compare(String label,Reading x,Reading y) {
                boolean view=x.sight.view().equals(y.sight.view());
                boolean same=x.sight.equivalent(y.sight) && x.sight.outside()==y.sight.outside();
                boolean plan=x.plan.equals(y.plan);
                System.out.println("OPTICS,"+label+","+view+","+same+","+plan+","+x.plan.status()+","+y.plan.status());
                Lab.require(view && same && plan,label+" hidden difference");
            }
        }
        try {
            var f=new Fixture();
            var note=Blocks.NOTE_BLOCK.defaultBlockState();
            f.compare("note",f.read(note),f.read(note.setValue(NoteBlock.NOTE,12)));
            var dirt=f.read(Blocks.DIRT.defaultBlockState());
            var stone=f.read(Blocks.STONE.defaultBlockState());
            Lab.require(stone.plan.source()!=null && stone.plan.source().cell().equals(VoxelSensor.cell(target))
                    && !stone.plan.equals(dirt.plan),"visible control");
            var infested=f.read(Blocks.INFESTED_STONE.defaultBlockState());
            f.compare("stone",stone,infested);
            var step=stone.plan.steps().stream().filter(s->s.action()==Definition.BREAK_BLOCK).findFirst().orElseThrow();
            var result=new BodyAction(a,area,step,null).tick(1);
            Lab.require(result==State.FAILED && level.getBlockState(target).is(Blocks.INFESTED_STONE)
                    && v.getMainHandItem().is(Items.IRON_PICKAXE) && v.getMainHandItem().getDamageValue()==0
                    && v.getInventory().isEmpty(),"material effect");
        } finally {
            a.disable();
            v.discard();
            level.setBlockAndUpdate(target,Blocks.AIR.defaultBlockState());
        }
    }
}

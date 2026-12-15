package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.foundation.Clocks.SimulationTick;
import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class HiddenDestination {
    @GameTest(template="lab",batch="motor")
    public static void occludedAfterPlanning(GameTestHelper h) {
        var a=MotorTests.centered(h);
        var v=a.body;
        var l=h.getLevel();
        var area=zone(a);
        var start=v.position();
        var dest=v.blockPosition().offset(2,0,3);
        var ground=l.getBlockState(dest.below());
        var at=Vec3.atBottomCenterOf(dest);
        var item=new ItemEntity(l,at.x,at.y+.02,at.z,new ItemStack(Items.DIRT));
        item.setDeltaMovement(Vec3.ZERO);
        l.addFreshEntity(item);
        var book=RebirthBeyondVillagers.FKB.active(l.getServer());
        var sight=WorkSight.read(a,area,book,DIRT);
        var goal=new Awakening(a,area,DIRT,1).goal;
        java.util.function.Function<WorkSight,Planning.Plan> solve=s->Planning.solve(s.view(),
                new Planning.Input(goal,s.scene(),book.harvest(),Set.of(),Set.of(),512));
        var plan=solve.apply(sight);
        h.assertTrue(!plan.steps().isEmpty() && plan.steps().get(0).leg().length()>3,"long visible plan");
        for(int x=-2;x<=3;x++) for(int y=0;y<4;y++)
            l.setBlockAndUpdate(area.center().offset(x,y,2),Blocks.STONE.defaultBlockState());
        var before=WorkSight.read(a,area,book,DIRT);
        var outcomes=new HashSet<String>();
        var replans=new HashSet<Planning.Plan>();
        var views=new HashSet<Object>();
        for(String variant:List.of("open","block","ceiling","hole")) {
            v.moveTo(start.x,start.y,start.z,sight.view().pose().yaw(),sight.view().pose().pitch());
            v.move(MoverType.SELF,new Vec3(0,-.01,0));
            if(variant.equals("block")) l.setBlockAndUpdate(dest,Blocks.STONE.defaultBlockState());
            if(variant.equals("ceiling")) l.setBlockAndUpdate(dest.above(),Blocks.STONE.defaultBlockState());
            if(variant.equals("hole")) l.removeBlock(dest.below(),false);
            var input=WorkSight.read(a,area,book,DIRT);
            h.assertTrue(before.view().equals(input.view()) && before.equivalent(input),"visible difference "+variant);
            var m=new Awakening(a,area,DIRT,1);
            m.phase=Awakening.Phase.ACTIVE;
            m.plan=plan;
            m.sight=sight;
            m.rules=book.revision();
            m.planNumber=1;
            var trace=new ArrayList<Double>();
            for(int t=1;t<=36 && m.failures==0;t++) {
                m.tick(new SimulationTick(t),false);
                trace.add(v.position().distanceTo(start));
            }
            var sample=m.feedback.getLast();
            var fresh=WorkSight.read(a,area,book,DIRT);
            var retry=solve.apply(fresh);
            replans.add(retry);
            views.add(fresh.view());
            String outcome=sample.result().detail()+","+sample.ticks()+","+m.next+","+trace;
            outcomes.add(outcome);
            System.out.println("HIDDEN_DEST,"+variant+",sameInput,"+outcome+","+retry.status()+","+retry.steps().hashCode());
            h.assertTrue(m.failures==1 && v.getBoundingBox().maxZ<=area.center().getZ()+2,"wall penetration");
            l.removeBlock(dest,false);
            l.removeBlock(dest.above(),false);
            l.setBlockAndUpdate(dest.below(),ground);
        }
        System.out.println("HIDDEN_DISTINCT,"+outcomes.size()+","+views.size()+","+replans.size());
        h.assertTrue(outcomes.size()==1 && views.size()==1 && replans.size()==1,"hidden endpoint changed execution or replan");
        a.disable();
        item.discard();
        v.discard();
        h.succeed();
    }
}

package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;

/** Small unpaced hardware sample on the actual verification host. Not a dedicated server baseline. */
@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class BenchSmoke {
    @GameTest(template="lab",batch="benchmark",timeoutTicks=260)
    public static void hardwareSample(GameTestHelper h) {
        var origin=AwakeTests.isolatedFloor(h,true);
        var agents=new ArrayList<Residents>();
        for(int i=0;i<10;i++) {
            var v=BoundaryTests.spawn(h.getLevel(),origin.offset(i%5-2,0,i/5*3-2));
            var a=Residents.enable(v);
            h.assertTrue(a!=null,"activation");
            agents.add(a);
        }
        var meter=new BenchMeter[1];
        int[] peak={0};
        h.onEachTick(()->{
            var t=h.getTick();
            if(t==40) meter[0]=new BenchMeter();
            if(t>40 && t<=140) {
                meter[0].add(Lab.previousTick);
                peak[0]=Math.max(peak[0],Residents.jobs.size());
            }
            if(t==140) {
                meter[0].print("gametest");
                System.out.println("BENCH_SMOKE n=10 active=10 seed="+h.getLevel().getSeed()+" queue="+peak[0]);
                for(var a:agents) {
                    h.assertTrue(a.body.isAlive() && a.perception.criticalAt>=0,"unserved body");
                    a.disable();
                    a.body.discard();
                }
                AwakeTests.isolatedFloor(h,false);
                h.succeed();
            }
        });
    }
}

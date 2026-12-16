package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.*;
import dev.rebirth.beyondvillagers.awake.Experience.Mode;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Supplies only environment, permissions and goal. No predicted route or answer. */
final class RouteStudy {
    static final boolean restart=!Lab.mode.equals("routeStudy");
    static final boolean direct=Lab.mode.equals("routeTransfer") || Lab.mode.equals("routeMirror");
    static final boolean control=Lab.mode.equals("routeControl") || Lab.mode.equals("routeMirror");
    static final List<Residents> agents=new ArrayList<>();
    static int stage;
    static BlockPos base(int i) { return new BlockPos(1592+i%3*20,-60,1592+i/3*18); }
    static void assign(Residents a,int dx,int dz,Mode mode) {
        var p=a.body.blockPosition();
        if(restart) System.out.println("LAB_START "+Lab.mode+" "+stage+" "+a.id.id()+" "+a.body.position()+" "+a.body.getYRot()+" "+a.body.getXRot());
        a.experience.experimental=mode;
        a.travel=new Travel(a,new BodyAction.Area((ServerLevel)a.body.level(),p,10,()->true),
                VoxelSensor.cell(p.offset(dx,0,dz)));
    }
    static String hash(Villager v) {
        var data=v.getPersistentData().getByteArray(IndividualMemory.ROUTE_KEY);
        return HexFormat.of().formatHex(GuardFile.digest().digest(data));
    }
    static void tick(ServerLevel l,int t) {
        if(t==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(t<60) return;
        if(t==60) for(int i=0;i<8;i++) {
            var p=base(i);
            Villager v;
            if(!restart) {
                v=BoundaryTests.spawn(l,p);
                v.addTag("study"+i);
            } else {
                String tag="study"+i;
                v=l.getEntitiesOfClass(Villager.class,new AABB(p).inflate(10),b->b.getTags().contains(tag)).get(0);
                Lab.require(!Residents.active.containsKey(v.getUUID()),"authority restored");
                v.setNoAi(false);
            }
            var a=Residents.enable(v);
            Lab.require(a!=null && a.travel==null && a.experience.experimental==Mode.OFF &&
                    a.experience.mode==Mode.OFF && a.experience.observation()==Mode.OFF &&
                    a.experience.communication==Mode.OFF,"default modes");
            agents.add(a);
            if(restart) {
                System.out.println("LAB_RESTORE "+i+" "+v.getUUID()+" "+hash(v)+" "+a.experience.routes().pairs().size());
                if(i>=6) continue;
                if(direct) l.setBlockAndUpdate(v.blockPosition().east(2),Blocks.STONE.defaultBlockState());
                assign(a,direct?-4:3,direct?3:4,i<3 || control?Mode.OFF:Mode.FROZEN);
                continue;
            }
            if(i!=7) assign(a,i==6?1:3,i==6?0:4,i<3?Mode.OFF:Mode.ON);
        }
        if(!restart && t==390) assign(agents.get(7),3,4,Mode.ON);
        if(!restart && t<411) return;
        int size=restart?6:7;
        if(agents.subList(0,size).stream().anyMatch(a->!a.travel.terminal())) return;
        for(int i=0;i<size;i++) {
            var a=agents.get(i);
            var x=a.travel;
            String group=i==6?"SHORT":!restart?i<3?"A":"B":(direct?"T":stage==0?"C":"D")+(control?"X":i<3?"0":"1");
            System.out.println("LAB_MOVE "+group+" "+i+" "+a.id.id()+" "+x.mode+" "+x.phase+" "+x.reason+
                    " "+x.status+" "+x.chosenB+" "+x.applicationTicks+" "+x.elapsed+" "+x.learningCost+" "+x.trialTicks+
                    " "+x.returnTicks+" "+x.waitingTicks+" "+x.preparation+" "+x.jobWait+" "+x.plannedAt+" "+x.firstMotion+
                    " "+x.runs.size()+" "+hash(a.body)+" "+x.id);
            if(i==6) {
                Lab.require(x.utility!=null && !x.utility.explore() && !x.published && x.runs.isEmpty(),"negative utility");
                System.out.println("LAB_DECLINE "+x.id+" "+x.utility.gain());
            }
            System.out.println("LAB_DESIGN "+x.id+" "+x.design);
            for(var r:x.runs) System.out.println("LAB_TRIAL "+x.id+" "+r);
            Lab.require(a.body.getInventory().isEmpty() && a.body.getMainHandItem().isEmpty(),"stock");
        }
        if(!restart) {
            var x=agents.get(7).travel;
            System.out.println("LAB_INTERRUPTED "+x.phase+" "+x.runs.size()+" "+x.published);
            Lab.require(!x.terminal() && !x.published,"incomplete marker");
        }
        if(Lab.mode.equals("routeRestart") && stage++==0) {
            for(int i=0;i<6;i++) {
                var a=agents.get(i);
                l.setBlockAndUpdate(a.body.blockPosition().east(2),Blocks.STONE.defaultBlockState());
                assign(a,-4,3,i<3?Mode.OFF:Mode.FROZEN);
            }
            return;
        }
        Lab.finish(l,Lab.mode);
    }
}

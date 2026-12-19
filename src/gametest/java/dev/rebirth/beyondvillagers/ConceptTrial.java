package dev.rebirth.beyondvillagers;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import dev.rebirth.beyondvillagers.awake.Experience.Mode;

/** Only the scene and stock goal are provided. Reuse identical saves for ablations. */
final class ConceptTrial {
    static final String arm=Lab.mode;
    static final boolean train=arm.equals("conceptTrain"), wood=arm.equals("conceptOther");
    static final boolean transfer=arm.startsWith("conceptShift");
    static final List<Residents> agents=new ArrayList<>();
    static final Map<Residents,BlockPos> blocks=new HashMap<>();
    static final Map<Residents,String> hashes=new HashMap<>();
    static int stage;
    static String hash(Residents a) {
        var md=GuardFile.digest();
        for(var k:List.of("_concepts","_supply")) md.update(a.body.getPersistentData().getByteArray(IndividualMemory.KEY+k));
        return HexFormat.of().formatHex(md.digest());
    }
    private static void scene(Residents a) {
        var l=(ServerLevel)a.body.level();
        var p=a.body.blockPosition();
        var dir=train?(stage==0?Direction.NORTH:Direction.WEST):Direction.SOUTH;
        var b=p.relative(dir.getClockWise());
        var point=p.relative(dir,2);
        if(transfer) point=point.relative(dir.getCounterClockWise(),2);
        var q=Vec3.atBottomCenterOf(point);
        Lab.require(l.isEmptyBlock(b) && l.isEmptyBlock(point),"fixture collision");
        blocks.put(a,b);
        l.setBlockAndUpdate(b,(wood?Blocks.OAK_LOG:Blocks.DIRT).defaultBlockState());
        var item=new ItemEntity(l,q.x,q.y+.02,q.z,new ItemStack(wood?Items.OAK_LOG:Items.DIRT,transfer?2:1));
        item.setDeltaMovement(Vec3.ZERO);
        if(arm.equals("conceptRevise") || arm.equals("conceptReview")) item.setPickUpDelay(39);
        Lab.require(l.addFreshEntity(item),"spawn");
        var initial=a.body.getInventory().countItem(Items.DIRT);
        Lab.require(initial==(train?stage*2:4),"inventory");
        var target=wood?1:initial+(train?2:1);
        a.mind=new Awakening(a,new BodyAction.Area(l,p,10,()->true),wood?AwakeTests.LOG:AwakeTests.DIRT,target);
        hashes.put(a,hash(a));
        System.out.println("LAB_INPUT "+arm+" "+stage+" "+a.id.id()+" "+hash(a)+" "+initial+" "+target+" "+a.body.position()+" "+b+" "+q);
    }
    static void tick(ServerLevel l,int t) {
        if(t==1) for(int x=99;x<=103;x++) for(int z=99;z<=103;z++) l.setChunkForced(x,z,true);
        if(t<60) return;
        if(t==60) for(int i=0;i<3;i++) {
            var p=RouteStudy.base(i);
            Villager v;
            String tag="concept"+i;
            if(train) {
                v=BoundaryTests.spawn(l,p);
                v.addTag(tag);
            } else {
                v=l.getEntitiesOfClass(Villager.class,new AABB(p).inflate(9),b->b.getTags().contains(tag)).get(0);
                Lab.require(!Residents.active.containsKey(v.getUUID()),"resumed");
                v.setNoAi(false);
            }
            var a=Residents.enable(v);
            Lab.require(a!=null && a.mind==null && a.experience.experimental==Mode.OFF,"default");
            ConceptTrace.configure(a);
            agents.add(a);
            scene(a);
        }
        if(t<600 && agents.stream().anyMatch(a->a.mind.phase!=Awakening.Phase.COMPLETED)) return;
        for(var a:agents) {
            var m=a.mind;
            var v=a.body;
            var form=wood?Items.OAK_LOG:Items.DIRT;
            int left=l.getBlockState(blocks.get(a)).is(wood?Blocks.OAK_LOG:Blocks.DIRT)?1:0;
            int loose=l.getEntitiesOfClass(ItemEntity.class,new AABB(blocks.get(a)).inflate(8)).stream()
                    .filter(it->it.getItem().is(form)).mapToInt(it->it.getItem().getCount()).sum();
            int change=v.getInventory().countItem(form)-(wood?0:train?stage*2:4);
            var first=m.history.peekFirst();
            System.out.println("LAB_GOAL "+arm+" "+stage+" "+a.id.id()+" "+hash(a)+" "+m.phase+" "+m.elapsedTicks+
                    " "+(first==null || first.source()==null?"NONE":first.source().form().kind())+" "+change+" "+left+
                    " "+loose+" "+m.queueTicks+" "+m.actionTicks+" "+m.workerNs+" "+m.nodes+" "+m.reason);
            System.out.println("LAB_STEPS "+arm+" "+a.id.id()+" "+m.feedback.stream().map(f->
                    f.step().action()+"-"+f.execution()+"-"+f.result().detail()+"-"+f.ticks()+"-"+f.delta()).toList());
            ConceptTrace.trace(a);
            Lab.require(change+left+loose==(transfer?3:2),"balance");
            Lab.require(m.phase==Awakening.Phase.COMPLETED && change>0,"goal");
            if(arm.equals("conceptReview")) {
                var book=a.experience.supply.book;
                Lab.require(m.supply.study==null && book.facts().size()==5 && book.facts().get(4).study()==null &&
                        a.experience.concepts.book.facts().size()==4,"ordinary review");
                Lab.require(book.experimental(m.supply.choice.offer(),book.facts().get(4).at())==null,"stale preference");
            } else if(!train && !arm.equals("conceptRevise")) Lab.require(hashes.get(a).equals(hash(a)),"mutated");
        }
        if(train && ++stage==1) agents.forEach(ConceptTrial::scene);
        else Lab.finish(l,arm);
    }
}

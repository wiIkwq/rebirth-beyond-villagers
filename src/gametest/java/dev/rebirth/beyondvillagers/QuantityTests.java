package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import static dev.rebirth.beyondvillagers.AwakeTests.*;
import static dev.rebirth.beyondvillagers.Awakening.Phase.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class QuantityTests {
    private static void trace(String name,GameTestHelper h,Awakening m) {
        var area=m.area;
        var scan=WorkSight.read(m.owner,area,RebirthBeyondVillagers.FKB.active(area.level().getServer()),LOG);
        var last=m.feedback.peekLast();
        if(last!=null && m.owner.body.getDeltaMovement().horizontalDistance()>.06)
            System.out.println("PUSH,"+name+","+h.getTick()+","+m.owner.body.getDeltaMovement().horizontalDistance()+","+
                    area.level().getEntities(m.owner.body,m.owner.body.getBoundingBox().inflate(.5)).stream()
                    .map(e->e.getType().toString()).toList());
        if(last!=null && last.step().action()==Definition.LOOK_AT && last.step().object()!=null) {
            var c=last.step().target();
            var at=new BlockPos(c.x(),c.y(),c.z());
            var body=m.owner.body;
            for(double aim:new double[]{.5,.18}) {
                var hit=area.level().clip(new net.minecraft.world.level.ClipContext(body.getEyePosition(),
                        net.minecraft.world.phys.Vec3.atBottomCenterOf(at).add(0,aim,0),
                        net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,body));
                System.out.println("AIM,"+h.getTick()+","+last.step().object().kind()+","+aim+","+
                        hit.getType()+","+(hit.getBlockPos().getY()-at.getY())+","+hit.getBlockPos().equals(at));
            }
        }
        if(name.endsWith("stop") || name.equals("C-end")) {
            var center=area.center();
            var drops=area.level().getEntitiesOfClass(ItemEntity.class,new net.minecraft.world.phys.AABB(center).inflate(7))
                    .stream().filter(it->it.getItem().is(Items.OAK_LOG)).map(it->it.blockPosition().subtract(center).toShortString()
                            +" x"+it.getItem().getCount()+" visible="+scan.bindings().containsValue(it)
                            +" inReach="+m.owner.body.getBoundingBox().inflate(1,.5,1).intersects(it.getBoundingBox())
                            +" lineOfSight="+m.owner.body.hasLineOfSight(it)+" tagged="+it.getItem().hasTag()).toList();
            System.out.println("SCENE "+h.getTick()+" at="+m.owner.body.blockPosition().subtract(center).toShortString()
                    +" drops="+drops+" avoid="+m.avoid+" sources="+scan.scene().sources());
        }
        System.out.println("QUANTITY,"+name+","+h.getTick()+","+m.phase+","+m.reason+","+m.count()+","+
                m.attempts+","+m.failures+","+m.wakes+","+m.nodes+","+m.paths+","+scan.scene().sources().size()+
                ","+(last==null?"-":last.step().action()+" "+last.execution()+" +"+last.delta()+" "+last.result().detail()));
    }
    private static void log(GameTestHelper h,BlockPos p) {
        h.getLevel().setBlockAndUpdate(p,Blocks.OAK_LOG.defaultBlockState());
    }

    @GameTest(template="lab",timeoutTicks=1500)
    public static void oneFourEight(GameTestHelper h) {
        sequence(h,false);
    }

    @GameTest(template="lab",batch="exact",timeoutTicks=1500)
    public static void exactSupply(GameTestHelper h) {
        sequence(h,true);
    }

    private static void sequence(GameTestHelper h,boolean staged) {
        var a=resident(h,isolatedFloor(h,true).north(2));
        var area=zone(a);
        var p=area.center().south(2).west();
        var columns=java.util.List.of(p,p.east(2),area.center().west(2).south());
        String name=staged?"exact-":"A-";
        if(staged) log(h,columns.get(2));
        else for(int y=0;y<4;y++) { log(h,p.above(y)); log(h,p.east(2).above(y)); }
        int[] targets={1,4,8};
        int[] stage={0},steps={0};
        a.mind=new Awakening(a,area,LOG,1);
        h.onEachTick(()->{
            var m=a.mind;
            if(m.actions!=steps[0]) {
                trace(name+"step",h,m);
                steps[0]=m.actions;
            }
            if(m.phase==FAILED || m.reason.startsWith("BUDGET_") || h.getTick()>1450) {
                trace(name+"stop",h,m);
                h.fail("sequence "+Observer.diagnostics(a));
            }
            if(m.phase!=COMPLETED) return;
            if(stage[0]==targets.length-1 && !AwakeTests.settled(h,a)) return;
            int target=targets[stage[0]];
            trace(name+target,h,m);
            int blocks=0;
            for(var base:columns) for(int y=0;y<4;y++) {
                var state=h.getLevel().getBlockState(base.above(y));
                if(state.is(Blocks.OAK_LOG)) blocks++;
                else h.assertTrue(state.isAir(),"unexpected block in supply");
            }
            int loose=h.getLevel().getEntitiesOfClass(ItemEntity.class,
                    new net.minecraft.world.phys.AABB(area.center()).inflate(6)).stream()
                    .filter(it->it.getItem().is(Items.OAK_LOG)).mapToInt(it->it.getItem().getCount()).sum();
            int stock=m.count();
            System.out.println("BALANCE,"+name+target+","+h.getTick()+","+stock+","+blocks+","+loose);
            h.assertTrue(stock+blocks+loose==(staged?target:8),"log conservation");
            h.assertTrue(stock>=target && a.body.getY()==p.getY(),"stock on ground");
            if(stock>target) {
                h.assertTrue(!staged,"exceeded staged supply");
                checkSurplus(h,m,target);
            }
            if(++stage[0]==targets.length) {
                h.assertTrue(stock==8 && blocks==0 && loose==0,"all eight accounted for");
                a.disable();
                a.body.discard();
                isolatedFloor(h,false);
                h.succeed();
            } else {
                if(staged) {
                    var base=columns.get(2-stage[0]);
                    for(int y=0;y<targets[stage[0]]-target;y++) {
                        h.assertTrue(!a.body.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(base.above(y))),"occupied supply");
                        log(h,base.above(y));
                    }
                }
                a.mind=new Awakening(a,area,LOG,targets[stage[0]]);
            }
        });
    }

    // Pickup on server END, goal verified on next END, sampled by GameTest the following tick.
    private static void checkSurplus(GameTestHelper h,Awakening m,int target) {
        var last=m.feedback.peekLast();
        h.assertTrue(last!=null && last.step().action()==Definition.PICKUP_ITEM
                && last.execution()==State.COMPLETED && m.count()-last.delta()<target
                && last.tick()+2==WorldClock.of(h.getLevel().getServer()).tick().value(),"unexplained surplus");
    }

    @GameTest(template="lab",batch="exact",timeoutTicks=150)
    public static void stackCrossesMinimum(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        var area=zone(a);
        var item=new ItemEntity(h.getLevel(),v.getX()+2,v.getY()+.02,v.getZ()+1,new ItemStack(Items.OAK_LOG,2));
        item.setDeltaMovement(0,0,0);
        h.getLevel().addFreshEntity(item);
        log(h,area.center().west());
        var m=a.mind=new Awakening(a,area,LOG,1);
        boolean[] measured={false};
        h.onEachTick(()->{
            if(m.phase!=COMPLETED) return;
            if(!measured[0]) {
                checkSurplus(h,m,1);
                measured[0]=true;
            }
            if(!settled(h,a)) return;
            var last=m.feedback.getLast();
            h.assertTrue(item.isRemoved() && m.count()==2 && last.step().action()==Definition.PICKUP_ITEM
                    && last.delta()==2 && h.getLevel().getBlockState(area.center().west()).is(Blocks.OAK_LOG),
                    "one stack, no extra mining");
            System.out.println("STACK_MINIMUM,"+h.getTick()+","+last.delta()+","+m.count());
            a.disable(); h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=330)
    public static void remainingAbove(GameTestHelper h) {
        var a=start(h);
        var p=a.body.blockPosition().south(2).above();
        a.body.getInventory().setItem(0,new ItemStack(Items.OAK_LOG,3));
        log(h,p);
        var m=a.mind=new Awakening(a,zone(a),LOG,4);
        h.onEachTick(()->{
            if(m.phase==SUSPENDED || m.phase==COMPLETED || h.getTick()>300) {
                trace("B",h,m);
                h.assertTrue(m.phase==COMPLETED && m.count()==4 && h.getLevel().isEmptyBlock(p),"elevated "+m.reason);
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=3500)
    public static void longWait(GameTestHelper h) {
        var a=resident(h,isolatedFloor(h,true).north(2));
        var area=zone(a);
        var p=area.center().south(2);
        a.body.getInventory().setItem(0,new ItemStack(Items.OAK_LOG,4));
        var m=a.mind=new Awakening(a,area,LOG,7);
        int[] stopped={-1},spent={0};
        h.onEachTick(()->{
            if(stopped[0]<0 && m.phase==SUSPENDED) {
                trace("C-wait",h,m);
                stopped[0]=(int)h.getTick();
                spent[0]=m.attempts;
            }
            if(stopped[0]<0) return;
            if(h.getTick()==stopped[0]+1650) {
                trace("C-late",h,m);
                h.assertTrue(a.mind==m && m.attempts==spent[0] && m.phase==SUSPENDED,"idle must not spend attempts");
                log(h,p); log(h,p.east()); log(h,p.west());
            }
            if(h.getTick()==stopped[0]+1810) {
                trace("C-react",h,m);
                h.assertTrue(m.wakes>0 && m.attempts>spent[0],"expected response within 160 ticks");
            }
            if(m.phase==COMPLETED || h.getTick()==stopped[0]+3250) {
                trace("C-end",h,m);
                h.assertTrue(m.phase==COMPLETED && m.count()==7 && m.workTicks<=1600 && m.wakes>0 && m.attempts>spent[0],"wake "+m.reason);
                a.disable();
                a.body.discard();
                isolatedFloor(h,false);
                h.succeed();
            }
        });
    }

    @GameTest(template="lab")
    public static void crossingCell(GameTestHelper h) {
        var a=start(h);
        h.runAfterDelay(5,()->{
            var v=a.body;
            var item=new ItemEntity(h.getLevel(),v.getX()+.45,v.getY()+.12,v.getZ(),new ItemStack(Items.OAK_LOG));
            h.getLevel().addFreshEntity(item);
            var step=new Step(Definition.PICKUP_ITEM,VoxelSensor.cell(item.blockPosition()),LOG);
            var op=new PhysicalProbe(a,zone(a),step,item);
            item.setPos(v.getX()+.55,v.getY()+.12,v.getZ());
            h.assertTrue(!item.blockPosition().equals(op.target) && VoxelSensor.exposed(v,item),"visible across cell");
            var result=op.tick(1);
            System.out.println("CELL_CROSSING,"+result+","+op.gained);
            h.assertTrue(result==State.COMPLETED && op.gained==1 && item.isRemoved(),"same reachable item");
            a.disable(); h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=360)
    public static void contestedDrop(GameTestHelper h) {
        var a=start(h);
        var v=a.body;
        var area=zone(a);
        var player=h.makeMockSurvivalPlayer();
        var it=new ItemEntity(h.getLevel(),v.getX(),v.getY()+.12,v.getZ()+2,new ItemStack(Items.OAK_LOG));
        it.setDeltaMovement(0,0,0);
        h.getLevel().addFreshEntity(it);
        var m=a.mind=new Awakening(a,area,LOG,1);
        boolean[] taken={false},replaced={false};
        h.onEachTick(()->{
            if(!taken[0] && m.plan!=null && m.plan.source()!=null) {
                player.setPos(it.getX(),it.getY(),it.getZ());
                it.playerTouch(player);
                h.assertTrue(it.isRemoved() && player.getInventory().countItem(Items.OAK_LOG)==1,"player pickup");
                taken[0]=true;
            }
            if(m.phase==SUSPENDED && !replaced[0]) {
                trace("player",h,m);
                h.assertTrue(taken[0] && m.count()==0 && m.feedback.stream().anyMatch(f->
                        f.step().action()==Definition.PICKUP_ITEM && f.delta()==0 && !f.achieved()
                                && f.result().detail().cause==Cause.EXTERNAL),"no phantom credit "+m.feedback);
                log(h,area.center().south(3));
                replaced[0]=true;
            }
            if(m.phase==COMPLETED) {
                trace("replacement",h,m);
                h.assertTrue(replaced[0] && player.getInventory().countItem(Items.OAK_LOG)==1 && m.count()==1,"stock");
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=150)
    public static void fixedArea(GameTestHelper h) {
        var a=start(h);
        var origin=a.body.blockPosition();
        var area=new BodyAction.Area(h.getLevel(),origin.north(6),6,()->true);
        var m=a.mind=new Awakening(a,area,LOG,7);
        a.body.getInventory().setItem(0,new ItemStack(Items.OAK_LOG,4));
        log(h,origin.south());
        h.runAfterDelay(115,()->{
            trace("outside",h,m);
            h.assertTrue(m.phase==SUSPENDED && m.count()==4 && m.nodes==0 && m.paths==0
                    && Observer.diagnostics(a).toString().contains("за границей")
                    && h.getLevel().getBlockState(origin.south()).is(Blocks.OAK_LOG),"outside "+Observer.diagnostics(a));
            a.disable(); h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void exhausted(GameTestHelper h) {
        var a=start(h);
        var m=a.mind=new Awakening(a,zone(a),LOG,1);
        m.phase=SUSPENDED;
        m.reason="NEEDS_INFORMATION";
        m.attempts=32;
        log(h,a.body.blockPosition().south());
        h.runAfterDelay(20,()->{
            h.assertTrue(m.reason.equals("BUDGET_ATTEMPTS") && m.wakes==0 && m.actions==0
                    && Observer.diagnostics(a).toString().contains("исчерпан"),"budget");
            var timed=a.mind=new Awakening(a,zone(a),LOG,1);
            timed.workTicks=1600;
        });
        h.runAfterDelay(40,()->{
            h.assertTrue(a.mind.reason.equals("BUDGET_TIME") && a.mind.attempts==0 && a.mind.actions==0,"work limit");
            a.disable(); h.succeed();
        });
    }

    @GameTest(template="lab",timeoutTicks=350)
    public static void pushedWorker(GameTestHelper h) {
        var a=start(h);
        var area=zone(a);
        log(h,area.center().south(2));
        h.runAfterDelay(6,()->{
            a.body.push(.45,0,0);
            a.mind=new Awakening(a,area,LOG,1);
        });
        h.onEachTick(()->{
            if(a.mind==null) return;
            if(h.getTick()<100 && a.body.getDeltaMovement().horizontalDistance()>.06)
                h.assertTrue(h.getLevel().getBlockState(area.center().south(2)).is(Blocks.OAK_LOG),"no mining while pushed");
            if(a.mind.phase==COMPLETED || h.getTick()==320) {
                trace("impulse",h,a.mind);
                int spent=a.mind.failures;
                for(var feedback:a.mind.feedback)
                    System.out.println("IMPULSE_STEP,"+feedback.step().action()+","+feedback.execution()+","+
                            feedback.result().detail()+","+feedback.delta()+","+feedback.ticks());
                System.out.println("IMPULSE,"+spent+","+a.body.getDeltaMovement().horizontalDistance());
                h.assertTrue(a.mind.wakes>0 && spent==0 && a.body.getDeltaMovement().horizontalDistance()<.06 &&
                        a.mind.phase==COMPLETED && a.mind.count()==1,"impulse "+a.mind.reason);
                a.disable(); h.succeed();
            }
        });
    }

    @GameTest(template="lab",timeoutTicks=320)
    public static void farEdgeUnderLog(GameTestHelper h) {
        var a=start(h);
        var area=zone(a);
        var v=a.body;
        var p=area.center().south();
        log(h,p.above());
        var item=new ItemEntity(h.getLevel(),v.getX(),v.getY()+.02,v.getZ()+1.24,new ItemStack(Items.OAK_LOG));
        item.setDeltaMovement(0,0,0);
        h.getLevel().addFreshEntity(item);
        var m=a.mind=new Awakening(a,area,LOG,1);
        h.onEachTick(()->{
            if(h.getTick()==4) {
                boolean contact=v.getBoundingBox().inflate(1,.5,1).intersects(item.getBoundingBox());
                boolean visible=VoxelSensor.exposed(v,item);
                System.out.println("EDGE_CONTACT,"+visible+","+contact+","+v.hasLineOfSight(item));
                h.assertTrue(visible && contact && !v.hasLineOfSight(item),"sample visible but direct ray blocked");
            }
            if(m.phase==COMPLETED || h.getTick()==300) {
                if(m.phase==COMPLETED && !settled(h,a)) return;
                trace("under-log",h,m);
                h.assertTrue(m.count()==1 && m.phase==COMPLETED && item.isRemoved()
                        && h.getLevel().getBlockState(p.above()).is(Blocks.OAK_LOG)
                        && m.feedback.stream().anyMatch(f->f.step().action()==Definition.MOVE_TO),
                        "pick from another side "+m.reason);
                a.disable(); h.succeed();
            }
        });
    }

    // Reconstruct the two relative end poses from the D-078 traces. Fixture truth
    // is available only here. The worker sees the ordinary optical scan.
    @GameTest(template="lab")
    public static void crownCoverage(GameTestHelper h) {
        var a=start(h);
        var area=zone(a);
        var center=area.center();
        var top=center.offset(-1,3,2);
        log(h,top);
        a.body.getInventory().setItem(0,new ItemStack(Items.OAK_LOG,7));
        var book=RebirthBeyondVillagers.FKB.active(h.getLevel().getServer());
        for(int z:new int[]{3,1}) for(int x:new int[]{2,1,0}) {
            a.body.setPos(center.getX()+x+.48,center.getY(),center.getZ()+z+.50);
            var scan=WorkSight.read(a,area,book,LOG);
            boolean seen=scan.scene().sources().stream().anyMatch(s->s.cell().equals(VoxelSensor.cell(top)));
            System.out.println("CROWN,"+x+","+z+","+seen+","+scan.limited()+","+scan.view().occupied(VoxelSensor.cell(top)));
            h.assertTrue(seen,"exposed crown "+x+"/"+z);
        }
        a.body.setPos(center.getX()+2.48,center.getY(),center.getZ()+3.50);
        h.getLevel().removeBlock(top,false);
        log(h,top.below());
        h.assertTrue(!WorkSight.read(a,area,book,LOG).scene().sources().isEmpty(),"lower log");
        h.getLevel().removeBlock(top.below(),false);
        log(h,top);
        for(int y=0;y<=4;y++) h.getLevel().setBlockAndUpdate(center.offset(1,y,2),Blocks.STONE.defaultBlockState());
        for(int y=0;y<=4;y++) h.getLevel().setBlockAndUpdate(center.offset(1,y,3),Blocks.STONE.defaultBlockState());
        var hidden=WorkSight.read(a,area,book,LOG);
        h.getLevel().removeBlock(top,false);
        h.assertTrue(hidden.scene().sources().isEmpty() && hidden.equivalent(WorkSight.read(a,area,book,LOG)),
                "occluded crown must not change planning input");
        a.disable();
        h.succeed();
    }
}

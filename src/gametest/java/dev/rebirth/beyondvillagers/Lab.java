package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Reservations;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Test-only lifecycle controlled by tools/lab.py. Never attached to a normal server. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class Lab {
    static long tickStart,previousTick;
    // Vanilla tickTimes stops BEFORE Forge dispatches END, which includes Residents.
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void endTiming(TickEvent.ServerTickEvent e) {
        if(e.phase==TickEvent.Phase.END && tickStart!=0) previousTick=System.nanoTime()-tickStart;
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void timing(TickEvent.ServerTickEvent e) {
        if(e.phase==TickEvent.Phase.START && e.getServer() instanceof net.minecraft.gametest.framework.GameTestServer
                && e.getServer().getTickCount()<=1) {
            net.minecraft.gametest.framework.GlobalTestReporter.replaceWith(new net.minecraft.gametest.framework.LogTestReporter() {
                @Override public void onTestSuccess(net.minecraft.gametest.framework.GameTestInfo info) {
                    super.onTestSuccess(info);
                    System.out.println("GT_PASS,"+info.getTestName());
                }
            });
        }
        if(schedule && e.phase==TickEvent.Phase.END && !done) ScheduleTrial.before();
        if(e.phase==TickEvent.Phase.START && (schedule || mode.equals("awake") || mode.equals("mixed")
                || mode.startsWith("bench") || e.getServer() instanceof net.minecraft.gametest.framework.GameTestServer)) tickStart=System.nanoTime();
    }
    static final String mode=System.getProperty("rebirth.lab","");
    static final boolean schedule=mode.startsWith("fair") || mode.startsWith("hybrid") || mode.startsWith("rotate") || mode.startsWith("need");
    static final Reservations locks=new Reservations(16);
    private static final BlockPos BASE=new BlockPos(1608,-60,1608);
    private static final BlockPos SUPPORT=BASE.south(3).above();
    private static final Path RECORD=Path.of("operation.intent");
    private static ProbeMob mob;
    private static long active;
    private static int released;
    private static Reservations.Token token;
    private static CompletableFuture<Intent> io;
    private static boolean done;

    @SubscribeEvent public static void drop(net.minecraftforge.event.entity.EntityJoinLevelEvent e) {
        if((mode.startsWith("release") || mode.equals("guardRestart") || mode.equals("dependencyCheck")) &&
                e.getEntity() instanceof net.minecraft.world.entity.npc.Villager saved) saved.setNoAi(true);
        if(mode.startsWith("concept") && !ConceptTrial.train && e.getEntity() instanceof net.minecraft.world.entity.npc.Villager cv
                && cv.getTags().stream().anyMatch(s->s.startsWith("concept"))) cv.setNoAi(true);
        if(mode.startsWith("route") && RouteStudy.restart && e.getEntity() instanceof net.minecraft.world.entity.npc.Villager v
                && v.getTags().stream().anyMatch(s->s.startsWith("study"))) v.setNoAi(true);
        if(mode.equals("reliability") && e.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity it) ReliabilityTrial.spawned(it);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getEntity() instanceof ProbeMob p) locks.revoke(p.identity());
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if (mode.isEmpty() || done || e.phase!=TickEvent.Phase.END) return;
        var server=e.getServer();
        var level=server.overworld();
        int t=server.getTickCount();
        if (!mode.startsWith("bench") && t>((schedule || mode.equals("awake") || mode.equals("reliability"))?4800:3000)) throw new IllegalStateException("lab timeout");
        if (t==1) {
            require(server.isDedicatedServer() && Path.of("").toAbsolutePath().endsWith(mode.startsWith("bench")?"run/hardware":mode.equals("terrain")?"run/terrain":"run/lab")
                    && Files.isRegularFile(Path.of(".disposable")), "unsafe fixture");
            if(!mode.equals("terrain")) level.setChunkForced(100,100,true);
        }
        if(mode.equals("clockRejected")) { IntegrityTrial.clock(level,t,BASE); return; }
        if(mode.equals("lootReload")) { IntegrityTrial.loot(level,t); return; }
        if(mode.startsWith("release")) { ToolTrial.release(level,t,BASE); return; }
        if(mode.equals("loan") || mode.equals("loanRestart") || mode.equals("veto") || mode.equals("vetoRestart") || mode.equals("vetoMoved") || mode.equals("vetoMovedRestart")) { ToolTrial.tick(level,t,BASE); return; }
        if(mode.equals("maintenance") || mode.equals("maintenanceRestart")) { MaintenanceTrial.tick(level,t); return; }
        if(mode.startsWith("concept")) { ConceptTrial.tick(level,t); return; }
        if(mode.equals("resourceFaults")) { ResourceFaults.tick(level,t); return; }
        if(mode.equals("resource")) { ResourceTrial.tick(level,t); return; }
        if(mode.equals("routeProbe")) { RouteTrial.tick(level,t); return; }
        if(mode.equals("routeNegative")) { RouteNegative.tick(level,t); return; }
        if(mode.startsWith("route")) { RouteStudy.tick(level,t); return; }
        if(mode.startsWith("bench")) { BenchTrial.tick(level,t); return; }
        if(schedule) { ScheduleTrial.tick(level,t); return; }
        if(mode.equals("optics")) {
            if(t==60) {
                OpticalTrial.verify(level,BASE);
                Lab.finish(level,"same optics, plan and source, physical denial intact");
            }
            return;
        }
        if(mode.equals("windows")) { WindowTrial.tick(level,t); return; }
        if(mode.equals("mixed")) { StabilizationTrial.tick(level,t); return; }
        if(mode.equals("soak")) { Soak.tick(level,t,BASE); return; }
        if(mode.equals("reliability")) { ReliabilityTrial.tick(level,t); return; }
        if(mode.equals("awake")) { AwakeLoad.tick(level,t); return; }
        if(mode.startsWith("guard") || mode.equals("dependencyCheck")) { GuardTrial.tick(level,t,BASE); return; }
        if (mode.equals("terrain")) { TerrainTrial.tick(level,t); return; }
        if (mode.equals("rpe") || mode.equals("motion")) { RpeTrial.tick(level,t); return; }
        if (mode.equals("vision")) { VisionTrial.tick(level,t); return; }
        if (mode.equals("load")) { LoadTrial.tick(level); return; }
        if (t<25 || !level.hasChunkAt(BASE)) {
            if (released!=0 && mob.isRemoved()) level.setChunkForced(100,100,true);
            return;
        }
        if (mode.equals("recover")) {
            if (io==null) io=CompletableFuture.supplyAsync(() -> {
                try {
                    var pending=Intent.recover(RECORD);
                    require(pending.reserve(RECORD)==Intent.Admission.NEEDS_RECONCILIATION,"replay admitted");
                    return pending;
                }
                catch (Exception ex) { throw new CompletionException(ex); }
            });
            if (!io.isDone()) return;
            var entities=level.getEntitiesOfClass(ProbeMob.class,new AABB(BASE).inflate(5));
            if (entities.isEmpty()) return;
            require(entities.size()==1,"duplicate");
            var actor=entities.get(0);
            require(io.getNow(null).owner().equals(actor.identity()),"wrong identity");
            boolean placed=level.getBlockState(SUPPORT.north()).is(Blocks.COBBLESTONE);
            int count=actor.getMainHandItem().getCount();
            require(actor.getMainHandItem().is(Items.COBBLESTONE) && count+(placed?1:0)==2,"resource mismatch");
            finish(level,"NEEDS_RECONCILIATION retry=false placed="+placed+" hand="+count);
            return;
        }
        if (mob==null) {
            mob=ProbeMob.type.create(level);
            level.setBlockAndUpdate(BASE.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(SUPPORT,Blocks.STONE.defaultBlockState());
            mob.moveTo(BASE.getX()+0.5,BASE.getY(),BASE.getZ()+0.5,0,0);
            mob.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.COBBLESTONE,2));
            require(level.addFreshEntity(mob),"spawn");
            return;
        }
        if (released!=0) {
            if (!mob.isRemoved()) return;
            level.setChunkForced(100,100,true);
            if (!(level.getEntity(mob.getUUID()) instanceof ProbeMob loaded)) return;
            require(loaded.identity().equals(mob.identity()) && loaded.active()>=active
                    && loaded.active()-mob.active()<=2 && loaded.getMainHandItem().getCount()==2,"resume");
            require(!locks.consume(token,token.revisions(),WorldClock.of(server).tick()),"old token");
            finish(level,"unload elapsed="+(t-released)+" last="+mob.active()+" resumed="+loaded.active());
            return;
        }
        if (mob.active()<5) return;
        var clock=WorldClock.of(server);
        if (token==null) {
            var key=new Reservations.Slot(mob.identity(),0);
            token=locks.acquire(mob.identity(),Map.of(key,0L),clock.tick(),650).orElseThrow();
            if (mode.equals("unload")) {
                released=t;
                active=mob.active();
                level.setChunkForced(100,100,false);
                return;
            }
            server.saveEverything(true,true,true);
            var intent=new Intent(mob.identity(),token.operation());
            io=CompletableFuture.supplyAsync(() -> {
                try {
                    require(intent.reserve(RECORD)==Intent.Admission.NEW,"pending operation");
                    return intent;
                } catch (Exception ex) { throw new CompletionException(ex); }
            });
            return;
        }
        if (!io.isDone()) return;
        require(io.getNow(null)!=null,"intent not durable");
        if (!mode.equals("before")) {
            mob.lookAt(Anchor.EYES,Vec3.atCenterOf(SUPPORT));
            require(locks.consume(token,token.revisions(),clock.tick()),"lease expired");
            require(new ExecutionGateway(mob,SUPPORT).place(SUPPORT)==ExecutionGateway.Feedback.OBSERVED,"commit");
            if (mode.equals("saved")) server.saveEverything(true,true,true);
        }
        done=true;
        System.out.println("LAB_FAULT_READY "+mode+" "+ProcessHandle.current().pid());
        if (Files.isRegularFile(Path.of(".inject-"+mode))) {
            // Exit only this isolated test JVM at the selected crash boundary.
            System.out.flush();
            Runtime.getRuntime().halt(73);
        }
        server.halt(false);
    }

    static void require(boolean value,String message) {
        if (!value) throw new IllegalStateException(message);
    }
    static void finish(ServerLevel level,String message) {
        done=true;
        System.out.println("LAB_RESULT "+message);
        level.getServer().halt(false);
    }
}

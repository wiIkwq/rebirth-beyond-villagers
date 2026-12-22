package dev.rebirth.beyondvillagers;

import java.util.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import dev.rebirth.beyondvillagers.foundation.Rcm.*;
import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Actions.Definition;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

/** Each operator controls one reversible session. No client-supplied perception packets. */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class Observer {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryBuild(RebirthBeyondVillagers.ID,"observer"),()->"4","4"::equals,"4"::equals);
    private static final Map<UUID,Session> sessions=new LinkedHashMap<>();
    private static int cursor;
    static long packets,projectionNs;
    static final boolean profile=Boolean.getBoolean("rebirth.profileObserver");
    static final java.util.concurrent.atomic.LongAdder bytes=new java.util.concurrent.atomic.LongAdder(),
            encoding=new java.util.concurrent.atomic.LongAdder();
    private static long preparation,visibleCycles,hiddenCycles,visibleNs,hiddenNs;
    private static final class Session {
        final Residents resident;
        BodyAction.Area area;
        Residents peer;
        void releasePeer() {
            if(peer!=null) peer.disable();
            peer=null;
        }
        boolean visible=true;
        long sent=-1,lastFast=-1,nextPacket,nextReview;
        Session(Residents resident) { this.resident=resident; }
    }
    static void register() {
        CHANNEL.registerMessage(0,DebugFrame.class,DebugFrame::encode,DebugFrame::decode,(frame,ctx)->{
            var context=ctx.get();
            context.enqueueWork(()->{
                if(context.getNetworkManager().isConnected()) DebugFrame.receive(frame,System.nanoTime());
            });
            context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        var root=Commands.literal("rebirth").requires(s->s.hasPermission(2));
        root.then(Commands.literal("on")
                .executes(c->{var p=c.getSource().getPlayerOrException(); return open(p,aim(p));})
                .then(Commands.argument("target",EntityArgument.entity()).executes(c->
                        open(c.getSource().getPlayerOrException(),EntityArgument.getEntity(c,"target")))));
        for(String mode:List.of("hide","show","off")) root.then(Commands.literal(mode)
                .executes(c->control(c.getSource().getPlayerOrException(),mode)));
        root.then(Commands.literal("peer")
                .then(Commands.literal("off").executes(c->peer(c.getSource().getPlayerOrException(),null)))
                .then(Commands.argument("target",EntityArgument.entity()).executes(c->
                        peer(c.getSource().getPlayerOrException(),EntityArgument.getEntity(c,"target")))));
        for(String source:List.of("learning","observation","communication","experimental","concept")) {
            var learning=Commands.literal(source);
            for(var mode:Experience.Mode.values()) learning.then(Commands.literal(mode.name().toLowerCase(Locale.ROOT))
                    .executes(c->learning(c.getSource().getPlayerOrException(),mode,source)));
            root.then(learning);
        }
        root.then(Commands.literal("go")
                .then(Commands.argument("dx",IntegerArgumentType.integer(-5,5))
                .then(Commands.argument("dz",IntegerArgumentType.integer(-5,5)).executes(c->
                        travel(c.getSource().getPlayerOrException(),IntegerArgumentType.getInteger(c,"dx"),
                                IntegerArgumentType.getInteger(c,"dz"))))));
        root.then(Commands.literal("area").then(Commands.argument("radius",IntegerArgumentType.integer(1,12))
                .executes(c->area(c.getSource().getPlayerOrException(),IntegerArgumentType.getInteger(c,"radius")))));
        root.then(Commands.literal("goal").then(Commands.argument("item",ResourceLocationArgument.id())
                .then(Commands.argument("target",IntegerArgumentType.integer(1,64)).executes(c->
                        assign(c.getSource().getPlayerOrException(),ResourceLocationArgument.getId(c,"item"),0,
                                IntegerArgumentType.getInteger(c,"target"))))));
        root.then(Commands.literal("stock").then(Commands.argument("item",ResourceLocationArgument.id())
                .then(Commands.argument("low",IntegerArgumentType.integer(1,64))
                .then(Commands.argument("target",IntegerArgumentType.integer(1,64)).executes(c->
                        assign(c.getSource().getPlayerOrException(),ResourceLocationArgument.getId(c,"item"),
                                IntegerArgumentType.getInteger(c,"low"),IntegerArgumentType.getInteger(c,"target")))))));
        for(String command:List.of("cancel","status","reconcile")) root.then(Commands.literal(command)
                .executes(c->inspect(c.getSource().getPlayerOrException(),command)));
        e.getDispatcher().register(root);
    }

    private static int inspect(ServerPlayer p,String mode) {
        var session=sessions.get(p.getUUID());
        if(session==null || !allowed(p,session.resident.body)) return message(p,"Нет доступного жителя.",0);
        var a=session.resident;
        if(mode.equals("reconcile")) {
            var server=p.getServer();
            var now=WorldClock.of(server).tick().value();
            if(now<session.nextReview) return message(p,"Повторная сверка через несколько секунд.",0);
            session.nextReview=now+60;
            OperationGuard.review(a.body).thenAccept(report->server.execute(()->{
                if(sessions.get(p.getUUID())!=session || !allowed(p,a.body)) return;
                message(p,"Сверка на момент запроса • "+report.summary()
                        +"\n"+(report.clean()?"Контрольная запись совпала. Нужна новая цель.":
                        "Сверка не даёт допуска. Автоматического повтора и компенсации нет."),1);
            }));
            return message(p,"Проверяю журнал и физический инвентарь.",1);
        }
        if(mode.equals("cancel")) {
            a.cancelGoal();
            session.area=null;
            return message(p,"Цель и политика отменены. Разрешение на область отозвано.",1);
        }
        return message(p,String.join("\n",diagnostics(a)),1);
    }
    // Optional second ordinary, idle resident for a single operator. Its address is never sent to GOAP.
    private static int peer(ServerPlayer p,Entity target) {
        var s=sessions.get(p.getUUID());
        if(s==null || !allowed(p,s.resident.body)) return message(p,"Сначала выберите жителя.",0);
        if(target==null) {
            s.releasePeer();
            return message(p,"Вторая сессия отключена.",1);
        }
        if(s.peer!=null || !allowed(p,target) || p.distanceToSqr(target)>144 || !p.hasLineOfSight(target))
            return message(p,"Нужен свободный видимый житель в пределах 12 блоков.",0);
        var other=Residents.enable((Villager)target);
        if(other==null) return message(p,unavailable((Villager)target),0);
        other.experience.mode=Experience.Mode.FROZEN;
        other.experience.communication=Experience.Mode.ON;
        s.peer=other;
        return message(p,"Вторая сессия · EL FROZEN · CL ON",1);
    }
    private static int learning(ServerPlayer p,Experience.Mode mode,String source) {
        var session=sessions.get(p.getUUID());
        if(session==null || !allowed(p,session.resident.body)) return message(p,"Нет доступного жителя.",0);
        var a=session.resident;
        if(a.travel!=null && !a.travel.terminal() || a.demand!=null || a.mind!=null && a.mind.phase!=Awakening.Phase.COMPLETED)
            return message(p,"Смените режим после завершения цели или /rebirth cancel.",0);
        if(source.equals("concept")) {
            a.experience.concept=mode;
            return message(p,"Concept "+mode+" "+a.experience.concepts.error,1);
        }
        if(source.equals("experimental")) {
            a.experience.experimental=mode;
            return message(p,"Experimental "+mode+" "+a.experience.routeError(),1);
        }
        if(source.equals("communication")) {
            a.experience.communication=mode;
            return message(p,"Communication "+mode+" "+a.experience.reportError(),1);
        }
        if(source.equals("observation")) {
            a.perception.watch.reset();
            a.experience.observation(mode);
            return message(p,"Observation "+mode+" "+a.experience.observationError(),1);
        }
        a.experience.mode=mode;
        return message(p,"Learning "+mode+(a.experience.error().isEmpty()?"":" · "+a.experience.error()),1);
    }
    private static int travel(ServerPlayer p,int dx,int dz) {
        var s=sessions.get(p.getUUID());
        if(s==null || s.area==null || !allowed(p,s.resident.body)) return message(p,"Нужны /rebirth on и area.",0);
        var a=s.resident;
        var end=a.body.blockPosition().offset(dx,0,dz);
        if(dx*dx+dz*dz>25 || dx==0 && dz==0 || !s.area.permits(a.body,end))
            return message(p,"Задайте ненулевое смещение до 5 блоков в разрешённой области.",0);
        if(a.demand!=null || a.travel!=null && !a.travel.terminal() ||
                a.mind!=null && a.mind.phase!=Awakening.Phase.COMPLETED)
            return message(p,"Занят. Дождитесь завершения или отмените цель.",0);
        a.cancelGoal();
        a.travel=new Travel(a,s.area,VoxelSensor.cell(end));
        return message(p,"Перемещение "+end.toShortString()+" · "+a.experience.experimental,1);
    }
    private static int area(ServerPlayer p,int radius) {
        var s=sessions.get(p.getUUID());
        if(s==null || !allowed(p,s.resident.body)) return message(p,"Сначала выберите жителя.",0);
        var a=s.resident;
        a.cancelGoal();
        s.area=new BodyAction.Area(p.serverLevel(),a.body.blockPosition(),radius,
                ()->sessions.get(p.getUUID())==s && allowed(p,a.body));
        return message(p,"Разрешены добыча и подбор в тестовой области. Центр "+s.area.center().toShortString()
                +", сумма смещений по осям до "+radius+". /rebirth cancel отзывает разрешение.",1);
    }
    private static int assign(ServerPlayer p,ResourceLocation key,int low,int count) {
        var s=sessions.get(p.getUUID());
        if(s==null || s.area==null || !s.area.permits(s.resident.body,s.resident.body.blockPosition()))
            return message(p,"Сначала разрешите тестовую область через /rebirth area <1..12>.",0);
        var a=s.resident;
        var ref=new Ref(Kind.ITEM,key.toString());
        var catalog=RebirthBeyondVillagers.FKB.active(p.getServer());
        if(low>count || !catalog.stackLimits().containsKey(ref) || a.body.isBaby() || a.body.isSleeping()
                || catalog.harvest().values().stream().noneMatch(r->r.output().equals(ref)))
            return message(p,"Нужен взрослый житель, поддерживаемый ресурс и порог не выше цели.",0);
        a.cancelGoal();
        if(low==0) a.mind=new Awakening(a,s.area,ref,count);
        else a.demand=new Demand(s.area,ref,low,count);
        return message(p,(low==0?"Цель ":"Запас "+low+" → ")+count+" "+key,1);
    }
    static List<String> diagnostics(Residents a) { return ResidentProjection.diagnostics(a); }

    private static Entity aim(ServerPlayer p) {
        var eye=p.getEyePosition();
        var end=p.pick(12,1,false).getLocation();
        double best=Double.POSITIVE_INFINITY;
        Villager result=null;
        for(var v:p.level().getEntitiesOfClass(Villager.class,p.getBoundingBox().inflate(12))) {
            var hit=v.getBoundingBox().inflate(.08).clip(eye,end);
            if(hit.isPresent() && eye.distanceToSqr(hit.get())<best) {
                best=eye.distanceToSqr(hit.get());
                result=v;
            }
        }
        return result;
    }
    static boolean allowed(ServerPlayer p,Entity v) {
        return p!=null && p.hasPermissions(2) && p.isAlive() && v instanceof Villager && v.isAlive()
                && !v.isRemoved() && p.level()==v.level() && p.distanceToSqr(v)<=32*32;
    }
    private static String unavailable(Villager v) {
        return switch(OperationGuard.gate(v)) {
            case WRITING, QUEUED -> "Журнал ещё записывается. Повторите включение позже.";
            case RETIRED -> "Сессия журнала завершена.";
            case QUARANTINED -> "История требует сверки.";
            case READY -> "Житель занят, спит или уже под контролем.";
        };
    }
    static int open(ServerPlayer p,Entity target) {
        if(!allowed(p,target) || p.distanceToSqr(target)>12*12 || !p.hasLineOfSight(target))
            return message(p,"Наведите прицел на жителя в пределах 12 блоков.",0);
        var last=sessions.get(p.getUUID());
        if(last!=null && last.resident.body==target) return control(p,"show");
        var a=Residents.enable((Villager)target);
        if(a==null) return message(p,unavailable((Villager)target),0);
        if(last!=null) close(p);
        sessions.put(p.getUUID(),new Session(a));
        if(OperationGuard.gate(a.body)==OperationGuard.Gate.QUARANTINED)
            return message(p,"Житель подключён. История требует сверки. Используйте /rebirth reconcile.",1);
        return message(p,"Rebirth включён. Меню слоёв — в управлении.",1);
    }
    private static int message(ServerPlayer p,String text,int code) {
        p.sendSystemMessage(Component.literal(text));
        return code;
    }
    static int control(ServerPlayer p,String mode) {
        var s=sessions.get(p.getUUID());
        if(s==null) return message(p,"Нет выбранного жителя.",0);
        if(mode.equals("off")) { close(p); return message(p,"Режим Rebirth выключен.",1); }
        if(s.visible==mode.equals("show")) return 1;
        s.visible=mode.equals("show");
        s.sent=-1;
        if(!s.visible) clear(p);
        return message(p,s.visible?"Observer включён.":"Observer скрыт. Восприятие продолжается.",1);
    }
    private static void close(ServerPlayer p) {
        var s=sessions.remove(p.getUUID());
        if(s!=null) {
            s.releasePeer();
            s.resident.disable();
            clear(p);
        }
    }
    private static void send(ServerPlayer p,DebugFrame f) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),f);
    }
    private static void clear(ServerPlayer p) {
        try { send(p,DebugFrame.resetPacket()); }
        catch(RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Observer reset was not delivered",ex);
        }
    }
    static void resetFrame(Residents a) {
        sessions.forEach((id,s)-> {
            if(s.resident==a) {
                s.sent=-1;
                var p=a.body.getServer().getPlayerList().getPlayer(id);
                if(p!=null) clear(p);
            }
        });
    }
    static boolean tracing(Residents a) {
        for(var s:sessions.values()) if(s.resident==a && s.visible) return true;
        return false;
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void publish(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || sessions.isEmpty()) return;
        var list=List.copyOf(sessions.entrySet());
        int first=cursor%list.size(),left=4;
        for(int i=0;i<list.size();i++) {
            int index=(first+i)%list.size();
            var entry=list.get(index);
            var p=e.getServer().getPlayerList().getPlayer(entry.getKey());
            var s=entry.getValue();
            var a=s.resident;
            if(s.peer!=null && (!allowed(p,s.peer.body) || Residents.active.get(s.peer.id.id())!=s.peer))
                s.releasePeer();
            if(!allowed(p,a.body) || Residents.active.get(a.id.id())!=a) {
                sessions.remove(entry.getKey());
                s.releasePeer();
                a.disable();
                if(p!=null) clear(p);
                continue;
            }
            long now=WorldClock.of(e.getServer()).tick().value();
            if(left>0 && s.visible && a.perception.frame!=null && now>=s.nextPacket &&
                    (s.sent!=a.perception.cycles || s.lastFast!=a.perception.criticalAt)) {
                try {
                    left--;
                    cursor=index+1;
                    long began=System.nanoTime();
                    var frame=DebugFrame.project(a);
                    if(profile) preparation+=System.nanoTime()-began;
                    send(p,frame);
                    packets++;
                    projectionNs+=System.nanoTime()-began;
                    s.sent=a.perception.cycles;
                    s.lastFast=a.perception.criticalAt;
                    s.nextPacket=now+5;
                } catch(RuntimeException ex) {
                    // A diagnostic failure must not change the villager's cognition.
                    s.visible=false;
                    clear(p);
                    com.mojang.logging.LogUtils.getLogger().error("Observer suspended after frame failure",ex);
                }
            }
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if(e.getEntity() instanceof ServerPlayer p) {
            var s=sessions.remove(p.getUUID());
            if(s!=null) { s.releasePeer(); s.resident.disable(); }
        }
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent e) { sessions.clear(); }
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e) {
        if(profile) com.mojang.logging.LogUtils.getLogger().info(
                "OBSERVER frames={} payload={} prepNs={} encodingNs={} projectSendNs={} visible={} visibleNs={} hidden={} hiddenNs={}",
                packets,bytes.sumThenReset(),preparation,encoding.sumThenReset(),projectionNs,
                visibleCycles,visibleNs,hiddenCycles,hiddenNs);
        sessions.clear();
        cursor=0;
        packets=projectionNs=preparation=visibleCycles=visibleNs=hiddenCycles=hiddenNs=0;
    }
    static void sampleCycle(long nanos) {
        if(sessions.size()!=2) return;
        int visible=0;
        for(var s:sessions.values()) if(s.visible) visible++;
        if(visible==2) { visibleCycles++; visibleNs+=nanos; }
        if(visible==0) { hiddenCycles++; hiddenNs+=nanos; }
    }
}

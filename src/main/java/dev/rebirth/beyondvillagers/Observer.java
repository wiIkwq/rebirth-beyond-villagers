package dev.rebirth.beyondvillagers;

import java.util.*;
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
            ResourceLocation.tryBuild(RebirthBeyondVillagers.ID,"observer"),()->"2","2"::equals,"2"::equals);
    private static final Map<UUID,Session> sessions=new HashMap<>();
    private static final class Session {
        final Residents resident;
        boolean visible=true;
        long sent=-1,lastFast=-1,nextPacket;
        Session(Residents resident) { this.resident=resident; }
    }
    static void register() {
        CHANNEL.registerMessage(0,DebugFrame.class,DebugFrame::encode,DebugFrame::decode,(frame,ctx)->{
            var context=ctx.get();
            context.enqueueWork(()->DebugFrame.received=frame);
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
        e.getDispatcher().register(root);
    }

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
    static int open(ServerPlayer p,Entity target) {
        if(!allowed(p,target) || p.distanceToSqr(target)>12*12 || !p.hasLineOfSight(target))
            return message(p,"Наведите прицел на жителя в пределах 12 блоков.",0);
        var last=sessions.get(p.getUUID());
        if(last!=null && last.resident.body==target) return control(p,"show");
        var a=Residents.enable((Villager)target);
        if(a==null) return message(p,"Житель занят, спит или уже под контролем.",0);
        if(last!=null) close(p);
        sessions.put(p.getUUID(),new Session(a));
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
            s.resident.disable();
            clear(p);
        }
    }
    private static void send(ServerPlayer p,DebugFrame f) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->p),f);
    }
    private static void clear(ServerPlayer p) {
        try { send(p,DebugFrame.CLEAR); }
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
        var it=sessions.entrySet().iterator();
        while(it.hasNext()) {
            var entry=it.next();
            var p=e.getServer().getPlayerList().getPlayer(entry.getKey());
            var s=entry.getValue();
            var a=s.resident;
            if(!allowed(p,a.body) || Residents.active.get(a.id.id())!=a) {
                it.remove();
                a.disable();
                if(p!=null) clear(p);
                continue;
            }
            long now=WorldClock.of(e.getServer()).tick().value();
            if(s.visible && a.perception.frame!=null && now>=s.nextPacket &&
                    (s.sent!=a.perception.cycles || s.lastFast!=a.perception.criticalAt)) {
                try {
                    send(p,DebugFrame.project(a));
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
            if(s!=null) s.resident.disable();
        }
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent e) { sessions.clear(); }
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e) { sessions.clear(); }
}

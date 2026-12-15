package dev.rebirth.beyondvillagers.client;

import dev.rebirth.beyondvillagers.*;
import dev.rebirth.beyondvillagers.DebugFrame.Layer;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID,value=Dist.CLIENT)
public final class ObserverClient {
    private static final EnumSet<Layer> defaults=EnumSet.of(Layer.BLOCKS,Layer.FOCUS,Layer.MEANING);
    private static final EnumSet<Layer> enabled=defaults.clone();
    private static final String[] names={"Лучи","Блоки и силуэты","Свободно","Неизвестно","Память","Фрагменты AVS",
            "Solid Graph","Void Graph","Unified Graph","Структуры","Гипотезы","Фокус","Уровни LOD","Время расчёта"};
    private static final KeyMapping menu=new KeyMapping("Rebirth Observer",GLFW.GLFW_KEY_O,"Rebirth");
    @Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static class Keys {
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent e) { e.register(menu); }
    }
    private static DebugFrame visible() {
        var mc=Minecraft.getInstance();
        DebugFrame.expire(System.nanoTime());
        var frame=DebugFrame.received;
        if(frame.entity()<0 || mc.level==null || mc.player==null || mc.options.hideGui
            || !mc.level.dimension().location().toString().equals(frame.dimension())
            || mc.level.getEntity(frame.entity())==null
            || !frame.matches(mc.level.getEntity(frame.entity()).getUUID())) return null;
        return frame;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { DebugFrame.disconnect(); }
    @SubscribeEvent public static void key(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        DebugFrame.expire(System.nanoTime());
        while(menu.consumeClick()) if(visible()!=null && Minecraft.getInstance().screen==null)
            Minecraft.getInstance().setScreen(new Layers());
    }
    private static class Layers extends Screen {
        Layers() { super(Component.literal("Rebirth   /   Observer")); }
        private Component label(Layer layer) {
            return Component.literal((enabled.contains(layer)?"§a✓  §f":"§8–  §7")+names[layer.ordinal()]);
        }
        @Override protected void init() {
            int left=width/2-149,top=height/2-79;
            for(var layer:Layer.values()) {
                int i=layer.ordinal();
                addRenderableWidget(Button.builder(label(layer),b->{
                    if(!enabled.remove(layer)) enabled.add(layer);
                    b.setMessage(label(layer));
                }).bounds(left+(i%2)*151,top+(i/2)*21,147,19).build());
            }
            addRenderableWidget(Button.builder(Component.literal("Сбросить"),b->{
                enabled.clear(); enabled.addAll(defaults); rebuildWidgets();
            }).bounds(left,top+151,147,20).build());
            addRenderableWidget(Button.builder(Component.literal("Готово"),b->onClose())
                    .bounds(left+151,top+151,147,20).build());
        }
        @Override public boolean isPauseScreen() { return false; }
        @Override public void render(GuiGraphics g,int x,int y,float dt) {
            renderBackground(g);
            g.drawCenteredString(font,title,width/2,height/2-96,0x80eddb);
            super.render(g,x,y,dt);
        }
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var frame=visible();
        var mc=Minecraft.getInstance();
        if(frame==null || mc.screen!=null) return;
        var g=event.getGuiGraphics();
        var lines=new ArrayList<String>();
        int split=frame.hud().size()-9;
        for(int i=0;i<frame.hud().size();i++) {
            if(i==4 && !enabled.contains(Layer.FOCUS)) continue;
            if(i>=5 && i<split && !frame.hud().get(i).startsWith("◆") && !enabled.contains(Layer.MEANING)) continue;
            if(i>=split && !enabled.contains(Layer.COST)) continue;
            lines.add(frame.hud().get(i));
        }
        lines.add("["+menu.getTranslatedKeyMessage().getString()+"] Слои    /rebirth off");
        int w=lines.stream().mapToInt(mc.font::width).max().orElse(0);
        var pose=g.pose();
        pose.pushPose();
        float scale=Math.min(1f,Math.min(g.guiWidth()*.39f/(w+16),g.guiHeight()*.70f/(lines.size()*11+14)));
        pose.scale(scale,scale,1);
        g.fill(6,6,18+w,14+11*lines.size(),0xcb0b1622);
        g.fill(6,6,8,14+11*lines.size(),0xff52debb);
        for(int i=0;i<lines.size();i++) g.drawString(mc.font,lines.get(i),12,11+i*11,
                i==0?0x71ffdc:i==lines.size()-1?0xf2d77c:0xe2eff8,false);
        pose.popPose();
    }

    @SubscribeEvent public static void world(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var f=visible();
        if(f==null) return;
        var pose=event.getPoseStack();
        var camera=event.getCamera().getPosition();
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        var buffer=buffers.getBuffer(RenderType.lines());
        for(var m:f.marks()) {
            if(!enabled.contains(m.layer())) continue;
            Vec3 a=m.a().subtract(camera),b=m.b().subtract(camera);
            int r=m.rgb()>>16 & 255,g=m.rgb()>>8 & 255,blue=m.rgb() & 255;
            if(m.size()!=0) {
                var bounds=new AABB(a,b).inflate(m.size()<0?.52:m.size()/2);
                LevelRenderer.renderLineBox(pose,buffer,bounds,r/255f,g/255f,blue/255f,.85f);
            } else {
                var d=b.subtract(a).normalize();
                if(d.lengthSqr()<.1) continue;
                for(var p:List.of(a,b))
                    buffer.vertex(pose.last().pose(),(float)p.x,(float)p.y,(float)p.z).color(r,g,blue,175)
                            .normal(pose.last().normal(),(float)d.x,(float)d.y,(float)d.z).endVertex();
            }
        }
        buffers.endBatch(RenderType.lines());
    }
}

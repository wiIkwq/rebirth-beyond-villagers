package lab;

import dev.rebirth.beyondvillagers.DebugFrame;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

/** Separate automation mod. Drives the ordinary UI, player commands and a tagged physical stimulus. */
@Mod("rebirth_local_driver")
public final class LauncherTest {
    private final String scenario=System.getProperty("rebirth.scenario","sequence");
    private final boolean walkingControl=scenario.equals("walking-control");
    private final boolean conceptUpgrade=scenario.equals("upgrade60");
    private final boolean routeUpgrade=scenario.equals("upgrade50"),concept=scenario.equals("concept");
    private final boolean experimental=scenario.equals("experimental");
    private final boolean angles=scenario.equals("angles");
    private final ShortSteps extra=scenario.equals("crowd")?new ShortSteps():null;
    private final boolean walking=extra!=null || walkingControl || scenario.equals("walking") || angles;
    private final boolean screen=scenario.equals("screen");
    private final boolean blocked=scenario.equals("talk-wall");
    private final boolean talking=blocked || scenario.equals("talk") || scenario.equals("remember") || scenario.equals("upgrade40");
    private final boolean previous=scenario.equals("upgrade30");
    private final boolean watching=screen || scenario.equals("observe") || scenario.equals("recall") || previous;
    private int demonstration;
    private volatile boolean centerStudent;
    private final boolean upgrade=scenario.equals("upgrade");
    // Opt-in matrix for the disposable integrated client. No changes to sent traffic.
    private final int delayMs=Integer.getInteger("rebirth.delayMs",-1);
    private int rendered,firstRender,lastStationary=-1;
    private long legStart;
    private boolean missedThreshold;
    private int walkGoal,walkStep,walkSamples,alignedWalkSamples;
    private float maxBodyError,maxHeadError,maxPitch;
    private final boolean quantities=scenario.equals("quantities") || scenario.equals("resume") || upgrade;
    private int target,finishAt;
    private final boolean probe=java.util.Set.of("baseline","first","third").contains(scenario);
    private int villagerPackets,playerPackets,missing,cracks,clears;
    private final boolean witness=scenario.startsWith("witness");
    private final boolean inspect=scenario.startsWith("inspect");
    private final boolean remote=inspect || witness || scenario.startsWith("network");
    private final String[] worlds=scenario.equals("sequence")?
            new String[]{"RebirthA","RebirthA","RebirthB","RebirthA"}:new String[]{"RebirthA"};
    private int stage,elapsed,wait,index,age,firstId;
    public LauncherTest() {
        if (!Files.isRegularFile(Path.of(".disposable")) || !"true".equals(System.getProperty("rebirth.test"))) {
            throw new IllegalStateException("Only use in an isolated test directory");
        }
        MinecraftForge.EVENT_BUS.addListener(this::tick);
        MinecraftForge.EVENT_BUS.addListener(this::pickup);
        if(walking) {
            if(delayMs>=0) {
                require(delayMs<=250,"delay range");
                MinecraftForge.EVENT_BUS.addListener(this::renderTime);
            }
            MinecraftForge.EVENT_BUS.addListener(this::stride);
            MinecraftForge.EVENT_BUS.addListener(this::renderWalking);
            MinecraftForge.EVENT_BUS.addListener(this::serverWalking);
        }
        if(watching || talking) MinecraftForge.EVENT_BUS.addListener(this::demonstrate);
        if(scenario.equals("upgrade40") && Boolean.getBoolean("rebirth.stationaryPeer"))
            MinecraftForge.EVENT_BUS.addListener(this::stationaryPeer);
    }
    // Separate control on a copy only. Keep the original peer, but isolate
    // spontaneous Vanilla movement during recall. The learner is unchanged.
    private void stationaryPeer(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if(!event.getLevel().isClientSide() && event.getEntity() instanceof net.minecraft.world.entity.npc.Villager v
                && v.getTags().contains("cl_peer")) {
            v.setNoAi(true);
            System.out.println("CL_STATIONARY_PEER,"+v.position());
        }
    }
    private void pickup(net.minecraftforge.event.entity.player.PlayerEvent.ItemPickupEvent event) {
        if(!probe) return;
        var p=event.getEntity();
        System.out.println("SERVER_PICKUP,"+event.getOriginalEntity().getId()+","+p.getId()+","+
                (p instanceof net.minecraftforge.common.util.FakePlayer)+","+event.getStack().getCount());
    }
    private void renderTime(TickEvent.RenderTickEvent event) {
        if(event.phase==TickEvent.Phase.END) rendered++;
    }
    private void trace(Minecraft mc) {
        mc.player.connection.getConnection().channel().pipeline().addBefore("packet_handler","audit_take",
                new io.netty.channel.ChannelInboundHandlerAdapter() {
            @Override public void channelRead(io.netty.channel.ChannelHandlerContext ctx,Object msg) throws Exception {
                if(msg instanceof net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket p)
                    mc.execute(()->{
                        if(mc.level==null || mc.player==null) return;
                        var actor=mc.level.getEntity(p.getPlayerId());
                        if(actor==null) missing++;
                        else if(actor==mc.player) playerPackets++;
                        else if(actor instanceof net.minecraft.world.entity.npc.Villager && (witness || actor.getId()==firstId)) villagerPackets++;
                        System.out.println("CLIENT_TAKE,"+p.getItemId()+","+p.getPlayerId()+","+p.getAmount()+","+
                                (actor==null?"missing":actor.getClass().getSimpleName())+","+mc.player.getId()+","+firstId+","+mc.options.getCameraType());
                    });
                if(msg instanceof net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket p)
                    mc.execute(()->{ if(p.getId()==firstId) { if(p.getProgress()<0 || p.getProgress()>9) clears++; else cracks++; } });
                if(walking && msg instanceof net.minecraft.network.protocol.game.ClientboundMoveEntityPacket p)
                    mc.execute(()->{
                        if(mc.level==null || !(p.getEntity(mc.level) instanceof net.minecraft.world.entity.npc.Villager v)) return;
                        System.out.println("WALK_WIRE,"+v.getId()+","+v.tickCount+","+p.hasRotation()+","+
                                p.getXa()+","+p.getZa()+","+p.getyRot()+","+p.getxRot()+","+v.getYRot()+","+v.getXRot());
                    });
                if(walking && msg instanceof net.minecraft.network.protocol.game.ClientboundRotateHeadPacket p)
                    mc.execute(()->{
                        if(mc.level!=null && p.getEntity(mc.level) instanceof net.minecraft.world.entity.npc.Villager v)
                            System.out.println("WALK_HEAD,"+v.getId()+","+v.tickCount+","+p.getYHeadRot());
                    });
                super.channelRead(ctx,msg);
            }
        });
        if(walking && delayMs>0) {
            // One event loop, same delay for the entire inbound play stream. Never sleep a tick.
            mc.player.connection.getConnection().channel().pipeline().addBefore("audit_take","audit_delay",
                    new io.netty.channel.ChannelInboundHandlerAdapter() {
                private int in,out;
                @Override public void channelRead(io.netty.channel.ChannelHandlerContext ctx,Object msg) {
                    long begin=System.nanoTime();
                    int order=++in;
                    ctx.executor().schedule(()->{
                        require(++out==order,"delivery order");
                        if(msg instanceof net.minecraft.network.protocol.game.ClientboundMoveEntityPacket)
                            System.out.println("WALK_DELAY,"+delayMs+","+order+","+(System.nanoTime()-begin));
                        ctx.fireChannelRead(msg);
                    },delayMs,java.util.concurrent.TimeUnit.MILLISECONDS);
                }
            });
        }
    }
    private static void require(boolean ok,String reason) {
        if(!ok) throw new IllegalStateException("Driver failed: "+reason);
    }
    private void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(++elapsed>3400) throw new IllegalStateException("Timeout at "+stage+" "+mc.screen);
        if(wait-->0 || mc.getOverlay()!=null) return;
        if(stage==0 && mc.screen instanceof TitleScreen title) {
            System.out.println("DRIVER_MENU "+index);
            if(index==worlds.length) {
                System.out.println("DRIVER_OK "+scenario);
                stage=3;
                mc.stop();
                return;
            }
            require(DebugFrame.received.entity()==-1,"stale frame on menu");
            age=0;
            if(remote) {
                int port=Integer.parseInt(scenario.substring(7));
                var address="127.0.0.1:"+port;
                stage=2;
                ConnectScreen.startConnecting(title,mc,ServerAddress.parseString(address),
                        new ServerData("Loopback",address,false),false);
            } else if((scenario.equals("sequence") && index%2==0) || scenario.equals("create") || scenario.equals("quantities") || screen || blocked || scenario.equals("observe") || scenario.equals("talk") || walking || probe || experimental || concept) {
                require(!Files.exists(Path.of("saves",worlds[index])),"refuse existing fixture");
                stage=1;
                CreateWorldScreen.openFresh(mc,title);
            } else {
                require(Files.isRegularFile(Path.of("saves",worlds[index],".driver-world")),"not a fixture");
                stage=2;
                mc.createWorldOpenFlows().loadLevel(title,worlds[index]);
            }
        } else if(stage==1 && mc.screen instanceof CreateWorldScreen create) {
            var ui=create.getUiState();
            ui.setName(worlds[index]);
            ui.setAllowCheats(true);
            ui.setSeed(index==0?"23456":"41122");
            ui.setWorldType(ui.getNormalPresetList().stream().filter(t->t.preset().is(WorldPresets.FLAT)).findFirst().orElseThrow());
            System.out.println("DRIVER_NEW "+ui.getTargetFolder());
            stage=2;
            create.keyPressed(257,0,0);
        } else if(stage==2 && mc.player!=null && mc.level!=null) {
            if(++age==1) {
                System.out.println("DRIVER_JOIN "+index);
                if(!remote) {
                    var dir=Path.of("saves",worlds[index]);
                    require(mc.getSingleplayerServer()!=null && Files.isDirectory(dir),"not a test world");
                    try { Files.writeString(dir.resolve(".driver-world"),"fixture"); }
                    catch(java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
                }
            }
            if(age==10 && !remote) mc.player.connection.sendCommand("reload");
            boolean play=index==0 && !scenario.equals("create");
            if(walking && age==4) trace(mc);
            if((remote || probe) && age==4) {
                mc.options.setCameraType(scenario.equals("third")?net.minecraft.client.CameraType.THIRD_PERSON_BACK:net.minecraft.client.CameraType.FIRST_PERSON);
                trace(mc);
            }
            if(inspect) inspect(mc);
            else if(concept || routeUpgrade || conceptUpgrade) acquisition(mc);
            else if(experimental) experiment(mc);
            else if(talking) conversation(mc);
            else if(watching) observation(mc);
            else if(walking) walking(mc);
            else if(quantities) stock(mc);
            else if(play && !witness) exercise(mc);
            if((inspect || quantities || walking || watching || talking || experimental || concept || routeUpgrade || conceptUpgrade)?age==finishAt:witness?villagerPackets>0 || age>1600:age==(play?392:55)) {
                require(DebugFrame.received.entity()==-1,"frame after off");
                mc.level.disconnect();
                mc.clearLevel(new TitleScreen());
                mc.setScreen(new TitleScreen());
                stage=0;
                wait=15;
                index++;
            }
        }
    }
    private int joint,visible,subject=-1;
    private long lastFrame;
    /** Two independently connected operators on a marked loopback fixture. */
    private void inspect(Minecraft mc) {
        var link=mc.player.connection;
        require(age<1600,"operator timeout");
        if(joint==0 && link.getOnlinePlayers().size()<2) return;
        joint++;
        var name=mc.player.getGameProfile().getName();
        boolean primary=name.equals("Dev");
        var tag="scope"+name;
        if(joint==40) {
            link.sendCommand("time set day");
            link.sendCommand("summon villager ~ ~ ~3 {Tags:[\""+tag+"\"]}");
            link.sendCommand("rebirth on @e[type=villager,tag="+tag+",limit=1,sort=nearest]");
            link.sendCommand("rebirth area 6");
        }
        var f=DebugFrame.received;
        if(f.entity()>=0 && f.serial()!=lastFrame) {
            if(subject<0) subject=f.entity();
            require(subject==f.entity(),"mixed sessions");
            visible++;
            lastFrame=f.serial();
            System.out.println("MULTI_FRAME "+name+" "+joint+" "+subject+" "+f.tick()+" "+f.serial()+" "+f.marks().size());
        }
        if(joint==110) {
            require(visible>1 && visible<=18,"frequency "+visible);
            link.sendCommand("rebirth hide");
        }
        if(joint==145) require(f.entity()==-1,"hidden");
        if(joint==185) link.sendCommand("rebirth show");
        if(joint==235) {
            require(f.entity()==subject,"resume");
            if(primary) link.sendCommand("deop Dev");
        }
        if(joint==275) {
            require(f.entity()==(primary?-1:subject),"permission scope");
            if(!primary) link.sendCommand("rebirth off");
            System.out.println("MULTI_DONE "+name+" "+subject+" "+visible+" "+f.entity());
            finishAt=age+25;
        }
    }
    private void stride(dev.rebirth.beyondvillagers.Stride hint) {
        System.out.println("WALK_HINT,"+hint.id+","+(17+net.minecraft.network.FriendlyByteBuf.getVarIntSize(hint.id)));
    }
    private void serverWalking(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END) return;
        if(extra!=null) extra.server(event.getServer().overworld());
        for(var v:event.getServer().overworld().getAllEntities())
            if(v instanceof net.minecraft.world.entity.npc.Villager body && body.getTags().contains("walking"))
                System.out.println("WALK_SERVER,"+body.getId()+","+body.tickCount+","+body.getX()+","+body.getZ()+","+
                        body.getYRot()+","+body.yHeadRot+","+body.getXRot());
    }

    // Detached client entity, never added to the world. Replay the last interpolation
    // target at each tick, as in ClientPacketListener.handleMoveEntity (three steps).
    private static void replayWalking(Minecraft mc,boolean interrupted) {
        var v=net.minecraft.world.entity.EntityType.VILLAGER.create(mc.level);
        v.moveTo(.5,-60,4.5,0,39.375f);
        v.yBodyRot=v.yHeadRot=0;
        double z=4.5;
        for(int tick=6;tick<=18;tick++) {
            z-=.14;
            boolean rotation=!interrupted || tick==7 || tick==11 || tick==12;
            v.lerpTo(.5,-60,z,rotation?-180:v.getYRot(),rotation?0:v.getXRot(),3,false);
            if(tick==6) v.lerpHeadTo(-180,3);
            v.tick();
            System.out.println("WALK_REPLAY,"+interrupted+","+tick+","+v.getYRot()+","+v.yBodyRot+","+v.yHeadRot+","+v.getXRot());
        }
    }

    private int round;
    private void acquisition(Minecraft mc) {
        var link=mc.player.connection;
        var who="@e[type=villager,tag=route_student,limit=1]";
        if(age==25) {
            link.sendCommand("difficulty peaceful");
            link.sendCommand("time set day");
            if(concept) {
                link.sendCommand("tp @s 5.5 -60 -3.5 42 13");
                link.sendCommand("summon villager 0.5 -60 0.5 {Tags:[\"route_student\"]}");
            } else link.sendCommand("tp @s 6.5 -60 0.5 40 12");
            link.sendCommand("rebirth on "+who);
            link.sendCommand("rebirth area 10");
            link.sendCommand("rebirth experimental "+(concept?"on":"frozen"));
            if(concept) link.sendCommand("rebirth concept on");
            if(conceptUpgrade) link.sendCommand("rebirth concept frozen");
        }
        if(age<30 || finishAt!=0) return;
        var hud=String.join(" | ",DebugFrame.received.hud());
        require(age<900,"acquisition "+hud);
        if(conceptUpgrade) {
            if(!hud.contains("Experimental FROZEN") || !hud.contains("Concept FROZEN") ||
                    !hud.contains("r4 SUPPORTED")) return;
        } else if(routeUpgrade) {
            if(!hud.contains("Experimental FROZEN") || !hud.contains("пары 2/16")) return;
        } else {
            if(round==0 || round<3 && hud.contains("minecraft:dirt "+(2*round)+"/"+(2*round)+" COMPLETED")) {
                if(round==2) {
                    require(hud.contains("SUPPORTED"),"formation "+hud);
                    link.sendCommand("rebirth experimental off");
                    link.sendCommand("rebirth concept frozen");
                }
                var at="execute at "+who+" align xyz run ";
                link.sendCommand(at+"setblock ~1 ~ ~ minecraft:dirt");
                link.sendCommand(at+"summon item ~0.5 ~0.02 ~-1.5 {Item:{id:\"minecraft:dirt\",Count:1b},Motion:[0.0d,0.0d,0.0d]}");
                link.sendCommand("rebirth area 10");
                link.sendCommand("rebirth goal minecraft:dirt "+(round==2?5:2*(round+1)));
                round++;
                return;
            }
            if(!hud.contains("minecraft:dirt 5/5 COMPLETED")) return;
            require(hud.contains("CONCEPT") && hud.contains("FROZEN"),"reuse "+hud);
        }
        System.out.println("DRIVER_COGNITIVE "+hud);
        link.sendCommand("rebirth off");
        finishAt=age+25;
    }
    private void experiment(Minecraft mc) {
        var link=mc.player.connection;
        if(age==25) {
            link.sendCommand("difficulty peaceful");
            link.sendCommand("time set day");
            link.sendCommand("tp @s 5.5 -60 -3.5 42 13");
            link.sendCommand("summon villager 0.5 -60 0.5 {Tags:[\"route_student\"]}");
            link.sendCommand("rebirth on @e[type=villager,tag=route_student,limit=1]");
            link.sendCommand("rebirth area 10");
            link.sendCommand("rebirth experimental on");
            link.sendCommand("rebirth go 3 4");
        }
        if(age<30 || finishAt!=0) return;
        var hud=String.join(" | ",DebugFrame.received.hud());
        if(age%80==0) System.out.println("DRIVER_ROUTE "+age+" "+hud);
        require(age<1700 && !hud.contains("STOPPED"),"route "+hud);
        if(!hud.contains("DONE") || !hud.contains("ARRIVED")) return;
        require(hud.contains("SUPPORTED") && hud.contains("движение B"),"application "+hud);
        System.out.println("DRIVER_APPLIED "+hud);
        link.sendCommand("rebirth off");
        finishAt=age+25;
    }
    private void walking(Minecraft mc) {
        if(age==20) {
            replayWalking(mc,true);
            replayWalking(mc,false);
        }
        var link=mc.player.connection;
        var body="@e[type=villager,tag=walking,limit=1]";
        if(age==25) {
            link.sendCommand("difficulty peaceful");
            link.sendCommand("time set day");
            link.sendCommand("tp @s 5.5 -58 -0.5 42 13");
            link.sendCommand("summon villager 0.5 -60 4.5 {Tags:[\"walking\"],Rotation:[0f,40f]}");
            link.sendCommand("rebirth on "+body);
            if(extra!=null) for(int x:new int[]{-2,1})
                link.sendCommand("summon villager "+(x+.5)+" -60 9.5 {NoAI:1b,Tags:[\"short_step\"],Rotation:[0f,40f]}");
            nextWalk(link,body,"~ ~ ~-3",1);
        }
        if(walkGoal==0 || finishAt!=0) return;
        require(age<1800,"walking fixture "+DebugFrame.received.hud());
        if(DebugFrame.received.hud().stream().noneMatch(row->row.contains("minecraft:oak_log "+walkGoal+"/"+walkGoal+" COMPLETED"))) return;
        System.out.println("WALK_CLIENT_LEG,"+walkGoal+","+walkSamples+","+alignedWalkSamples+","+
                maxBodyError+","+maxHeadError+","+maxPitch);
        if(delayMs>=0) {
            System.out.println("WALK_CLOCK,"+walkGoal+","+delayMs+","+(rendered-firstRender)+","+(System.nanoTime()-legStart));
            // Preserve all failures, collect the remaining legs before raising the same gate.
            missedThreshold|=alignedWalkSamples<3 || walkSamples<5;
            if(extra!=null && walkGoal==4) extra.verify();
            if(walkGoal==4) require(!missedThreshold,"renderer threshold failed in matrix");
        } else {
            if(!walkingControl) require(alignedWalkSamples>=3,"renderer never settled on leg "+walkGoal);
            require(walkSamples>=5,"missing rendered movement on leg "+walkGoal);
        }
        walkSamples=alignedWalkSamples=0;
        maxBodyError=maxHeadError=maxPitch=0;
        switch(walkGoal) {
            case 1 -> nextWalk(link,body,"~-3 ~ ~",2);
            case 2 -> nextWalk(link,body,"~ ~ ~3",3);
            case 3 -> nextWalk(link,body,"~3 ~ ~",4);
            case 4 -> {
                link.sendCommand("rebirth off");
                finishAt=age+25;
            }
        }
    }

    private void nextWalk(ClientPacketListener link,String body,String offset,int goal) {
        legStart=System.nanoTime();
        firstRender=rendered;
        walkGoal=goal;
        walkStep=0;
        if(angles) {
            String delta=switch(goal) {
                case 1 -> "~3 ~0.05 ~2";
                case 2 -> "~-2 ~0.05 ~3";
                case 3 -> "~-3 ~0.05 ~-2";
                default -> "~2 ~0.05 ~-3";
            };
            link.sendCommand("execute at "+body+" run summon item "+delta+
                    " {Item:{id:\"minecraft:oak_log\",Count:1b},Motion:[0d,0d,0d]}");
        } else link.sendCommand("execute at "+body+" run setblock "+offset+" oak_log");
        link.sendCommand("rebirth area 6");
        link.sendCommand("rebirth goal minecraft:oak_log "+goal);
    }

    private void renderWalking(RenderLivingEvent.Post<?,?> event) {
        var v=event.getEntity();
        if(extra!=null && v instanceof net.minecraft.world.entity.npc.Villager actor) extra.sample(actor,event.getPartialTick());
        if(walkGoal==0 || finishAt!=0 || v.getId()!=DebugFrame.received.entity() || v.tickCount==walkStep) return;
        double x=v.getX()-v.xOld,z=v.getZ()-v.zOld;
        if(x*x+z*z<1e-4) {
            if(delayMs>=0 && lastStationary!=v.tickCount) {
                lastStationary=v.tickCount;
                System.out.println("WALK_STILL,"+walkGoal+","+v.tickCount+","+v.getViewXRot(event.getPartialTick()));
            }
            return;
        }
        walkStep=v.tickCount;
        float partial=event.getPartialTick();
        float direction=(float)Math.toDegrees(Math.atan2(-x,z));
        float body=Mth.rotLerp(partial,v.yBodyRotO,v.yBodyRot);
        float head=Mth.rotLerp(partial,v.yHeadRotO,v.yHeadRot);
        float pitch=v.getViewXRot(partial);
        float yaw=Mth.rotLerp(partial,v.yRotO,v.getYRot());
        walkSamples++;
        float bodyError=Math.abs(Mth.wrapDegrees(body-direction));
        float headError=Math.abs(Mth.wrapDegrees(head-direction));
        float expected=angles?-56.31f+90*(walkGoal-1):270-90*walkGoal;
        boolean aligned=Math.abs(Mth.wrapDegrees(direction-expected))<(angles?6:20) && bodyError<8 && headError<8
                && Math.abs(Mth.wrapDegrees(yaw-direction))<8 && Math.abs(pitch)<8;
        if(aligned) alignedWalkSamples++;
        if(delayMs>=0) System.out.println("WALK_GATE,"+walkGoal+","+v.tickCount+","+aligned);
        maxBodyError=Math.max(maxBodyError,bodyError);
        maxHeadError=Math.max(maxHeadError,headError);
        maxPitch=Math.max(maxPitch,Math.abs(pitch));
        System.out.printf(java.util.Locale.ROOT,"WALK_CLIENT,%d,%d,%.3f,%.2f,%.2f,%.2f,%.2f,%.2f%n",
                walkGoal,v.tickCount,partial,direction,yaw,body,head,pitch);
    }

    // Physical stimulus only. No access to the observer's decisions or memory.
    private void demonstrate(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.START || !event.getServer().isSingleplayer()) return;
        var l=event.getServer().overworld();
        if(scenario.equals("upgrade40") && age>=70 && age<=150) {
            for(var v:l.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                    new net.minecraft.world.phys.AABB(-12,-61,-12,13,-57,13),
                    v->v.getTags().contains("cl_peer") || v.getTags().contains("ol_student")))
                System.out.println("CL_POSITION,"+l.getGameTime()+","+v.getTags()+","+v.position()+","+v.getDeltaMovement());
        }
        if(centerStudent) {
            centerStudent=false;
            // On an upgrade the tagged resident may have wandered before session activation.
            // Cover the operator's selection range around the test spawn.
            var pupils=l.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                    new net.minecraft.world.phys.AABB(-12,-61,-12,13,-57,13),v->v.getTags().contains("ol_student"));
            require(pupils.size()==1,"student fixture");
            var student=pupils.get(0);
            // Test reset before training or recall. Establish ground by real collision.
            student.moveTo(.5,-60,4.5,0,0);
            student.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            student.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(0,-.01,0));
            System.out.println("OL_START,"+scenario+","+student.position()+","+student.onGround());
        }
        if(!scenario.equals("observe")) return;
        for(var v:l.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class,
                new net.minecraft.world.phys.AABB(-4,-61,6,4,-57,9),v->v.getTags().contains("ol_demo"))) {
            int t=demonstration++;
            if(t/45<6 && t%45>=18 && t%45<39)
                v.move(net.minecraft.world.entity.MoverType.SELF,new net.minecraft.world.phys.Vec3(t/45%2==0?.14:-.14,-.08,0));
            if(t%45==40) System.out.println("DEMO_POSE,"+t+","+v.position());
            if(t==280) v.discard();
        }
    }
    // Only commands and HUD. The speaker learns through two ordinary goals with the pupil absent.
    private void conversation(Minecraft mc) {
        var link=mc.player.connection;
        boolean remember=scenario.equals("remember") || scenario.equals("upgrade40");
        String peer="@e[type=villager,tag=cl_peer,limit=1]";
        String student="@e[type=villager,tag=ol_student,limit=1]";
        String dirt=" {Item:{id:\"minecraft:dirt\",Count:1b},Motion:[0d,0d,0d]}";
        var hud=DebugFrame.received.hud();
        if(age%40==0) System.out.println("CL_HUD,"+scenario+","+age+","+hud.stream().filter(v->v.startsWith("◆")).toList());
        if(age==25) {
            link.sendCommand("difficulty peaceful");
            link.sendCommand("time set day");
            link.sendCommand("tp @s 0.5 -60 0.5 0 0");
            if(!remember) {
                link.sendCommand("summon villager 0.5 -60 7.5 {Tags:[\"cl_peer\"]}");
                link.sendCommand("rebirth on "+peer);
            }
        }
        if(!remember) {
            if(age==35) {
                link.sendCommand("tp "+peer+" 0.5 -60 7.5");
                link.sendCommand("rebirth learning on");
                link.sendCommand("rebirth area 6");
            }
            if(age==45 || age==135) {
                if(age==135) require(hud.stream().anyMatch(v->v.contains("minecraft:dirt 1/1 COMPLETED")),"practice one "+hud);
                link.sendCommand("summon item "+(age==45?"3.5":"0.5")+" -59.97 7.5"+dirt);
                link.sendCommand("rebirth goal minecraft:dirt "+(age==45?1:2));
            }
            if(age==225) {
                require(hud.stream().anyMatch(v->v.contains("EL ON") && v.contains("SUPPORTED")),"practice two "+hud);
                System.out.println("CL_SPEAKER,"+hud.stream().filter(v->v.contains("EL ON")).toList());
                link.sendCommand("summon villager 0.5 -60 4.5 {Tags:[\"ol_student\"]}");
                link.sendCommand("rebirth on "+student);
                link.sendCommand("rebirth peer "+peer);
            }
        }
        int base=remember?35:225;
        if(remember && age==base) {
            link.sendCommand("rebirth on "+student);
            link.sendCommand("rebirth reconcile");
        }
        if(age==base+5) centerStudent=true;
        if(age==base+10) {
            link.sendCommand("rebirth communication "+(remember?"frozen":"on"));
            link.sendCommand("rebirth area 6");
        }
        int wanted=scenario.equals("upgrade40")?3:remember?2:1;
        if(age==base+40) {
            if(remember) require(hud.stream().anyMatch(v->v.contains("CL FROZEN n=1 REPORTED")),"lost claim "+hud);
            if(blocked) link.sendCommand("fill -3 -60 6 3 -57 6 stone");
            link.sendCommand("summon item 2.5 -59.97 4.5"+dirt);
            link.sendCommand("setblock 0 -60 3 dirt");
            link.sendCommand("rebirth goal minecraft:dirt "+wanted);
        }
        if(age>base+40 && finishAt==0) {
            require(age<base+250,"communication timeout "+hud);
            if(hud.stream().anyMatch(v->v.contains("minecraft:dirt "+wanted+"/"+wanted+" COMPLETED"))) {
                System.out.println("CL_CLIENT,"+scenario+","+age+","+hud.stream().filter(v->v.startsWith("◆")).toList());
                if(blocked) require(hud.stream().anyMatch(v->v.contains("CL ON n=0") && v.contains("R=0")),"wall "+hud);
                else require(hud.stream().anyMatch(v->v.contains("n=1 REPORTED") && v.contains(remember?"Q=0 R=0":"Q=1 R=1"))
                        && hud.stream().anyMatch(v->v.contains("смена источника")),"choice "+hud);
                link.sendCommand("setblock 0 -60 3 air");
                link.sendCommand("rebirth off");
                finishAt=age+18;
            }
        }
    }

    private void observation(Minecraft mc) {
        var link=mc.player.connection;
        boolean recall=scenario.equals("recall") || previous;
        int wanted=previous?2:1;
        if(age==25) {
            link.sendCommand("difficulty peaceful");
            link.sendCommand("time set day");
            link.sendCommand("tp @s 0.5 -60 0.5 0 0");
            if(!recall) link.sendCommand("summon villager 0.5 -59.9 4.5 {Tags:[\"ol_student\"]}");
        }
        if(age==32) link.sendCommand("rebirth on @e[type=villager,tag=ol_student,limit=1]");
        if(previous && age==34) link.sendCommand("rebirth reconcile");
        if(age==35) centerStudent=true;
        if(age==38) link.sendCommand("rebirth observation "+(recall?"frozen":"on"));
        if(screen && age>=50) {
            screenTrial(link);
            return;
        }
        if(age==55 && !recall) link.sendCommand("summon villager -0.5 -60 7.5 {NoAI:1b,Tags:[\"ol_demo\"]}");
        var hud=DebugFrame.received.hud();
        if(age%50==0) System.out.println("OL_CLIENT,"+scenario+","+age+","+hud.stream().filter(v->v.contains("OL ")).toList());
        if(age==(recall?75:360)) {
            require(hud.stream().anyMatch(v->v.contains("OL "+(recall?"FROZEN":"ON")) && v.contains("OBSERVED 8t")),"no transfer "+hud);
            if(!recall) {
                link.sendCommand("rebirth off");
                finishAt=age+15;
            } else {
                link.sendCommand("rebirth area 6");
                link.sendCommand("execute at @e[type=villager,tag=ol_student,limit=1] run summon item ~2 ~0.03 ~ {Item:{id:\"minecraft:dirt\",Count:1b},Motion:[0d,0d,0d]}");
                link.sendCommand("execute at @e[type=villager,tag=ol_student,limit=1] run setblock ~ ~ ~1 dirt");
                link.sendCommand("rebirth goal minecraft:dirt "+wanted);
            }
        }
        if(recall && age>75 && finishAt==0) {
            require(age<270,"no held-out pickup "+hud);
            if(hud.stream().anyMatch(v->v.contains("minecraft:dirt "+wanted+"/"+wanted+" COMPLETED"))) {
                System.out.println("OL_HELD_OUT,"+age+","+hud.stream().filter(v->v.startsWith("◆")).toList());
                require(hud.stream().anyMatch(v->v.contains("смена источника") && v.contains("8t")),"unexpected choice "+hud);
                link.sendCommand("rebirth off");
                finishAt=age+20;
            }
        }
    }

    // Manual single-player stimulus. Only the separate, inactive demonstration dummy moves.
    private void screenTrial(ClientPacketListener link) {
        if(age==50) {
            link.sendCommand("gamemode creative");
            link.sendCommand("gamerule commandBlockOutput false");
            link.sendCommand("fill -3 -60 6 3 -57 6 stone");
            link.sendCommand("summon villager -0.5 -60 7.5 {NoAI:1b,Tags:[\"demo\"]}");
        }
        if(age==250 || age==550) {
            var ol=DebugFrame.received.hud().stream().filter(v->v.contains("OL ON")).findFirst().orElseThrow();
            System.out.println("OL_SCREEN,"+age+","+ol);
            require(ol.contains(age==250?"n=0/0":"OBSERVED 8t"),"OL screen "+ol);
            if(age==250) link.sendCommand("fill -3 -60 6 3 -57 6 air");
            else {
                link.sendCommand("rebirth off");
                finishAt=age+18;
            }
        }
        int t=age<250?age-70:age-270;
        if(t<0 || t>=(age<250?180:270)) return;
        if(t%45==0) {
            boolean east=t/45%2==0;
            link.sendCommand("setblock 6 -60 0 repeating_command_block{auto:1b,Command:\"execute positioned "+
                    (east?"2.5":"-0.5")+" -60 7.5 as @e[type=villager,tag=demo,distance=0.1..5,limit=1] at @s run tp @s ~"+
                    (east?"0.14":"-0.14")+" ~ ~\"}");
        }
        if(t%45==32) link.sendCommand("setblock 6 -60 0 air");
    }

    private void stock(Minecraft mc) {
        var link=mc.player.connection;
        boolean resume=scenario.equals("resume") || upgrade;
        var body="@e[type=villager,tag=quantity,limit=1]";
        if(age==25) {
            link.sendCommand("difficulty peaceful");
            link.sendCommand("time set day");
            link.sendCommand("tp @s 0.5 -60 0.5 0 0");
            if(!resume) link.sendCommand("summon villager 0.5 -60 4.5 {Tags:[\"quantity\"]}");
            link.sendCommand("rebirth on "+body);
        }
        if(age==40) {
            link.sendCommand("rebirth learning "+(resume?"frozen":"on"));
            if(resume) {
                link.sendCommand("rebirth reconcile");
                link.sendCommand("execute at "+body+" run setblock ~ ~ ~2 oak_log");
            } else {
                link.sendCommand("fill -1 -60 6 -1 -57 6 oak_log");
                link.sendCommand("fill 1 -60 6 1 -57 6 oak_log");
            }
            link.sendCommand("rebirth area 6");
        }
        if(age==60) {
            target=upgrade?10:resume?9:1;
            link.sendCommand("rebirth goal minecraft:oak_log "+target);
        }
        if(target==0 || finishAt>0) return;
        var hud=DebugFrame.received.hud();
        if(age%100==0) System.out.println("QUANTITY_HUD "+age+" "+hud.stream().filter(s->s.startsWith("◆")).toList());
        require(age<1700,"quantities "+hud);
        if(hud.stream().noneMatch(row->row.contains("minecraft:oak_log "+target+"/"+target+" COMPLETED"))) return;
        System.out.println("STOCK_CONFIRMED,"+scenario+","+age+","+target);
        System.out.println("EL_CLIENT,"+scenario+","+target+","+hud.stream().filter(line->line.contains("EL ")).toList());
        link.sendCommand("rebirth status");
        if(target>=8) {
            link.sendCommand("rebirth off");
            finishAt=age+25;
        } else {
            target=target==1?4:8;
            link.sendCommand("rebirth goal minecraft:oak_log "+target);
        }
    }
    private void exercise(Minecraft mc) {
        var link=mc.player.connection;
        if(age==32) {
            link.sendCommand("time set day");
            link.sendCommand("tp @s 0.5 -60 0.5 0 0");
            link.sendCommand("tag @e[tag=rpe_a] remove rpe_a");
            link.sendCommand("tag @e[tag=rpe_b] remove rpe_b");
            link.sendCommand("setblock 0 -60 7 minecraft:oak_log");
            link.sendCommand("summon minecraft:villager 0.5 -60 4.5 {Tags:[\"rpe_a\"]}");
            link.sendCommand("rebirth on @e[type=villager,tag=rpe_a,limit=1,sort=nearest]");
        }
        if(age==48) {
            link.sendCommand("rebirth area 6");
            link.sendCommand("rebirth "+(remote?"stock minecraft:oak_log 1 1":"goal minecraft:oak_log 1"));
        }
        if(probe && age==210) link.sendCommand("summon item ~ ~ ~ {Item:{id:\"minecraft:apple\",Count:1b},PickupDelay:4s}");
        if(probe && age==240) {
            var bag=mc.player.getInventory();
            System.out.println("TAKE_SUMMARY,"+villagerPackets+","+playerPackets+","+missing+","+cracks+","+clears);
            require(bag.countItem(net.minecraft.world.item.Items.APPLE)==1 &&
                    bag.countItem(net.minecraft.world.item.Items.OAK_LOG)==0 && playerPackets==1,"player inventory");
            if(!scenario.equals("baseline")) require(villagerPackets==1 && missing==0 && cracks>0 && clears>0,"recipient/progress");
        }
        if(age==248) {
            var hud=DebugFrame.received.hud();
            require(hud.stream().anyMatch(row->row.contains("minecraft:oak_log 1/1 COMPLETED")),"goal "+hud);
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"achievement.png",mc.getMainRenderTarget(),
                    msg->System.out.println("DRIVER_CAPTURE "+msg.getString()));
            System.out.println("DRIVER_GOAL "+hud);
            link.sendCommand("rebirth status");
            link.sendCommand("rebirth cancel");
        }
        if(scenario.equals("first")) {
            if(age==250) {
                cracks=clears=0;
                link.sendCommand("execute at @e[type=villager,tag=rpe_a,limit=1] run setblock ~ ~ ~1 oak_log");
                link.sendCommand("rebirth area 6");
                link.sendCommand("rebirth goal minecraft:oak_log 2");
            }
            if(age==271) link.sendCommand("rebirth cancel");
            if(age==299) {
                System.out.println("CANCEL_PROGRESS,"+cracks+","+clears+","+villagerPackets);
                require(cracks>0 && clears>0 && villagerPackets==1,"clear cancelled progress");
            }
        }
        if(age==65 || age==78 || age==91) {
            var f=DebugFrame.received;
            if(f.entity()>=0) {
                var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                try {
                    DebugFrame.encode(f,buf);
                    require(buf.readableBytes()<65536,"frame size");
                    System.out.println("DRIVER_FRAME "+age+" "+buf.readableBytes()+" "+f.marks().size()+" "+f.hud());
                } finally { buf.release(); }
                net.minecraft.client.Screenshot.grab(mc.gameDirectory,"adaptive-"+age+".png",mc.getMainRenderTarget(),
                        msg->System.out.println("DRIVER_CAPTURE "+msg.getString()));
            }
        }
        if(age==70) {
            var f=DebugFrame.received;
            require(f.entity()>=0 && !f.marks().isEmpty(),"no projection");
            firstId=f.entity();
            net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(79));
        }
        if(age==80) {
            require(mc.screen!=null && mc.screen.children().size()==16,"menu");
            for(int i=0;i<14;i++) {
                var b=(net.minecraft.client.gui.components.Button)mc.screen.children().get(i);
                if(!b.getMessage().getString().contains("✓")) b.onPress();
                require(b.getMessage().getString().contains("✓"),"toggle "+i);
            }
            mc.setScreen(null);
            System.out.println("DRIVER_LAYERS 14");
        }
        if(age==275) {
            link.sendCommand("summon minecraft:villager 2.5 -60 4.5 {Tags:[\"rpe_b\"]}");
            link.sendCommand("rebirth on @e[type=villager,tag=rpe_b,limit=1,sort=nearest]");
        }
        if(age==302) {
            require(DebugFrame.received.entity()>=0 && DebugFrame.received.entity()!=firstId,"switch");
            link.sendCommand("rebirth hide");
        }
        if(age==320) {
            require(DebugFrame.received.entity()==-1,"hide");
            link.sendCommand("rebirth show");
        }
        if(age==350) {
            require(DebugFrame.received.entity()>=0,"show");
            System.out.println("DRIVER_SWITCH_HIDE_SHOW");
            if(!remote) link.sendCommand("rebirth off");
        }
        if(age==384) {
            require(DebugFrame.received.entity()==-1,"observer still active");
            System.out.println(remote?"DRIVER_PERMISSION_REVOKED":"DRIVER_OFF");
        }
    }
}

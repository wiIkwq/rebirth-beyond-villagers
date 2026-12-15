package dev.rebirth.beyondvillagers;

import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.*;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.gametest.*;

@GameTestHolder(RebirthBeyondVillagers.ID)
@PrefixGameTestTemplate(false)
public class ResidentTests {
    @GameTest(template="lab",timeoutTicks=140)
    public static void session(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.FARMER));
        v.setVillagerXp(42);
        v.getInventory().setItem(0,new ItemStack(Items.APPLE,3));
        v.getOffers().add(new MerchantOffer(new ItemStack(Items.DIAMOND),new ItemStack(Items.BREAD),1,2,0));
        var old=v.saveWithoutId(new CompoundTag());
        var a=Residents.enable(v);
        h.assertTrue(a!=null && Residents.enable(v)==null,"duplicate");
        h.startSequence().thenWaitUntil(()->h.assertTrue(a.perception.cycles>0,"no graph published")).thenExecute(()->{
            h.assertTrue(a.perception.cycles>0 && v.getUUID().equals(a.id.id()),"inactive");
            a.disable();
            var now=v.saveWithoutId(new CompoundTag());
            for (String key:new String[]{"Inventory","Offers","VillagerData","Xp","UUID"})
                h.assertTrue(old.contains(key) && old.get(key).equals(now.get(key)),key);
            h.assertTrue(!v.isNoAi() && !Residents.active.containsKey(v.getUUID()),"restore");
            v.setNoAi(true);
            h.assertTrue(Residents.enable(v)==null && v.isNoAi(),"foreign flag");
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void dryRunReplacement(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        v.getInventory().setItem(0,new ItemStack(Items.APPLE,3));
        var copy=ProbeMob.type.create(h.getLevel());
        var input=v.saveWithoutId(new CompoundTag());
        input.put(RebirthBeyondVillagers.ID,copy.saveWithoutId(new CompoundTag()).getCompound(RebirthBeyondVillagers.ID));
        copy.load(input);
        h.assertTrue(copy.getUUID().equals(v.getUUID()),"UUID");
        var output=copy.saveWithoutId(new CompoundTag());
        h.assertTrue(!output.contains("VillagerData") && !output.contains("Inventory"),"recheck adapter need");
        h.assertTrue(!copy.isAddedToWorld() && h.getLevel().getEntity(v.getUUID())==v,"source changed");
        h.succeed();
    }

    @GameTest(template="lab")
    public static void fullCycle(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        PerceptionTests.geometryOnly(v);
        var a=Residents.enable(v);
        var p=net.minecraft.core.BlockPos.containing(v.getEyePosition()).south(2);
        h.getLevel().setBlockAndUpdate(p,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        h.startSequence().thenWaitUntil(()->h.assertTrue(a.perception.frame!=null,"missing first frame"))
        .thenExecute(()->{
            var f=a.perception.frame;
            h.assertTrue(f!=null && f.scan().raysStarted()>=64 && f.scan().raysStarted()<=256 && f.scan().ends().isEmpty(),"sleeping pipeline");
            h.assertTrue(f.levels().containsKey(VoxelSensor.cell(p)) && f.focus().isPresent(),"no focus");
            h.assertTrue(f.geometry().space().solid().fragments().membership().containsKey(VoxelSensor.cell(p)),"graph");
            var packet=DebugFrame.project(a);
            var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                DebugFrame.encode(packet,buf);
                h.assertTrue(buf.readableBytes()<65536,"frame too large");
                var decoded=DebugFrame.decode(buf);
                h.assertTrue(decoded.marks().size()==packet.marks().size() && decoded.hud().equals(packet.hud()),"codec");
                h.assertTrue(f==a.perception.frame,"observer mutation");
                h.assertTrue(decoded.matches(v.getUUID()) && !decoded.matches(java.util.UUID.randomUUID()),"reused id");
                DebugFrame.receive(decoded,100);
                DebugFrame.expire(2_000_000_099L);
                h.assertTrue(DebugFrame.received==decoded,"early expiry");
                DebugFrame.expire(2_000_000_100L);
                h.assertTrue(DebugFrame.received==DebugFrame.CLEAR,"stale frame");
                DebugFrame.receive(DebugFrame.resetPacket(),101);
                DebugFrame.receive(decoded,102);
                h.assertTrue(DebugFrame.received==DebugFrame.CLEAR,"late delivery after clear");
                DebugFrame.disconnect();
            } finally { buf.release(); }
            var player=new net.minecraftforge.common.util.FakePlayer(h.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"guest"));
            player.setPos(v.position());
            h.assertTrue(!Observer.allowed(player,v),"unauthorized");
            h.getLevel().removeBlock(p,false);
        }).thenWaitUntil(()->h.assertTrue(a.perception.cycles>=2,"missing second frame")).thenExecute(()->{
            h.assertTrue(a.perception.cycles>=2 && !a.perception.frame.levels().containsKey(VoxelSensor.cell(p)),"delta");
            v.discard();
            h.assertTrue(!Residents.active.containsKey(v.getUUID()),"leaked resident");
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void brainAndAutosave(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        var key=net.minecraft.world.entity.ai.memory.MemoryModuleType.HEARD_BELL_TIME;
        v.getBrain().setMemoryWithExpiry(key,0L,100L);
        var a=Residents.enable(v);
        h.runAfterDelay(6,()->{
            h.assertTrue(v.getBrain().getTimeUntilExpiry(key)==100,"vanilla brain ran");
            var saved=v.saveWithoutId(new CompoundTag());
            h.assertTrue(!saved.getBoolean("NoAI"),"paused in ordinary save");
            a.disable();
        });
        h.runAfterDelay(12,()->{
            h.assertTrue(v.getBrain().getTimeUntilExpiry(key)<100,"vanilla brain did not resume");
            h.succeed();
        });
    }

    @GameTest(template="lab")
    public static void malformedFrames(GameTestHelper h) {
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            DebugFrame.encode(DebugFrame.CLEAR,buf);
            h.assertTrue(DebugFrame.CLEAR.equals(DebugFrame.decode(buf)),"reset");
            for(int i=0;i<5;i++) {
                buf.clear();
                DebugFrame.encode(DebugFrame.CLEAR,buf);
                switch(i) {
                    case 0 -> buf.writeByte(0);
                    case 1 -> buf.setDouble(13,Double.NaN);
                    case 2 -> buf.setInt(0,1);
                    case 3 -> { buf.setByte(37,1); buf.setByte(38,255); }
                    case 4 -> { buf.setByte(37,1); buf.writeInt(0).writeFloat(Float.POSITIVE_INFINITY); }
                }
                try { DebugFrame.decode(buf); h.fail("invalid payload "+i); }
                catch(IllegalArgumentException expected) { /* rejected by codec */ }
            }
        } finally { buf.release(); }
        h.succeed();
    }

    @GameTest(template="lab",timeoutTicks=180)
    public static void sessionFence(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,2,2,2);
        PerceptionTests.geometryOnly(v);
        var first=Residents.enable(v);
        long initial=first.perception.generation;
        h.startSequence().thenWaitUntil(()->h.assertTrue(first.perception.frame!=null,"no initial frame"))
            .thenExecute(()->v.setPos(v.position().add(4,0,0)))
            .thenWaitUntil(()->h.assertTrue(first.perception.generation!=initial && first.perception.frame!=null,"teleport"))
            .thenExecute(()->{
                var p=first.perception;
                h.assertTrue(Math.abs(p.frame.self().pose().eyeX()-v.getX())<.1 && p.delta.past().isEmpty(),"mixed poses");
                h.assertTrue(!first.retired.isEmpty() && first.retired.size()<=768,"lost historical observations");
                first.disable();
                var next=Residents.enable(v);
                h.assertTrue(next!=null && next.perception.generation!=p.generation && next.perception.frame==null,"old generation");
                h.assertTrue(first.clock.active()>0 && first.clock.active()==next.clock.active(),"active time reset");
                next.disable();
                var saved=v.getPersistentData().getCompound(RebirthBeyondVillagers.ID+"_active_time");
                saved.putLong("last",Long.MAX_VALUE);
                var copy=saved.copy();
                h.assertTrue(Residents.enable(v)==null && saved.equals(copy),"clock regression accepted");
                v.kill();
            }).thenWaitUntil(()->h.assertTrue(!Residents.active.containsKey(v.getUUID()),"death did not release"))
            .thenSucceed();
    }

    @GameTest(template="lab")
    public static void releaseOnTransfer(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        var a=Residents.enable(v);
        var nether=h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        h.runAfterDelay(1,()->{
            var moved=(net.minecraft.world.entity.npc.Villager)v.changeDimension(nether,new net.minecraftforge.common.util.ITeleporter(){});
            h.assertTrue(moved!=null && !moved.isNoAi() && !Residents.active.containsKey(a.id.id()),"session crossed dimension");
            var restored=Residents.enable(moved);
            h.assertTrue(restored!=null && restored.clock.active()==a.clock.active() && restored.retired.isEmpty(),"transfer time");
            restored.disable();
            moved.discard();
            h.succeed();
        });
    }
    @GameTest(template="lab")
    public static void sleepingSenses(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        var a=Residents.enable(v);
        var l=h.getLevel();
        v.startSleeping(v.blockPosition());
        l.playSound(null,v.blockPosition().east(2),net.minecraft.sounds.SoundEvents.BELL_BLOCK,
                net.minecraft.sounds.SoundSource.BLOCKS,1,1);
        var now=WorldClock.of(l.getServer()).tick().value();
        a.perception.fast(a,now,5);
        h.assertTrue(a.perception.physical.asleep() && a.perception.critical.samples().isEmpty()
                && a.perception.critical.sightings().isEmpty() && !a.perception.sounds.isEmpty(),"sleep signals");
        v.stopSleeping();
        a.disable();
        h.succeed();
    }
}

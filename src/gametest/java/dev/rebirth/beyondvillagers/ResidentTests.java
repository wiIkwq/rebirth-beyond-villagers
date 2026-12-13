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
    @GameTest(template="lab")
    public static void session(GameTestHelper h) {
        var v=h.spawn(EntityType.VILLAGER,3,2,3);
        v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.FARMER));
        v.setVillagerXp(42);
        v.getInventory().setItem(0,new ItemStack(Items.APPLE,3));
        v.getOffers().add(new MerchantOffer(new ItemStack(Items.DIAMOND),new ItemStack(Items.BREAD),1,2,0));
        var old=v.saveWithoutId(new CompoundTag());
        var a=Residents.enable(v);
        h.assertTrue(a!=null && Residents.enable(v)==null,"duplicate");
        h.runAfterDelay(5,()->{
            h.assertTrue(a.ticking && v.getUUID().equals(a.id.id()),"inactive");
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
}

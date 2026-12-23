package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import net.minecraft.core.BlockPos;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class ButcherDeferredDropsGameTests {
    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/butcher_legacy_saved_drops")
    public static void butcher_recovers_a_saved_deferred_stack_once_without_the_old_quota(GameTestHelper h) {
        var level=h.getLevel();
        var post=h.absolutePos(new BlockPos(5,2,5));
        var worker=h.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER,new BlockPos(5,3,6));
        var station=EmploymentData.get(level).create(Profession.Sector.INDUSTRIAL,level,post);
        station.profession=Profession.BUTCHER;
        station.worker=worker.getUUID();
        var meat=new ItemStack(Items.MUTTON,8);
        br.com.kraftcity.persistence.ItemMetadata.update(meat, data -> data.putString("origin", "original loot"));
        var waiting=new ListTag();
        waiting.add(br.com.kraftcity.persistence.ItemStackNbt.write(meat));
        var entry=new CompoundTag();
        entry.store("worker", net.minecraft.core.UUIDUtil.CODEC,worker.getUUID());
        entry.putInt("collected",5);
        entry.put("deferred",waiting);
        var workers=new ListTag();
        workers.add(entry);
        var old=new CompoundTag();
        old.put("workers",workers);
        var restored=ButcherDeferredDrops.load(old);
        level.getDataStorage().set(ButcherDeferredDrops.TYPE,restored);
        if(!ButcherDeferredDrops.release(level,station,worker)||ButcherDeferredDrops.release(level,station,worker))
            throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Old deferred stack did not return exactly once"), 0);
        var drops=level.getEntitiesOfClass(ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(post)).inflate(3),
            item->station.id.equals(FarmerLogistics.harvestStation(item)));
        if(drops.size()!=1||!ItemStack.matches(drops.get(0).getItem(),meat)
                ||!restored.save(new CompoundTag()).getListOrEmpty("workers").isEmpty())
            throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Deferred count, original data or saved recovery state changed"), 0);
        h.succeed();
    }
}

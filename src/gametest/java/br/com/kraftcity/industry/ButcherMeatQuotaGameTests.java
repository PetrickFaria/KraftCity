package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.BakerShift;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("residenciasaldeoes")
@PrefixGameTestTemplate(false)
public final class ButcherMeatQuotaGameTests {
    public static final class FixedDrops {
        final Animal animal;
        final List<ItemStack> stacks;
        FixedDrops(Animal animal, List<ItemStack> stacks) {
            this.animal = animal;
            this.stacks = stacks;
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void replace(LivingDropsEvent event) {
            if (event.getEntity() != animal) return;
            event.getDrops().clear();
            for (var stack : stacks) {
                event.getDrops().add(new ItemEntity(animal.level, animal.getX(), animal.getY(), animal.getZ(), stack.copy()));
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(message);
    }

    private static boolean slaughter(ServerLevel level, EmploymentData.Station station,
            net.minecraft.world.entity.npc.Villager worker, Animal animal, ItemStack... loot) {
        var drops = new FixedDrops(animal, List.of(loot));
        MinecraftForge.EVENT_BUS.register(drops);
        try {
            return ButcherMeatQuota.slaughter(level, station, worker, animal);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(drops);
        }
    }

    private static int dropped(ServerLevel level, BlockPos post, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(post).inflate(6),
                entity -> entity.getItem().is(item)).stream().mapToInt(entity -> entity.getItem().getCount()).sum();
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "butcher_meat_quota")
    public static void butcher_counts_real_units_across_species_and_defers_excess(GameTestHelper helper) {
        var level = helper.getLevel();
        level.setDayTime(2000);
        BakerShift.observe(level);
        var worker = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 3, 5));
        worker.setNoAi(true);
        var post = helper.absolutePos(new BlockPos(5, 2, 5));
        var station = EmploymentData.get(level).create(Profession.Sector.INDUSTRIAL, level, post);
        station.profession = Profession.BUTCHER;
        station.worker = worker.getUUID();
        check(ButcherMeatQuota.today(level, worker.getUUID()) == 0, "No production before slaughter");
        var cow = helper.spawn(EntityType.COW, new BlockPos(6, 3, 5));
        var pig = helper.spawn(EntityType.PIG, new BlockPos(5, 3, 6));
        var chicken = helper.spawn(EntityType.CHICKEN, new BlockPos(4, 3, 5));
        var other = helper.spawn(EntityType.PIG, new BlockPos(5, 3, 4));
        var taggedChicken = new ItemStack(Items.CHICKEN, 3);
        taggedChicken.getOrCreateTag().putString("origin", "original roll");

        check(slaughter(level, station, worker, cow, new ItemStack(Items.BEEF, 3))
            && ButcherMeatQuota.today(level, worker.getUUID()) == 3 && dropped(level, post, Items.BEEF) == 3,
            "Three actual items must count as three units");
        check(slaughter(level, station, worker, pig, new ItemStack(Items.PORKCHOP, 1))
            && ButcherMeatQuota.today(level, worker.getUUID()) == 4, "Pork shares the same quota");
        check(slaughter(level, station, worker, chicken, taggedChicken, new ItemStack(Items.FEATHER, 2)),
            "One space left should permit a roll");
        check(ButcherMeatQuota.today(level, worker.getUUID()) == 5
                && dropped(level, post, Items.PORKCHOP) == 1
                && dropped(level, post, Items.CHICKEN) == 1 && dropped(level, post, Items.FEATHER) == 2,
            "Only meat above the daily quota is deferred");
        check(!slaughter(level, station, worker, other, new ItemStack(Items.PORKCHOP, 3))
                && other.isAlive() && !ButcherMeatQuota.releaseDeferred(level, station, worker),
            "Full quota blocks another slaughter and any deferred release today");

        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withSuppressedOutput();
        commands.performPrefixedCommand(source, "time set day");
        check(ButcherMeatQuota.today(level, worker.getUUID()) == 5, "Day-to-day command reset the quota");

        // Use the actual time command hook, including a transition with no intervening world tick.
        commands.performPrefixedCommand(source, "time set night");
        commands.performPrefixedCommand(source, "time set day");
        check(ButcherMeatQuota.today(level, worker.getUUID()) == 0, "A commanded dawn did not reset the quota");
        worker.setNoAi(false);
        check(ButcherMeatQuota.releaseDeferred(level, station, worker)
                && !ButcherMeatQuota.releaseDeferred(level, station, worker)
                && ButcherMeatQuota.today(level, worker.getUUID()) == 2 && dropped(level, post, Items.CHICKEN) == 3,
            "Deferred meat must be released exactly once and counted in the next day");
        check(level.getEntitiesOfClass(ItemEntity.class, new AABB(post).inflate(6),
            entity -> entity.getItem().is(Items.CHICKEN)).stream()
            .allMatch(entity -> entity.getItem().hasTag()
                && "original roll".equals(entity.getItem().getTag().getString("origin"))), "Original drop NBT was lost");

        level.setDayTime(22999);
        BakerShift.observe(level);
        helper.runAfterDelay(4, () -> {
            check(IndustrialWork.day(level) && ButcherMeatQuota.today(level, worker.getUUID()) == 0,
                "Natural dawn did not reset the count");
            station.active = false;
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "butcher_single_species_quota")
    public static void butcher_accepts_five_units_of_one_species_and_leaves_other_kills_alone(GameTestHelper helper) {
        var level = helper.getLevel();
        level.setDayTime(2000);
        var worker = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 3, 5));
        worker.setNoAi(true);
        var post = helper.absolutePos(new BlockPos(5, 2, 5));
        var station = EmploymentData.get(level).create(Profession.Sector.INDUSTRIAL, level, post);
        station.profession = Profession.BUTCHER;
        station.worker = worker.getUUID();
        int total = 0;
        for (int units : new int[]{1, 2, 2}) {
            var cow = helper.spawn(EntityType.COW, new BlockPos(6, 3, 5));
            total += units;
            check(slaughter(level, station, worker, cow, new ItemStack(Items.BEEF, units))
                && ButcherMeatQuota.today(level, worker.getUUID()) == total
                && dropped(level, post, Items.BEEF) == total, "Wrong beef count after a legal slaughter");
        }
        var unmanaged = helper.spawn(EntityType.COW, new BlockPos(4, 3, 5));
        var drops = new FixedDrops(unmanaged, List.of(new ItemStack(Items.BEEF, 2)));
        MinecraftForge.EVENT_BUS.register(drops);
        try {
            unmanaged.hurt(net.minecraft.world.damagesource.DamageSource.mobAttack(worker), unmanaged.getHealth());
        } finally {
            MinecraftForge.EVENT_BUS.unregister(drops);
        }
        check(dropped(level, post, Items.BEEF) == 7 && ButcherMeatQuota.today(level, worker.getUUID()) == 5,
            "An unrelated kill was changed by the professional quota");
        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withSuppressedOutput();
        commands.performPrefixedCommand(source, "time set night");
        commands.performPrefixedCommand(source, "time set day");
        var cow = helper.spawn(EntityType.COW, new BlockPos(6, 3, 5));
        var pig = helper.spawn(EntityType.PIG, new BlockPos(5, 3, 6));
        check(slaughter(level, station, worker, cow, new ItemStack(Items.BEEF, 2))
                && slaughter(level, station, worker, pig, new ItemStack(Items.PORKCHOP, 3))
                && dropped(level, post, Items.BEEF) == 9 && dropped(level, post, Items.PORKCHOP) == 3
                && ButcherMeatQuota.today(level, worker.getUUID()) == 5, "Two beef plus three pork must total five");
        station.active = false;
        helper.succeed();
    }
}

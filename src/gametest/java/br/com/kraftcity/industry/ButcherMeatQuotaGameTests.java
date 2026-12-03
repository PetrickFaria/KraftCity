package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.BakerShift;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentConfig;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import br.com.kraftcity.employment.Profession;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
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

    private record Fixture(ServerLevel level, EmploymentData.Station station, Villager worker, BlockPos post) {
        int today() { return ButcherMeatQuota.today(level, worker.getUUID()); }

        boolean collect() {
            FarmerLogistics.rescan(worker);
            return FarmerLogistics.collect(level, station, worker);
        }

        <T extends Animal> T animal(GameTestHelper helper, EntityType<T> type) {
            var entity = helper.spawn(type, new BlockPos(5, 3, 6));
            entity.setNoAi(true);
            entity.setPersistenceRequired();
            entity.setPos(worker.position().add(.35, 0, 0));
            return entity;
        }
    }

    private static Fixture fixture(GameTestHelper helper) {
        var level = helper.getLevel();
        level.setDayTime(2000);
        BakerShift.observe(level);
        var home = helper.absolutePos(new BlockPos(2, 2, 2));
        var post = helper.absolutePos(new BlockPos(5, 2, 5));
        level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        level.setBlockAndUpdate(post.south(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(post.south().east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(post, WorkModule.INDUSTRIAL.get().defaultBlockState());
        var worker = helper.spawn(EntityType.VILLAGER, new BlockPos(5, 3, 6));
        worker.setNoAi(true);
        worker.setAge(0);
        check("ok".equals(ResidenceData.get(level).link(level, home, worker)), "Butcher home");
        worker.setPos(Vec3.atBottomCenterOf(post.south().above()));
        var station = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        var employer = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(),"ButcherQuota"));
        employer.setPos(worker.position());
        station.setItem(31, new ItemStack(Items.EMERALD, EmploymentConfig.cost(Profession.Sector.INDUSTRIAL)));
        check("ok".equals(Employment.hire(employer, station, worker.getUUID(), Profession.BUTCHER)), "Butcher hire");
        return new Fixture(level, station, worker, post);
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "butcher_meat_quota")
    public static void butcher_counts_real_units_across_species_and_defers_excess(GameTestHelper helper) {
        var f = fixture(helper);
        var level = f.level;
        check(f.today() == 0, "Initial count");
        var cow = f.animal(helper, EntityType.COW);
        check(slaughter(level, f.station, f.worker, cow, new ItemStack(Items.BEEF, 3))
                && f.today() == 0 && dropped(level, f.post, Items.BEEF) == 3,
            "An uncollected drop already counted as production");
        check(f.collect() && f.today() == 3 && f.station.countItem(Items.BEEF) == 3, "Three units were not collected");
        var pig = f.animal(helper, EntityType.PIG);
        check(slaughter(level, f.station, f.worker, pig, new ItemStack(Items.PORKCHOP))
                && f.collect() && f.today() == 4, "Pork must share the quota");
        var chicken = f.animal(helper, EntityType.CHICKEN);
        var taggedChicken = new ItemStack(Items.CHICKEN, 3);
        taggedChicken.getOrCreateTag().putString("origin", "original roll");
        check(slaughter(level, f.station, f.worker, chicken, taggedChicken, new ItemStack(Items.FEATHER, 2)),
            "One available unit should permit the roll");
        check(f.today() == 4 && dropped(level, f.post, Items.CHICKEN) == 1
                && dropped(level, f.post, Items.FEATHER) == 2, "Excess operation changed the daily count or feathers");
        f.collect();
        if(f.today()<5)f.collect();
        check(f.today() == 5 && f.station.countItem(Items.CHICKEN) == 1, "Missing admitted chicken");
        var other = f.animal(helper, EntityType.PIG);
        check(!slaughter(level, f.station, f.worker, other, new ItemStack(Items.PORKCHOP, 3))
                && other.isAlive() && !ButcherMeatQuota.releaseDeferred(level, f.station, f.worker),
            "Full quota allowed another slaughter or deferred release");

        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withSuppressedOutput();
        commands.performPrefixedCommand(source, "time set day");
        check(f.today() == 5, "Day-to-day command reset the quota");
        commands.performPrefixedCommand(source, "time set night");
        commands.performPrefixedCommand(source, "time set day");
        check(f.today() == 0, "A commanded dawn did not reset the quota");
        f.worker.setNoAi(false);
        check(ButcherMeatQuota.releaseDeferred(level, f.station, f.worker)
                && !ButcherMeatQuota.releaseDeferred(level, f.station, f.worker)
                && f.today() == 0 && dropped(level, f.post, Items.CHICKEN) == 2,
            "Deferred meat must return exactly once and count only when collected");
        f.worker.setNoAi(true);

        helper.startSequence().thenWaitUntil(() -> {
            f.collect();
            check(f.today() == 2 && f.station.countItem(Items.CHICKEN) == 3, "Deferred chicken was not collected, day="
                + f.today() + ", stock=" + f.station.countItem(Items.CHICKEN) + ", ground=" + dropped(level, f.post, Items.CHICKEN));
        }).thenExecute(() -> {
            int slot = IndustrialWork.find(f.station, stack -> stack.is(Items.CHICKEN), 0, EmploymentData.COMMON);
            check("original roll".equals(f.station.getItem(slot).getOrCreateTag().getString("origin")), "Original drop NBT was lost");
            level.setDayTime(22999);
            BakerShift.observe(level);
        }).thenWaitUntil(() -> check(IndustrialWork.day(level) && f.today() == 0, "Natural dawn did not reset the count"))
            .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "butcher_single_species_quota")
    public static void butcher_accepts_five_units_of_one_species_and_leaves_other_kills_alone(GameTestHelper helper) {
        var f = fixture(helper);
        var level = f.level;
        int total = 0;
        for (int units : new int[]{1, 2, 2}) {
            var cow = f.animal(helper, EntityType.COW);
            total += units;
            check(slaughter(level, f.station, f.worker, cow, new ItemStack(Items.BEEF, units))
                    && f.collect() && f.today() == total && f.station.countItem(Items.BEEF) == total,
                "Wrong beef count after a legal slaughter and pickup");
        }
        var unmanaged = f.animal(helper, EntityType.COW);
        var drops = new FixedDrops(unmanaged, List.of(new ItemStack(Items.BEEF, 2)));
        MinecraftForge.EVENT_BUS.register(drops);
        try {
            unmanaged.hurt(net.minecraft.world.damagesource.DamageSource.mobAttack(f.worker), unmanaged.getHealth());
        } finally {
            MinecraftForge.EVENT_BUS.unregister(drops);
        }
        check(dropped(level, f.post, Items.BEEF) == 2 && f.today() == 5,
            "An unrelated kill was changed by the professional quota");
        level.getEntitiesOfClass(ItemEntity.class, new AABB(f.post).inflate(2), e -> e.getItem().is(Items.BEEF))
            .forEach(ItemEntity::discard);
        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withSuppressedOutput();
        commands.performPrefixedCommand(source, "time set night");
        commands.performPrefixedCommand(source, "time set day");
        var cow = f.animal(helper, EntityType.COW);
        var pig = f.animal(helper, EntityType.PIG);
        check(slaughter(level, f.station, f.worker, cow, new ItemStack(Items.BEEF, 2)) && f.collect()
                && slaughter(level, f.station, f.worker, pig, new ItemStack(Items.PORKCHOP, 3)) && f.collect()
                && f.station.countItem(Items.BEEF) == 7 && f.station.countItem(Items.PORKCHOP) == 3
                && f.today() == 5, "Two beef plus three pork must total five");
        helper.succeed();
    }
}

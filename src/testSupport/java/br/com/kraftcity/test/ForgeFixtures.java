package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.advancements.criterion.DataComponentMatchers;
import net.minecraft.advancements.criterion.ItemPredicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentExactPredicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.LockCode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

/** Common server fixtures used by the world and client regression suites. */
public final class ForgeFixtures {
    private static final GameProfile WORKER = new GameProfile(
            UUID.fromString("6b180d93-cf1e-4a57-91b9-050fd991890e"), "[KraftCity]");

    private ForgeFixtures() {}

    public static void setDayTime(ServerLevel level, long ticks) {
        level.setDayTime(ticks);
    }

    public static void useRainBiome(ServerLevel level, BlockPos min, BlockPos max) {
        var plains = level.registryAccess().lookupOrThrow(Registries.BIOME)
                .getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
        var fill = net.minecraft.server.commands.FillBiomeCommand.fill(level, min, max, plains);
        fill.right().ifPresent(error -> {
            throw new IllegalStateException("Could not prepare the fixture's rain biome", error);
        });
    }

    public static WorkerActor actor(ServerLevel level) {
        return WorkerActor.get(level, WORKER);
    }

    public static WorkerActor survivalPlayer(ServerLevel level, GameProfile profile) {
        var player = WorkerActor.get(level, profile);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    public static CompoundTag saveEntity(Entity entity) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    public static void loadEntity(Entity entity, CompoundTag saved) {
        entity.load(TagValueInput.create(ProblemReporter.DISCARDING, entity.registryAccess(), saved));
    }

    public static void loadBlockEntity(BlockEntity block, CompoundTag saved) {
        var registries = block.getLevel() == null
            ? net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().registryAccess()
            : block.getLevel().registryAccess();
        block.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
    }

    public static void requireContainerKey(BaseContainerBlockEntity block, String name) {
        var registries = block.getLevel().registryAccess();
        var components = DataComponentMatchers.Builder.components()
            .exact(DataComponentExactPredicate.expect(DataComponents.CUSTOM_NAME, Component.literal(name))).build();
        var lock = new LockCode(ItemPredicate.Builder.item().withComponents(components).build());
        var saved = block.saveWithoutMetadata(registries);
        saved.put(LockCode.TAG_LOCK, LockCode.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), lock).getOrThrow());
        loadBlockEntity(block, saved);
    }

    public static void removeContainerKey(BaseContainerBlockEntity block) {
        var saved = block.saveWithoutMetadata(block.getLevel().registryAccess());
        saved.remove(LockCode.TAG_LOCK);
        loadBlockEntity(block, saved);
    }

    public static UUID ownerId(TamableAnimal animal) {
        var owner = animal.getOwnerReference();
        return owner == null ? null : owner.getUUID();
    }

    public static InteractionResult useBlock(BlockState state, ServerLevel level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (!hit.getBlockPos().equals(pos)) throw new IllegalArgumentException("Block fixture hit the wrong position");
        var result = state.useItemOn(player.getItemInHand(hand), level, player, hand, hit);
        if (result == InteractionResult.TRY_WITH_EMPTY_HAND && hand == InteractionHand.MAIN_HAND) {
            return state.useWithoutItem(level, player, hit);
        }
        return result;
    }

    public static boolean rightClickBlock(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hit) {
        return net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new RightClickBlock(player, hand, pos, hit)).isCanceled();
    }

    public static CommandSourceStack withPermission(CommandSourceStack source, PermissionLevel level) {
        return source.withPermission(LevelBasedPermissionSet.forLevel(level));
    }

    public static int runCommand(CommandSourceStack source, String command) {
        int[] result = {0};
        var observed = source.withCallback((success, value) -> result[0] = success ? value : 0);
        source.getServer().getCommands().performPrefixedCommand(observed, command);
        return result[0];
    }

    public static Holder<Enchantment> enchantment(ServerLevel level, ResourceKey<Enchantment> key) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }

    public static void storeBee(BeehiveBlockEntity hive, Bee bee, boolean nectar, int ticks) {
        if (hive.isFull()) throw new IllegalStateException("Beehive fixture is full");
        var occupant = BeehiveBlockEntity.Occupant.of(bee);
        var saved = occupant.entityData().copyTagWithoutId();
        saved.putBoolean("HasNectar", nectar);
        var entity = net.minecraft.world.item.component.TypedEntityData.<net.minecraft.world.entity.EntityType<?>>of(
            occupant.entityData().type(), saved);
        hive.storeBee(new BeehiveBlockEntity.Occupant(entity, ticks, nectar ? 2400 : 600));
        bee.discard();
        hive.setChanged();
    }

    public static net.minecraft.world.item.ItemStack recipeResult(net.minecraft.world.item.crafting.RecipeHolder<?> recipe) {
        return recipe.value().display().stream().findFirst()
            .map(display -> display.result().resolveForFirstStack(net.minecraft.util.context.ContextMap.EMPTY))
            .orElse(net.minecraft.world.item.ItemStack.EMPTY);
    }
    public static net.minecraft.world.level.block.Block bed(net.minecraft.world.item.DyeColor color) {
        return coloredBlock(color, "_bed");
    }

    public static net.minecraft.world.level.block.Block wool(net.minecraft.world.item.DyeColor color) {
        return coloredBlock(color, "_wool");
    }

    public static net.minecraft.world.level.block.Block concrete(net.minecraft.world.item.DyeColor color) {
        return coloredBlock(color, "_concrete");
    }

    private static net.minecraft.world.level.block.Block coloredBlock(net.minecraft.world.item.DyeColor color, String suffix) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
                net.minecraft.resources.Identifier.withDefaultNamespace(color.getName() + suffix)).orElseThrow();
    }

    public static <T extends net.neoforged.bus.api.Event> java.util.function.Consumer<T>
    observe(Class<T> type, java.util.function.Consumer<T> listener) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(type, listener);
        return listener;
    }

    public static <T extends net.neoforged.bus.api.Event & net.neoforged.bus.api.ICancellableEvent>
    java.util.function.Consumer<T> veto(Class<T> type, java.util.function.Predicate<T> predicate) {
        return observe(type, event -> { if (predicate.test(event)) event.setCanceled(true); });
    }

    public static <T extends net.neoforged.bus.api.Event & net.neoforged.bus.api.ICancellableEvent>
    java.util.function.Consumer<T> veto(Class<T> type, net.neoforged.bus.api.EventPriority priority,
                                       java.util.function.Predicate<T> predicate) {
        java.util.function.Consumer<T> listener = event -> { if (predicate.test(event)) event.setCanceled(true); };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(priority, type, listener);
        return listener;
    }

    public static void onCleanup(net.minecraft.gametest.framework.GameTestHelper helper,
                                 java.util.function.Consumer<Boolean> cleanup) {
        try {
            var field = net.minecraft.gametest.framework.GameTestHelper.class.getDeclaredField("testInfo");
            field.setAccessible(true);
            var test = (net.minecraft.gametest.framework.GameTestInfo) field.get(helper);
            test.addListener(new net.minecraft.gametest.framework.GameTestListener() {
                @Override public void testStructureLoaded(net.minecraft.gametest.framework.GameTestInfo info) {}
                @Override public void testAddedForRerun(net.minecraft.gametest.framework.GameTestInfo previous,
                        net.minecraft.gametest.framework.GameTestInfo next, net.minecraft.gametest.framework.GameTestRunner runner) {}
                @Override public void testPassed(net.minecraft.gametest.framework.GameTestInfo info, net.minecraft.gametest.framework.GameTestRunner runner) { cleanup.accept(true); }
                @Override public void testFailed(net.minecraft.gametest.framework.GameTestInfo info, net.minecraft.gametest.framework.GameTestRunner runner) { cleanup.accept(false); }
            });
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not register fixture cleanup", error);
        }
    }
}

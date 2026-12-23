package br.com.kraftcity.test;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Keeps fixtures which observe autonomous AI away from the active posts and entities of other batches. */
public final class IsolatedGameTestArea {
    private final ServerLevel level;
    private final List<ChunkPos> forced = new ArrayList<>();
    private final Set<ChunkPos> required = new LinkedHashSet<>();
    public final BlockPos offset;

    public IsolatedGameTestArea(GameTestHelper helper, BlockPos offset) {
        this.level = helper.getLevel();
        this.offset = offset;
        var center = ChunkPos.containing(helper.absolutePos(new BlockPos(8, 0, 8)).offset(offset));
        for (int x = center.x() - 1; x <= center.x() + 1; x++) {
            for (int z = center.z() - 1; z <= center.z() + 1; z++) {
                force(new ChunkPos(x, z));
            }
        }
    }

    public void include(BlockPos position) {
        force(ChunkPos.containing(position));
    }

    public void include(BlockPos first, BlockPos last) {
        var start = ChunkPos.containing(first);
        var end = ChunkPos.containing(last);
        for (int x = Math.min(start.x(), end.x()); x <= Math.max(start.x(), end.x()); x++) {
            for (int z = Math.min(start.z(), end.z()); z <= Math.max(start.z(), end.z()); z++) {
                force(new ChunkPos(x, z));
            }
        }
    }

    private void force(ChunkPos chunk) {
        if (!required.add(chunk)) return;
        if (level.setChunkForced(chunk.x(), chunk.z(), true)) forced.add(chunk);
    }

    public void whenReady(GameTestHelper helper, Runnable test) {
        // Vanilla's GameTest ticker advances faster than chunk generation. Complete the
        // native generation stage before the fixture spends any of its behavior ticks.
        var chunks = level.getChunkSource();
        var ready = CompletableFuture.allOf(required.stream()
                .map(chunk -> chunks.addTicketAndLoadWithRadius(net.minecraft.server.level.TicketType.FORCED, chunk, 2))
                .toArray(CompletableFuture[]::new))
            .orTimeout(20, TimeUnit.SECONDS);
        level.getServer().managedBlock(ready::isDone);
        helper.assertTrue(!ready.isCompletedExceptionally(), "Could not generate isolated test chunks");
        helper.startSequence().thenWaitUntil(() -> {
            for (var chunk : required) {
                boolean entityTicking = level.isPositionEntityTicking(chunk.getWorldPosition());
                boolean entitiesLoaded = level.areEntitiesLoaded(chunk.pack());
                if (!entityTicking || !entitiesLoaded) {
                    helper.assertTrue(false, "Waiting for isolated chunk " + chunk + " to load its entities. "
                        + "Entity ticking=" + entityTicking + ", entities loaded=" + entitiesLoaded
                        + ", forced=" + level.getForceLoadedChunks().contains(chunk.pack()));
                }
            }
        }).thenExecute(test);
    }

    public void release() {
        for (var chunk : forced) level.setChunkForced(chunk.x(), chunk.z(), false);
    }

    public static Villager spawnVillager(GameTestHelper helper, BlockPos local, BlockPos offset) {
        if (offset.equals(BlockPos.ZERO)) return helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, local);
        var level = helper.getLevel();
        var worker = net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (worker == null) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Could not create the isolated worker"), 0);
        worker.setPersistenceRequired();
        worker.setPos(Vec3.atBottomCenterOf(helper.absolutePos(local).offset(offset)));
        if (!level.addFreshEntity(worker)) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Could not register the isolated worker"), 0);
        return worker;
    }
}

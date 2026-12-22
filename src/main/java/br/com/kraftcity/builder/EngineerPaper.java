package br.com.kraftcity.builder;

import br.com.kraftcity.builder.EngineerSelection.Bounds;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class EngineerPaper {
    private static final String FIRST = "KCEngineerA";
    private static final String SECOND = "KCEngineerB";
    private static final String DIMENSION = "KCEngineerDim";
    private static final String DISTANCE = "KCEngineerDistance";
    private static final Map<ServerPlayer, CompoundTag> SELECTIONS = new WeakHashMap<>();
    private record Confirmation(UUID token, ResourceKey<Level> dimension, Bounds bounds) {}
    private static final Map<ServerPlayer, Confirmation> CONFIRMATIONS = new WeakHashMap<>();

    private static boolean holding(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.getMainHandItem().is(BuilderModule.ENGINEER.get());
    }

    private static CompoundTag selection(ServerPlayer player) {
        // The selection is an editing session. Discard any corners left by older versions.
        var legacy = player.getPersistentData();
        resetCorners(legacy);
        legacy.remove(DIMENSION);
        var data = SELECTIONS.computeIfAbsent(player, ignored -> new CompoundTag());
        String dimension = player.level().dimension().identifier().toString();
        if (!dimension.equals(data.getStringOr(DIMENSION, ""))) {
            cancel(player);
            resetCorners(data);
            data.putString(DIMENSION, dimension);
        }
        return data;
    }

    private static void resetCorners(CompoundTag data) {
        data.remove(FIRST);
        data.remove(SECOND);
        data.remove(DISTANCE);
    }

    private static int distance(CompoundTag data) {
        return data.contains(DISTANCE) ? EngineerSelection.distance(data.getIntOr(DISTANCE, 0)) : EngineerSelection.DEFAULT_DISTANCE;
    }

    private static Bounds bounds(CompoundTag data) {
        if (!data.contains(FIRST) || !data.contains(SECOND)) return null;
        return EngineerSelection.between(BlockPos.of(data.getLongOr(FIRST, 0L)), BlockPos.of(data.getLongOr(SECOND, 0L)));
    }

    static void use(ServerPlayer player, BlockPos clicked) {
        if (!holding(player)) return;
        var data = selection(player);
        if (player.isShiftKeyDown()) {
            cancel(player);
            resetCorners(data);
            sync(player, data, 0, "");
            return;
        }
        var bounds = bounds(data);
        if (bounds != null) {
            String error = validate(player, bounds);
            if (!error.isEmpty()) {
                sync(player, data, 0, error);
                return;
            }
            cancel(player);
            var confirmation = new Confirmation(UUID.randomUUID(), player.level().dimension(), bounds);
            CONFIRMATIONS.put(player, confirmation);
            var tag = packet("engineer_name", confirmation.token());
            tag.putString("dimension", player.level().dimension().identifier().toString());
            tag.putLong("size", bounds.size().asLong());
            tag.putLong("volume", bounds.volume());
            BuilderNetwork.message(player, tag);
            return;
        }
        var corner = clicked == null ? pointAtCursor(player, distance(data)) : clicked;
        var first = data.contains(FIRST) ? BlockPos.of(data.getLongOr(FIRST, 0L)) : corner;
        String error = validate(player, EngineerSelection.between(first, corner));
        if (error.isEmpty() && !BuilderPlanning.mayInspect(player.level(), player, corner, BuilderPlanning.Access.CAPTURE))
            error = "Sem permissão para selecionar este ponto.";
        if (error.isEmpty()) data.putLong(data.contains(FIRST) ? SECOND : FIRST, corner.asLong());
        sync(player, data, 0, error);
    }

    static BlockPos pointAtCursor(ServerPlayer player, int distance) {
        var hit = player.pick(player.blockInteractionRange(), 1, false);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) return block.getBlockPos();
        return EngineerSelection.inAir(player.getEyePosition(), player.getViewVector(1), distance);
    }

    static String validate(ServerPlayer player, Bounds bounds) {
        var level = player.level();
        String error = EngineerSelection.geometryError(level, bounds, player.position());
        if (!error.isEmpty()) return error;
        if (!player.mayBuild() || !level.mayInteract(player, bounds.min()) || !level.mayInteract(player, bounds.max()))
            return "Sem permissão para capturar esta região.";
        for (int x = bounds.min().getX() >> 4; x <= bounds.max().getX() >> 4; x++)
            for (int z = bounds.min().getZ() >> 4; z <= bounds.max().getZ() >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return "A seleção contém chunks descarregados.";
        return "";
    }

    static void command(ServerPlayer player, int op, String value) {
        if (op == BuilderNetwork.ENGINEER_CANCEL || op == BuilderNetwork.ENGINEER_BACK) {
            var confirmation = CONFIRMATIONS.get(player);
            if (confirmation == null || !confirmation.token().toString().equals(value)) return;
            cancel(player);
            var data = selection(player);
            if (op == BuilderNetwork.ENGINEER_CANCEL) resetCorners(data);
            sync(player, data, 0, "");
            return;
        }
        if (!holding(player)) return;
        var data = selection(player);
        if (op == BuilderNetwork.ENGINEER_USE) use(player, null);
        if (op == BuilderNetwork.ENGINEER_SYNC) sync(player, data, 0, "");
        if (op == BuilderNetwork.ENGINEER_SCROLL) scroll(player, data, value);
        if (op == BuilderNetwork.ENGINEER_SAVE) save(player, value);
    }

    private static void scroll(ServerPlayer player, CompoundTag data, String request) {
        var parts = request.split(",", -1);
        if (parts.length != 3) return;
        int sequence, face, steps;
        try {
            sequence = Integer.parseInt(parts[0]);
            face = Integer.parseInt(parts[1]);
            steps = Integer.parseInt(parts[2]);
        } catch (NumberFormatException ignored) {
            return;
        }
        if (sequence <= 0 || steps < -8 || steps > 8 || steps == 0 || face < -1 || face >= Direction.values().length) return;
        if (CONFIRMATIONS.containsKey(player)) {
            sync(player, data, sequence, "");
            return;
        }
        var bounds = bounds(data);
        if (bounds == null && face == -1) {
            data.putInt(DISTANCE, EngineerSelection.distance(distance(data) + steps));
            sync(player, data, sequence, "");
            return;
        }
        String error = "";
        if (bounds != null && face >= 0) {
            // The direction is an edit intent. The server supplies both corners
            // and applies only bounded, validated one-block changes.
            for (int i = 0; i < Math.abs(steps); i++) {
                var next = bounds.moveFace(Direction.values()[face], Integer.signum(steps));
                error = validate(player, next);
                if (!error.isEmpty()) break;
                bounds = next;
            }
            data.putLong(FIRST, bounds.min().asLong());
            data.putLong(SECOND, bounds.max().asLong());
        }
        sync(player, data, sequence, error);
    }

    private static void save(ServerPlayer player, String request) {
        var confirmation = CONFIRMATIONS.get(player);
        int separator = request.indexOf('|');
        if (confirmation == null || separator < 0
                || !confirmation.token().toString().equals(request.substring(0, separator))) return;
        if (!validCapture(player, confirmation.token())) return;
        String name = request.substring(separator + 1).strip();
        if (!BlueprintLibrary.validCaptureName(name)) {
            result(player, confirmation.token(), "Use de 1 a 80 caracteres, sem separadores de caminho ou controles.", false);
            return;
        }
        String error = BlueprintLibrary.capture(player, confirmation.bounds(), name, confirmation.token());
        if (!error.isEmpty()) result(player, confirmation.token(), error, false);
    }

    static boolean validCapture(ServerPlayer player, UUID token) {
        var active = CONFIRMATIONS.get(player);
        return holding(player) && active != null && active.token().equals(token)
            && active.dimension().equals(player.level().dimension());
    }

    static void complete(ServerPlayer player, UUID token, Blueprint blueprint) {
        CONFIRMATIONS.remove(player);
        var data = selection(player);
        resetCorners(data);
        sync(player, data, 0, "");
        BuilderNetwork.notice(player, "Esquema salvo na biblioteca: " + blueprint.name + " (" + blueprint.cells.size() + " blocos).");
        BuilderNetwork.notice(player, "NBT salvo em config/kraftcity/schematics/kc-" + blueprint.id + ".nbt");
        result(player, token, "", true);
    }

    static void result(ServerPlayer player, UUID token, String error, boolean saved) {
        var tag = packet("engineer_result", token);
        tag.putString("error", error);
        tag.putBoolean("saved", saved);
        BuilderNetwork.message(player, tag);
    }

    private static CompoundTag packet(String type, UUID token) {
        var tag = new CompoundTag();
        tag.putString("type", type);
        tag.store("token", net.minecraft.core.UUIDUtil.CODEC, token);
        return tag;
    }

    private static void sync(ServerPlayer player, CompoundTag data, int acknowledged, String error) {
        var tag = new CompoundTag();
        tag.putString("type", "engineer_selection");
        tag.putString("dimension", data.getStringOr(DIMENSION, ""));
        tag.putInt("distance", distance(data));
        tag.putInt("ack", acknowledged);
        tag.putString("error", error);
        if (data.contains(FIRST)) tag.putLong("a", data.getLongOr(FIRST, 0L));
        if (data.contains(SECOND)) tag.putLong("b", data.getLongOr(SECOND, 0L));
        BuilderNetwork.message(player, tag);
    }

    static void cancel(ServerPlayer player) {
        CONFIRMATIONS.remove(player);
        BlueprintLibrary.cancel(player.getUUID());
    }

    static void endSession(ServerPlayer player) {
        cancel(player);
        SELECTIONS.remove(player);
    }

    static void stop() {
        CONFIRMATIONS.clear();
        SELECTIONS.clear();
    }

    private EngineerPaper() {}
}

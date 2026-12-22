package br.com.kraftcity.logistics;

import br.com.kraftcity.persistence.KraftBlockMetadata;
import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.industry.IndustrialWork;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.phys.AABB;

public final class DiscardBinding {
    private static final String TARGET = "discard_binding_pos";
    private static final String ID = "discard_binding_id";
    private static final String SOURCE_TARGET = "collector_source_pos";
    private static final String SOURCE_ID = "collector_source_id";
    private static final String MANUAL_ONLY = "discard_manual_only";
    private static final String TILE_ID = "KraftCityDiscardIdentity";

    public static void begin(ServerPlayer player, EmploymentData.Station station) {
        begin(player, station, false);
    }

    public static void beginSource(ServerPlayer player, EmploymentData.Station station) {
        begin(player, station, true);
    }

    private static void begin(ServerPlayer player, EmploymentData.Station station, boolean source) {
        var level = player.level();
        if (!valid(level, station) || source && station.profession != Profession.COLLECTOR
                || !level.mayInteract(player, station.pos) || !realPlayer(player)) {
            ChestSelection.message(player, "Você não tem acesso para vincular um recipiente a este trabalhador.");
            return;
        }
        var id = station.id;
        long epoch = Employment.epoch(station);
        ChestSelection.begin(player, (actor, pos) -> select(actor, id, epoch, source, pos));
    }

    private static void select(ServerPlayer player, UUID id, long epoch, boolean source, BlockPos pos) {
        var level = player.level();
        var station = EmploymentData.get(level).station(id);
        if (!realPlayer(player) || !valid(level, station) || !level.mayInteract(player, station.pos)
                || Employment.epoch(station) != epoch || source && station.profession != Profession.COLLECTOR) {
            ChestSelection.message(player, "Seleção encerrada. Abra o posto para tentar novamente.");
            return;
        }
        if (!inRange(level,station,pos,source)) {
            ChestSelection.message(player, source ? "O baú de coleta deve estar dentro da área do Coletor."
                : "O recipiente deve estar a até cinco blocos da área de trabalho.");
            return;
        }
        if (!level.mayInteract(player, pos) || !DiscardChests.canOpen(level, pos, player)) {
            ChestSelection.message(player, "Você não tem acesso a este recipiente.");
            return;
        }
        var tile = level.getBlockEntity(pos);
        if (station.sector==Profession.Sector.COMMERCIAL && (tile instanceof EnderChestBlockEntity || ArcaneDiscard.isEnder(tile))) {
            ChestSelection.message(player, "Vincule um recipiente de descarte com inventário local.");
            return;
        }
        if (tile instanceof EnderChestBlockEntity chest && tile.getBlockState().is(Blocks.ENDER_CHEST)) {
            if (!EnderDiscard.authorize(chest, player)) {
                ChestSelection.message(player, "Este Baú do Ender pertence a outro jogador.");
                return;
            }
        } else if (ArcaneDiscard.isEnder(tile)) {
            if (!ArcaneDiscard.authorize(tile, player, station, source)) {
                ChestSelection.message(player, "Baú Arcano (Fim) bloqueado ou versão/canal incompatível.");
                return;
            }
        } else if (!supports(level, station, pos)) {
            ChestSelection.message(player, "O recipiente está bloqueado ou não oferece um inventário de automação acessível.");
            return;
        }
        if (!ArcaneDiscard.isEnder(tile)) ArcaneDiscard.clear(station, source);
        var data = KraftBlockMetadata.get(tile);
        if (!data.read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
            data.store(TILE_ID, net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
            tile.setChanged();
        }
        station.industry.putLong(source ? SOURCE_TARGET : TARGET, pos.asLong());
        station.industry.store(source ? SOURCE_ID : ID, net.minecraft.core.UUIDUtil.CODEC, data.read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        station.setChanged();
        ChestSelection.message(player, source ? "Baú de Coleta vinculado." : station.profession==Profession.COLLECTOR
            ? "Baú de Depósito vinculado." : "Baú de Descarte vinculado.");
    }

    private static boolean supports(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        if (DiscardChests.at(level, pos)!=null) return true;
        var tile = DiscardChests.capability(level, pos);
        if (!(tile instanceof WorkerDiscardAccess)) return tile!=null;
        if (station.worker==null || !(level.getEntity(station.worker) instanceof Villager worker)) return false;
        for (var face : Direction.values()) if (DiscardChests.handler(tile, worker, face)!=null) return true;
        return false;
    }

    public static boolean supportsManualBinding(Profession profession){
        return profession!=null&&(profession.sector==Profession.Sector.INDUSTRIAL
            ||profession.sector==Profession.Sector.COMMERCIAL||profession==Profession.BUILDER||profession==Profession.SOLDIER);
    }

    private static boolean valid(ServerLevel level, EmploymentData.Station station) {
        return station!=null && supportsManualBinding(station.profession) && station.at(level, station.pos)
            && level.hasChunkAt(station.pos) && level.getBlockEntity(station.pos) instanceof WorkBlockEntity post
            && station.id.equals(post.identity());
    }

    private static boolean realPlayer(ServerPlayer player) {
        return player.mayBuild() && !player.isSpectator() && !(player instanceof WorkerActor)
            && player.level().getServer().getPlayerList().getPlayer(player.getUUID())==player;
    }

    public static boolean inRange(ServerLevel level,EmploymentData.Station station,BlockPos pos){
        if(station.profession==Profession.SOLDIER)
            return Math.abs(pos.getX()-station.pos.getX())<=5&&Math.abs(pos.getY()-station.pos.getY())<=5
                &&Math.abs(pos.getZ()-station.pos.getZ())<=5;
        return DiscardChests.inRange(IndustrialWork.area(level,station),pos);
    }

    public static BlockPos boundPosition(ServerLevel level,EmploymentData.Station station){
        return linked(level,station)?BlockPos.of(station.industry.getLongOr(TARGET, 0L)):null;
    }

    static BlockPos peekBoundPosition(ServerLevel level,EmploymentData.Station station){
        return linked(level,station,false,false)?BlockPos.of(station.industry.getLongOr(TARGET, 0L)):null;
    }

    static BlockPos recordedPosition(EmploymentData.Station station){
        return station.industry.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&br.com.kraftcity.persistence.NbtTypes.contains(station.industry, TARGET, net.minecraft.nbt.Tag.TAG_LONG)
                ?BlockPos.of(station.industry.getLongOr(TARGET, 0L)):null;
    }

    private static boolean inRange(ServerLevel level, EmploymentData.Station station, BlockPos pos, boolean source) {
        return source ? IndustrialWork.area(level,station).contains(net.minecraft.world.phys.Vec3.atCenterOf(pos))
            : inRange(level,station,pos);
    }

    public static BlockPos sourcePosition(ServerLevel level, EmploymentData.Station station) {
        return sourceLinked(level,station) ? BlockPos.of(station.industry.getLongOr(SOURCE_TARGET, 0L)) : null;
    }

    public static boolean sourceLinked(ServerLevel level, EmploymentData.Station station) {
        return station.profession==Profession.COLLECTOR && linked(level,station,true);
    }

    public static boolean linked(ServerLevel level, EmploymentData.Station station) {
        return linked(level,station,false);
    }

    private static boolean linked(ServerLevel level, EmploymentData.Station station, boolean source) {
        return linked(level,station,source,true);
    }

    private static boolean linked(ServerLevel level,EmploymentData.Station station,boolean source,boolean clearInvalid){
        String identifier=source?SOURCE_ID:ID;
        if (!station.industry.read(identifier, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return false;
        var pos = BlockPos.of(station.industry.getLongOr(source?SOURCE_TARGET:TARGET, 0L));
        if (!inRange(level,station,pos,source)) {
            if(clearInvalid)clear(station,source);
            return false;
        }
        if (level.hasChunkAt(pos)) {
            var tile = level.getBlockEntity(pos);
            if (tile==null || !KraftBlockMetadata.get(tile).read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                || !station.industry.read(identifier, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(KraftBlockMetadata.get(tile).read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                || ArcaneDiscard.isEnder(tile) && !ArcaneDiscard.channelMatches(tile, station,source)) {
                if(clearInvalid)clear(station,source);
                return false;
            }
        }
        return true;
    }

    public static UUID bindingIdentity(EmploymentData.Station station) {
        return station.industry.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent() ? station.industry.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
    }

    static boolean targets(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        return linked(level, station) && station.industry.getLongOr(TARGET, 0L)==pos.asLong();
    }

    static boolean permitsEnder(ServerLevel level, EmploymentData.Station station, EnderChestBlockEntity chest) {
        if (!KraftBlockMetadata.get(chest).read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return true; // Previously authorized legacy endpoints.
        return targets(level, station, chest.getBlockPos());
    }

    public static void unlink(ServerPlayer player, EmploymentData.Station station) {
        unlink(player,station,false);
    }

    public static void unlinkSource(ServerPlayer player, EmploymentData.Station station) {
        unlink(player,station,true);
    }

    private static void unlink(ServerPlayer player, EmploymentData.Station station, boolean source) {
        if (!valid(player.level(), station) || !realPlayer(player)
            || source && station.profession!=Profession.COLLECTOR
            || !player.level().mayInteract(player, station.pos) || !linked(player.level(), station,source)) return;
        clear(station,source);
        ChestSelection.cancel(player);
        ChestSelection.message(player,source?"Baú de Coleta desvinculado.":station.profession==Profession.COLLECTOR
            ?"Baú de Depósito desvinculado.":"Baú de Descarte desvinculado.");
    }

    private static void clear(EmploymentData.Station station, boolean source) {
        if(!source)station.industry.putBoolean(MANUAL_ONLY, true);
        station.industry.remove(source?SOURCE_TARGET:TARGET);
        station.industry.remove(source?SOURCE_ID:ID);
        ArcaneDiscard.clear(station,source);
        station.setChanged();
    }

    public static List<BlockPos> destinations(ServerLevel level, EmploymentData.Station station, AABB area) {
        if (linked(level, station)) {
            var target = BlockPos.of(station.industry.getLongOr(TARGET, 0L));
            return level.hasChunkAt(target) ? List.of(target) : List.of();
        }
        return allowsAutomaticDestination(station) ? DiscardChests.destinations(level, station, area) : List.of();
    }

    private static boolean allowsAutomaticDestination(EmploymentData.Station station) {
        return !br.com.kraftcity.industry.IndustrialWork.eveningOnly(station.profession)
            && !station.industry.getBooleanOr(MANUAL_ONLY, false) && station.profession != Profession.LUMBERJACK
            && station.profession != Profession.COLLECTOR && station.sector != Profession.Sector.COMMERCIAL
            && station.profession != Profession.SOLDIER && station.profession != Profession.BUILDER;
    }

    static boolean permitsDestination(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        var target = boundPosition(level, station);
        return target != null ? target.equals(pos) : allowsAutomaticDestination(station);
    }

    private DiscardBinding() {}
}

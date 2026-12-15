package br.com.kraftcity.logistics;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.industry.IndustrialWork;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class DiscardBinding {
    private static final String TARGET = "discard_binding_pos";
    private static final String ID = "discard_binding_id";
    private static final String SOURCE_TARGET = "collector_source_pos";
    private static final String SOURCE_ID = "collector_source_id";
    private static final String MANUAL_ONLY = "discard_manual_only";
    private static final String TILE_ID = "KraftCityDiscardIdentity";
    private record Selection(ServerLevel level, UUID station, long expires, long epoch, boolean source) {}
    private static final Map<ServerPlayer, Selection> SELECTIONS = new WeakHashMap<>();

    public static void begin(ServerPlayer player, EmploymentData.Station station) {
        begin(player, station, false);
    }

    public static void beginSource(ServerPlayer player, EmploymentData.Station station) {
        begin(player, station, true);
    }

    private static void begin(ServerPlayer player, EmploymentData.Station station, boolean source) {
        var level = player.getLevel();
        if (!valid(level, station) || source && station.profession != Profession.COLLECTOR
                || !level.mayInteract(player, station.pos) || !realPlayer(player)) {
            message(player, "Você não tem acesso para vincular um recipiente a este trabalhador.");
            return;
        }
        if (linked(level, station, source)) {
            message(player, "Desvincule o recipiente atual antes de escolher outro.");
            return;
        }
        SELECTIONS.put(player, new Selection(level, station.id, level.getGameTime()+600, Employment.epoch(station), source));
        player.closeContainer();
        message(player, "Clique com o botão direito no recipiente em até 30 segundos. Agache e clique no posto para cancelar.");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void select(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand()!=InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return;
        var selection = SELECTIONS.get(player);
        if (selection==null) return;
        var level = player.getLevel();
        var station = EmploymentData.get(level).station(selection.station);
        boolean source = selection.source;
        if (!realPlayer(player) || selection.level!=level || selection.expires<level.getGameTime() || !valid(level, station)
            || !level.mayInteract(player, station.pos) || Employment.epoch(station)!=selection.epoch
            || source && station.profession != Profession.COLLECTOR || linked(level,station,source)) {
            SELECTIONS.remove(player);
            message(player, "Seleção encerrada. Abra o posto para tentar novamente.");
            return;
        }
        if (event.isCanceled() || event.getUseBlock()==Event.Result.DENY || event.getUseItem()==Event.Result.DENY) {
            message(player, "O acesso ao recipiente foi bloqueado.");
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        var pos = event.getPos();
        if (player.isShiftKeyDown() && pos.equals(station.pos)) {
            SELECTIONS.remove(player);
            message(player, "Seleção cancelada.");
            return;
        }
        if (!inRange(level,station,pos,source)) {
            message(player, source ? "O baú de coleta deve estar dentro da área do Coletor."
                : "O recipiente deve estar a até cinco blocos da área de trabalho.");
            return;
        }
        if (!level.mayInteract(player, pos) || !DiscardChests.canOpen(level, pos, player)) {
            message(player, "Você não tem acesso a este recipiente.");
            return;
        }
        var tile = level.getBlockEntity(pos);
        if (station.sector==Profession.Sector.COMMERCIAL && (tile instanceof EnderChestBlockEntity || ArcaneDiscard.isEnder(tile))) {
            message(player, "Vincule um recipiente de descarte com inventário local.");
            return;
        }
        if (tile instanceof EnderChestBlockEntity chest && tile.getBlockState().is(Blocks.ENDER_CHEST)) {
            if (!EnderDiscard.authorize(chest, player)) {
                message(player, "Este Baú do Ender pertence a outro jogador.");
                return;
            }
        } else if (ArcaneDiscard.isEnder(tile)) {
            if (!ArcaneDiscard.authorize(tile, player, station, source)) {
                message(player, "Baú Arcano (Fim) bloqueado ou versão/canal incompatível.");
                return;
            }
        } else if (!supports(level, station, pos)) {
            message(player, "O recipiente está bloqueado ou não oferece um inventário de automação acessível.");
            return;
        }
        var data = tile.getPersistentData();
        if (!data.hasUUID(TILE_ID)) {
            data.putUUID(TILE_ID, UUID.randomUUID());
            tile.setChanged();
        }
        station.industry.putLong(source ? SOURCE_TARGET : TARGET, pos.asLong());
        station.industry.putUUID(source ? SOURCE_ID : ID, data.getUUID(TILE_ID));
        station.setChanged();
        SELECTIONS.remove(player);
        message(player, source ? "Baú de Coleta vinculado." : station.profession==Profession.COLLECTOR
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
        return player.mayBuild() && !player.isSpectator() && !(player instanceof FakePlayer)
            && player.server.getPlayerList().getPlayer(player.getUUID())==player;
    }

    public static boolean inRange(ServerLevel level,EmploymentData.Station station,BlockPos pos){
        if(station.profession==Profession.SOLDIER)
            return Math.abs(pos.getX()-station.pos.getX())<=5&&Math.abs(pos.getY()-station.pos.getY())<=5
                &&Math.abs(pos.getZ()-station.pos.getZ())<=5;
        return DiscardChests.inRange(IndustrialWork.area(level,station),pos);
    }

    public static BlockPos boundPosition(ServerLevel level,EmploymentData.Station station){
        return linked(level,station)?BlockPos.of(station.industry.getLong(TARGET)):null;
    }

    static BlockPos peekBoundPosition(ServerLevel level,EmploymentData.Station station){
        return linked(level,station,false,false)?BlockPos.of(station.industry.getLong(TARGET)):null;
    }

    static BlockPos recordedPosition(EmploymentData.Station station){
        return station.industry.hasUUID(ID)&&station.industry.contains(TARGET,net.minecraft.nbt.Tag.TAG_LONG)
                ?BlockPos.of(station.industry.getLong(TARGET)):null;
    }

    private static boolean inRange(ServerLevel level, EmploymentData.Station station, BlockPos pos, boolean source) {
        return source ? IndustrialWork.area(level,station).contains(net.minecraft.world.phys.Vec3.atCenterOf(pos))
            : inRange(level,station,pos);
    }

    public static BlockPos sourcePosition(ServerLevel level, EmploymentData.Station station) {
        return sourceLinked(level,station) ? BlockPos.of(station.industry.getLong(SOURCE_TARGET)) : null;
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
        if (!station.industry.hasUUID(identifier)) return false;
        var pos = BlockPos.of(station.industry.getLong(source?SOURCE_TARGET:TARGET));
        if (!inRange(level,station,pos,source)) {
            if(clearInvalid)clear(station,source);
            return false;
        }
        if (level.hasChunkAt(pos)) {
            var tile = level.getBlockEntity(pos);
            if (tile==null || !tile.getPersistentData().hasUUID(TILE_ID)
                || !station.industry.getUUID(identifier).equals(tile.getPersistentData().getUUID(TILE_ID))
                || ArcaneDiscard.isEnder(tile) && !ArcaneDiscard.channelMatches(tile, station,source)) {
                if(clearInvalid)clear(station,source);
                return false;
            }
        }
        return true;
    }

    public static UUID bindingIdentity(EmploymentData.Station station) {
        return station.industry.hasUUID(ID) ? station.industry.getUUID(ID) : null;
    }

    static boolean targets(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        return linked(level, station) && station.industry.getLong(TARGET)==pos.asLong();
    }

    static boolean permitsEnder(ServerLevel level, EmploymentData.Station station, EnderChestBlockEntity chest) {
        if (!chest.getPersistentData().hasUUID(TILE_ID)) return true; // Previously authorized legacy endpoints.
        return targets(level, station, chest.getBlockPos());
    }

    public static void unlink(ServerPlayer player, EmploymentData.Station station) {
        unlink(player,station,false);
    }

    public static void unlinkSource(ServerPlayer player, EmploymentData.Station station) {
        unlink(player,station,true);
    }

    private static void unlink(ServerPlayer player, EmploymentData.Station station, boolean source) {
        if (!valid(player.getLevel(), station) || !realPlayer(player)
            || source && station.profession!=Profession.COLLECTOR
            || !player.getLevel().mayInteract(player, station.pos) || !linked(player.getLevel(), station,source)) return;
        clear(station,source);
        message(player,source?"Baú de Coleta desvinculado.":station.profession==Profession.COLLECTOR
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
            var target = BlockPos.of(station.industry.getLong(TARGET));
            return level.hasChunkAt(target) ? List.of(target) : List.of();
        }
        return allowsAutomaticDestination(station) ? DiscardChests.destinations(level, station, area) : List.of();
    }

    private static boolean allowsAutomaticDestination(EmploymentData.Station station) {
        return !br.com.kraftcity.industry.IndustrialWork.eveningOnly(station.profession)
            && !station.industry.getBoolean(MANUAL_ONLY) && station.profession != Profession.LUMBERJACK
            && station.profession != Profession.COLLECTOR && station.sector != Profession.Sector.COMMERCIAL
            && station.profession != Profession.SOLDIER && station.profession != Profession.BUILDER;
    }

    static boolean permitsDestination(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        var target = boundPosition(level, station);
        return target != null ? target.equals(pos) : allowsAutomaticDestination(station);
    }

    private static void message(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(message));
    }

    private DiscardBinding() {}
}

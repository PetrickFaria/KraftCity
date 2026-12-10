package br.com.kraftcity.builder;

import br.com.kraftcity.employment.EmploymentData;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

final class BuilderDrafts {
    private static final int RANGE_SQUARED = 128 * 128;
    private static final int ROWS_PER_PAGE = 5;
    private static final Map<UUID,Draft> DRAFTS = new LinkedHashMap<>();
    private static final Map<UUID,Activation> ACTIVATIONS = new LinkedHashMap<>();

    private static final class Draft {
        final UUID token = UUID.randomUUID();
        final Blueprint blueprint;
        final BuilderData.Paper paper;
        final UUID station;
        final ResourceKey<Level> dimension;
        BuilderPlanning.Placement placement;
        BuilderPlanning.Scan scan;
        CompoundTag report;
        int revision, sentCells;
        boolean confirming;

        Draft(ServerPlayer player, Blueprint blueprint, BuilderData.Paper paper, UUID station, BlockPos origin) {
            this.blueprint = blueprint;
            this.paper = paper;
            this.station = station;
            dimension = player.level.dimension();
            placement = new BuilderPlanning.Placement(origin,paper==null?0:paper.rotation,paper==null?0:paper.mirror);
        }

        boolean valid(ServerPlayer player) {
            return player.level.dimension().equals(dimension) && (paper == null || ownsPaper(player,paper));
        }
    }

    private record Activation(BuilderMenu menu, BuilderData.Paper paper, BuilderPlanning.Scan scan) {}

    static void open(ServerPlayer player, Blueprint blueprint, BuilderData.Paper paper, UUID station, BlockPos origin) {
        var draft = new Draft(player,blueprint,paper,station,origin);
        DRAFTS.put(player.getUUID(),draft);
        update(player,draft,false);
        BuilderNetwork.editor(player,"placement",paper==null?null:paper.id);
    }

    static void command(ServerPlayer player,int operation,String value) {
        var draft = DRAFTS.get(player.getUUID());
        if (draft == null) return;
        if (operation == 114 || !draft.valid(player)) {
            clear(player);
            return;
        }
        var before = draft.placement;
        var origin = before.origin();
        int rotation = before.rotation(), mirror = before.mirror();
        switch (operation) {
            case 110 -> {
                origin = switch (value) {
                    case "x+" -> origin.east();
                    case "x-" -> origin.west();
                    case "y+" -> origin.above();
                    case "y-" -> origin.below();
                    case "z+" -> origin.south();
                    case "z-" -> origin.north();
                    default -> origin;
                };
                if (origin.distSqr(player.blockPosition()) > RANGE_SQUARED) {
                    BuilderNetwork.notice(player,"A origem precisa estar a até 128 blocos do jogador.");
                    return;
                }
            }
            case 111 -> rotation = (rotation + 1) % 4;
            case 112 -> mirror = (mirror + 1) % 3;
            case 113 -> {
                if (draft.paper != null && !draft.confirming && origin.distSqr(player.blockPosition()) <= RANGE_SQUARED)
                    update(player,draft,true);
                return;
            }
            case 115 -> {
                if (draft.report != null) {
                    try { sendReport(player,draft,Integer.parseInt(value)); }
                    catch (NumberFormatException ignored) {}
                }
                return;
            }
            case 116 -> { if (!draft.confirming) update(player,draft,false); return; }
            default -> { return; }
        }
        draft.placement = new BuilderPlanning.Placement(origin,rotation,mirror);
        update(player,draft,false);
    }

    private static void update(ServerPlayer player,Draft draft,boolean confirm) {
        draft.revision++;
        draft.report = null;
        draft.scan = new BuilderPlanning.Scan(draft.blueprint,draft.placement);
        draft.confirming = confirm;
        var tag = packet("preview",draft);
        tag.putUUID("schema",draft.blueprint.id);
        tag.putString("dimension",draft.dimension.location().toString());
        tag.putString("name",draft.blueprint.name);
        tag.putLong("size",draft.blueprint.size.asLong());
        tag.putInt("total",draft.blueprint.cells.size());
        tag.putLong("origin",draft.placement.origin().asLong());
        tag.putInt("rotation",draft.placement.rotation());
        tag.putInt("mirror",draft.placement.mirror());
        tag.putBoolean("hasPaper",draft.paper!=null);
        tag.putBoolean("confirming",confirm);
        BuilderNetwork.message(player,tag);
    }

    private static CompoundTag packet(String type,Draft draft) {
        var tag = new CompoundTag();
        tag.putString("type",type);
        tag.putUUID("draft",draft.token);
        tag.putInt("revision",draft.revision);
        return tag;
    }

    private static void sendReport(ServerPlayer player,Draft draft,int page) {
        var result = packet("planning",draft);
        var report = draft.report;
        result.putString("error",report.getString("error"));
        result.putIntArray("counts",report.getIntArray("counts"));
        result.put("marks",report.getList("marks",Tag.TAG_COMPOUND));
        var rows = report.getList("rows",Tag.TAG_COMPOUND);
        int pages = Math.max(1,(rows.size()+ROWS_PER_PAGE-1)/ROWS_PER_PAGE);
        page = Math.max(0,Math.min(page,pages-1));
        var displayed = new ListTag();
        for (int i=page*ROWS_PER_PAGE;i<Math.min(rows.size(),(page+1)*ROWS_PER_PAGE);i++) displayed.add(rows.get(i));
        result.put("rows",displayed);
        result.putInt("page",page);
        result.putInt("pages",pages);
        BuilderNetwork.message(player,result);
    }

    private static void sendCells(ServerPlayer player,Draft draft) {
        int start = draft.sentCells;
        int count = Math.min(512,draft.blueprint.cells.size()-start);
        if (count <= 0) return;
        var tag = packet("cells",draft);
        tag.putInt("start",start);
        var positions = new long[count];
        var states = new int[count];
        for (int i=0;i<count;i++) {
            var cell = draft.blueprint.cells.get(start+i);
            positions[i] = cell.pos().asLong();
            states[i] = Block.getId(cell.state());
        }
        tag.putLongArray("positions",positions);
        tag.putIntArray("states",states);
        BuilderNetwork.message(player,tag);
        draft.sentCells += count;
    }

    private static void finish(ServerPlayer player,Draft draft) {
        var level = player.getLevel();
        var data = BuilderData.get(level);
        var scan = draft.scan;
        draft.scan = null;
        if (draft.confirming && scan.error().isEmpty() && draft.valid(player)
                && draft.placement.origin().distSqr(player.blockPosition()) <= RANGE_SQUARED) {
            var paper = draft.paper;
            paper.confirmed = true;
            paper.dimension = draft.dimension;
            paper.origin = draft.placement.origin();
            paper.rotation = draft.placement.rotation();
            paper.mirror = draft.placement.mirror();
            scan.save(paper);
            player.getMainHandItem().getOrCreateTag().putBoolean("Confirmed",true);
            data.setDirty();
            BuilderNetwork.notice(player,"Planejamento salvo. Coloque o esquema no posto e selecione Construir para iniciar.");
            clear(player);
            return;
        }
        draft.confirming = false;
        var post = draft.station == null ? null : EmploymentData.get(level).station(draft.station);
        if (post != null && !post.at(level,post.pos)) post = null;
        draft.report = scan.report(level,player,data,post);
        sendReport(player,draft,0);
    }

    static void activate(ServerPlayer player,BuilderMenu menu,BuilderData.Paper paper) {
        if (!paper.dimension.equals(player.level.dimension())) {
            BuilderNetwork.notice(player,"O planejamento pertence a outra dimensão.");
            return;
        }
        if (ACTIVATIONS.containsKey(player.getUUID())) return;
        var data = BuilderData.get(player.getLevel());
        var blueprint = data.library.get(paper.schema);
        if (blueprint == null || !paper.confirmed || !paper.issued || paper.job != null) {
            BuilderNetwork.notice(player,"Papel inválido ou já utilizado.");
            return;
        }
        // Existing confirmed papers keep their placement policy. Newly inspected plans preserve terrain.
        if (paper.plan == null) {
            start(player,menu,paper,menu.replace);
            return;
        }
        var placement = new BuilderPlanning.Placement(paper.origin,paper.rotation,paper.mirror);
        ACTIVATIONS.put(player.getUUID(),new Activation(menu,paper,new BuilderPlanning.Scan(blueprint,placement)));
        BuilderNetwork.notice(player,"Revalidando o terreno antes de iniciar...");
    }

    private static void start(ServerPlayer player,BuilderMenu menu,BuilderData.Paper paper,boolean replace) {
        BuilderNetwork.notice(player,BuilderData.get(player.getLevel()).start(paper.id,replace));
        if (paper.job != null) menu.selectedJob = paper.job;
        menu.sync(player);
    }

    static void tick(MinecraftServer server) {
        int budget = BuilderModule.SCAN_BUDGET.get();
        for (var id : List.copyOf(ACTIVATIONS.keySet())) {
            if (budget <= 0) break;
            var activation = ACTIVATIONS.remove(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player==null || player.containerMenu!=activation.menu || !activation.menu.stillValid(player)
                    || !player.level.dimension().equals(activation.paper.dimension) || activation.paper.job!=null
                    || !isPaper(activation.menu.stock.getItem(BuilderData.PLAN),activation.paper)) continue;
            budget -= activation.scan.advance(player.getLevel(),player,Math.min(256,budget));
            if (!activation.scan.complete()) ACTIVATIONS.put(id,activation);
            else if (activation.scan.error().isEmpty()) {
                activation.scan.save(activation.paper);
                BuilderData.get(player.getLevel()).setDirty();
                start(player,activation.menu,activation.paper,false);
            } else BuilderNetwork.notice(player,"Planejamento bloqueado. "+activation.scan.error());
        }

        int packetBudget = 2;
        var ids = List.copyOf(DRAFTS.keySet());
        if (ids.isEmpty()) return;
        int first = Math.floorMod(server.getTickCount(),ids.size());
        for (int i=0;i<ids.size();i++) {
            var id = ids.get((first+i)%ids.size());
            var draft = DRAFTS.get(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player==null) {
                DRAFTS.remove(id);
                continue;
            }
            if (!draft.valid(player) || draft.placement.origin().distSqr(player.blockPosition())>RANGE_SQUARED) {
                clear(player);
                continue;
            }
            if (packetBudget>0 && draft.sentCells<draft.blueprint.cells.size()) {
                sendCells(player,draft);
                packetBudget--;
            }
            if (budget>0 && draft.scan!=null) {
                budget -= draft.scan.advance(player.getLevel(),player,Math.min(256,budget));
                if (draft.scan.complete()) finish(player,draft);
            }
        }
    }

    private static boolean ownsPaper(ServerPlayer player,BuilderData.Paper paper) {
        return paper.issued && paper.job==null && paper.owner.equals(player.getUUID())
            && isPaper(player.getMainHandItem(),paper);
    }

    private static boolean isPaper(ItemStack stack,BuilderData.Paper paper) {
        return stack.is(BuilderModule.PAPER.get()) && stack.hasTag() && stack.getTag().hasUUID("KraftCityPaper")
            && stack.getTag().getUUID("KraftCityPaper").equals(paper.id);
    }

    static void clear(ServerPlayer player) {
        var draft = DRAFTS.remove(player.getUUID());
        if (draft != null) BuilderNetwork.message(player,packet("clear_preview",draft));
    }

    static void stop() {
        DRAFTS.clear();
        ACTIVATIONS.clear();
    }

    private BuilderDrafts() {}
}

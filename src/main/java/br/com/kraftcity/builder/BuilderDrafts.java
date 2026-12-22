package br.com.kraftcity.builder;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.employment.EmploymentData;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class BuilderDrafts {
    private static final int RANGE_SQUARED = SchematicPlacement.RANGE_SQUARED;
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
        BuilderPlanning.Placement probe;
        BuilderPlanning.Scan scan;
        CompoundTag report;
        Consent prompt;
        Map<BlockPos,BlockState> approval=Map.of();
        Set<UUID> overlapApproval=Set.of();
        int revision, sentCells;
        boolean confirming, fixed;
        long nextProbe;

        Draft(ServerPlayer player, Blueprint blueprint, BuilderData.Paper paper, UUID station, BlockPos origin) {
            this.blueprint = blueprint;
            this.paper = paper;
            this.station = station;
            dimension = player.level().dimension();
            placement = new BuilderPlanning.Placement(origin,paper==null?0:paper.rotation,paper==null?0:paper.mirror);
            fixed = paper != null && paper.positioned && paper.dimension.equals(dimension);
        }

        boolean valid(ServerPlayer player) {
            return player.level().dimension().equals(dimension) && (paper == null || ownsPaper(player,paper));
        }
    }

    private record Consent(UUID id,Map<BlockPos,BlockState> blocks,Set<UUID> overlaps) {}
    private record Activation(BuilderMenu menu, BuilderData.Paper paper, int index, BuilderPlanning.Scan scan) {}

    static void open(ServerPlayer player, Blueprint blueprint, BuilderData.Paper paper, UUID station, BlockPos origin) {
        var draft = new Draft(player,blueprint,paper,station,origin);
        DRAFTS.put(player.getUUID(),draft);
        update(player,draft,false);
        BuilderNetwork.editor(player,"placement",paper==null?null:paper.itemId());
    }

    private static Draft held(ServerPlayer player) { return held(player,false); }

    private static Draft held(ServerPlayer player, boolean refresh) {
        var stack = player.getMainHandItem();
        if (!player.isAlive() || player.isSpectator() || !stack.is(BuilderModule.PAPER.get())
                || !ItemMetadata.hasData(stack) || !ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()) return null;
        var data = BuilderData.get(player.level());
        var root = data.papers.get(ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (root == null || root.parent!=null || !ownsPaper(player,root)) return null;
        var placements=data.placements(root);
        if(root.editing>=placements.size())return null;
        var paper=placements.get(root.editing);
        var blueprint = data.blueprint(paper);
        if (blueprint == null || !blueprint.problems.isEmpty()) return null;
        var current = DRAFTS.get(player.getUUID());
        if (!refresh && current != null && current.paper == paper && current.valid(player)) return current;
        boolean fixed = paper.positioned && paper.dimension.equals(player.level().dimension());
        var origin = fixed ? paper.origin : SchematicPlacement.centered(player.blockPosition(), blueprint.size,
            paper.rotation, paper.mirror).origin();
        var draft = new Draft(player,blueprint,paper,paper.sourceStation,origin);
        DRAFTS.put(player.getUUID(),draft);
        update(player,draft,false);
        return draft;
    }

    static boolean directUseAllowed(ServerPlayer player){
        var stack=player.getMainHandItem();
        var tag=ItemMetadata.copy(stack);
        if(tag==null||!tag.read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent())return true;
        var data=BuilderData.get(player.level());
        var root=data.papers.get(tag.read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(root==null||root.job!=null)return true;
        var placements=data.placements(root);
        return root.editing>=placements.size()||!placements.get(root.editing).confirmed;
    }

    static boolean usePaper(ServerPlayer player, BlockPos surface) {
        var draft = held(player);
        if (draft == null) {
            var stack=player.getMainHandItem();
            var data=BuilderData.get(player.level());
            var paper=ItemMetadata.hasData(stack)&&ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                ? data.papers.get(ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) : null;
            var job=paper==null||paper.job==null ? null : data.jobs.get(paper.job);
            if(job!=null&&job.verified&&!paper.heldForReturn&&!paper.recycled&&paper.owner.equals(player.getUUID())){
                BuilderNetwork.notice(player,"Obra concluída. Coloque o papel no slot de esquema do Construtor para reciclá-lo.");
                return true;
            }
            BuilderNetwork.notice(player,"Papel sem referência válida ou já utilizado.");
            return false;
        }
        if (player.isShiftKeyDown()) {
            var position = draft.fixed || surface == null ? draft.placement : pointed(draft,surface);
            var tag = packet("paper_coordinates",draft);
            tag.putLong("origin",position.origin().asLong());
            tag.putInt("rotation",position.rotation());
            tag.putInt("mirror",position.mirror());
            BuilderNetwork.message(player,tag);
            return true;
        }
        if (surface == null) {
            if (draft.fixed||BuilderData.get(player.level()).root(draft.paper).uses()>1)
                BuilderNetwork.editor(player,"placement",draft.paper.itemId());
            else BuilderNetwork.notice(player,"Aponte para uma superfície ou use Ctrl para posicionar no ar.");
            return true;
        }
        deploy(player,draft,pointed(draft,surface));
        return true;
    }

    private static BuilderPlanning.Placement pointed(Draft draft, BlockPos surface) {
        return SchematicPlacement.centered(surface,draft.blueprint.size,draft.placement.rotation(),draft.placement.mirror());
    }

    private static BlockPos target(ServerPlayer player, int distance) {
        if (distance > 0) return EngineerSelection.inAir(player.getEyePosition(),player.getViewVector(1),distance);
        var hit = player.pick(player.blockInteractionRange(),1,false);
        return hit instanceof BlockHitResult block && hit.getType()==HitResult.Type.BLOCK
            ? block.getBlockPos().relative(block.getDirection()) : null;
    }

    static void paperCommand(ServerPlayer player, UUID token, int operation, String value) {
        if (operation == BuilderNetwork.PAPER_SYNC) {
            var stack = player.getMainHandItem();
            if (!stack.is(BuilderModule.PAPER.get()) || !ItemMetadata.hasData(stack) || !ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()) return;
            var asked = ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            if (!asked.toString().equals(value) || held(player,true)!=null) return;
            var unavailable = new CompoundTag();
            unavailable.putString("type","paper_unavailable");
            unavailable.store("paper", net.minecraft.core.UUIDUtil.CODEC,asked);
            BuilderNetwork.message(player,unavailable);
            return;
        }
        var draft = DRAFTS.get(player.getUUID());
        if (draft == null || draft.paper == null || !draft.token.equals(token) || !draft.valid(player) || draft.confirming) return;
        if (draft.paper.confirmed && (operation == BuilderNetwork.PAPER_DEPLOY_AIR || operation == BuilderNetwork.PAPER_ADJUST)) return;
        try {
            switch (operation) {
                case BuilderNetwork.PAPER_PROBE -> probe(player,draft,Integer.parseInt(value));
                case BuilderNetwork.PAPER_DEPLOY_AIR -> {
                    int distance = Integer.parseInt(value);
                    if (distance >= 0 && distance <= EngineerSelection.MAX_AIR_DISTANCE) {
                        var surface=target(player,distance);
                        if(surface!=null)deploy(player,draft,pointed(draft,surface));
                    }
                }
                case BuilderNetwork.PAPER_ADJUST -> nudge(player,draft,value);
                case BuilderNetwork.PAPER_COORDINATES -> coordinates(player,draft,value);
                case BuilderNetwork.PAPER_COPY -> selectCopy(player,draft,Integer.parseInt(value));
                default -> { }
            }
        } catch (IllegalArgumentException ignored) { }
    }

    private static void selectCopy(ServerPlayer player,Draft draft,int offset){
        if(offset!=1&&offset!=-1)return;
        var data=BuilderData.get(player.level());
        var root=data.root(draft.paper);
        int index=root.editing+offset;
        if(index<0||index>=root.uses())return;
        root.editing=index;
        data.setDirty();
        if(held(player,true)!=null)BuilderNetwork.editor(player,"placement",root.id);
    }

    private static void probe(ServerPlayer player, Draft draft, int distance) {
        if (distance == -1) {
            if (draft.probe != null) update(player,draft,false);
            return;
        }
        if (distance < 0 || distance > EngineerSelection.MAX_AIR_DISTANCE || player.level().getGameTime() < draft.nextProbe) return;
        draft.nextProbe = player.level().getGameTime() + 4;
        var surface = target(player,distance);
        if (surface == null) return;
        var placement = pointed(draft,surface);
        if (placement.equals(draft.probe)
                || !SchematicPlacement.positionError(player.level(),placement,draft.blueprint.size,player.blockPosition()).isEmpty()) return;
        draft.probe = placement;
        draft.revision++;
        draft.report = null;
        draft.scan = new BuilderPlanning.Scan(draft.blueprint,placement);
        var pending = packet("paper_checking",draft);
        pending.putLong("origin",placement.origin().asLong());
        BuilderNetwork.message(player,pending);
    }

    private static void nudge(ServerPlayer player, Draft draft, String value) {
        var parts = value.split(",",-1);
        if (!draft.fixed || parts.length != 3) return;
        int index = Integer.parseInt(parts[0]), steps = Integer.parseInt(parts[1]);
        var modes = SchematicPlacement.Mode.values();
        if (index < 0 || index >= modes.length || steps == 0 || steps < -8 || steps > 8) return;
        boolean quick = parts[2].equals("1");
        var mode=modes[index];
        if(quick&&mode!=SchematicPlacement.Mode.FORWARD&&mode!=SchematicPlacement.Mode.SIDEWAYS)return;
        var next=SchematicPlacement.adjust(draft.placement,draft.blueprint.size,mode,
            draft.paper.reference,draft.paper.front,quick?4*steps:steps);
        if (!next.equals(draft.placement)) place(player,draft,next);
    }

    private static void coordinates(ServerPlayer player, Draft draft, String value) {
        var parts = value.split(",",-1);
        if (parts.length != 5) return;
        int x = Integer.parseInt(parts[0]), y = Integer.parseInt(parts[1]), z = Integer.parseInt(parts[2]);
        int rotation = Integer.parseInt(parts[3]), mirror = Integer.parseInt(parts[4]);
        if (rotation < 0 || rotation > 3 || mirror < 0 || mirror > 2
                || Math.abs((long)x) >= 30_000_000 || Math.abs((long)z) >= 30_000_000
                || y < player.level().getMinY() || y >= player.level().getMaxBuildHeight()) {
            BuilderNetwork.notice(player,"Coordenadas ou transformação fora dos limites.");
            return;
        }
        var placement = new BuilderPlanning.Placement(new BlockPos(x,y,z),rotation,mirror);
        boolean saved = place(player,draft,placement);
        var applied = packet("paper_coordinates_applied",draft);
        if (!saved) applied.putString("error","O servidor recusou estas coordenadas ou permissões.");
        BuilderNetwork.message(player,applied);
    }

    private static void deploy(ServerPlayer player, Draft draft, BuilderPlanning.Placement placement) {
        if (place(player,draft,placement)) BuilderNetwork.message(player,packet("paper_deployed",draft));
    }

    private static boolean place(ServerPlayer player, Draft draft, BuilderPlanning.Placement placement) {
        String error = SchematicPlacement.positionError(player.level(),placement,draft.blueprint.size,player.blockPosition());
        if (!error.isEmpty() || !player.mayBuild()) {
            BuilderNetwork.notice(player,error.isEmpty()?"Sem permissão para posicionar o esquema.":error);
            return false;
        }
        if (!draft.fixed || !draft.placement.equals(placement)) {
            var paper = draft.paper;
            if(!paper.positioned||!paper.dimension.equals(draft.dimension)){
                paper.reference=player.getDirection();
                var front=SchematicPlacement.frontToward(placement,draft.blueprint.size,player.position(),
                    paper.reference.getOpposite());
                paper.front=SchematicPlacement.unorient(front,placement.rotation(),placement.mirror());
            }
            var data=BuilderData.get(player.level());
            if(!paper.confirmed||data.root(paper).uses()==1){
                paper.positioned = true;
                paper.dimension = draft.dimension;
                paper.origin = placement.origin();
                paper.rotation = placement.rotation();
                paper.mirror = placement.mirror();
                paper.confirmed = false;
                paper.plan = null;
                ItemMetadata.update(player.getMainHandItem(), tag -> tag.remove("Confirmed"));
                data.setDirty();
            }
        }
        draft.fixed = true;
        draft.placement = placement;
        update(player,draft,false);
        return true;
    }

    static void command(ServerPlayer player,int operation,String value) {
        var draft = DRAFTS.get(player.getUUID());
        if (draft == null) return;
        if (operation == 114 || !draft.valid(player)) {
            clear(player);
            return;
        }
        if (draft.confirming) return;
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
            case 111 -> {
                if (draft.paper != null) {
                    place(player,draft,SchematicPlacement.adjust(before,draft.blueprint.size,
                        SchematicPlacement.Mode.ROTATE,draft.paper.reference,draft.paper.front,1));
                    return;
                }
                rotation = (rotation + 1) % 4;
            }
            case 112 -> {
                if(draft.paper!=null){
                    place(player,draft,SchematicPlacement.adjust(before,draft.blueprint.size,
                        SchematicPlacement.Mode.MIRROR,draft.paper.reference,draft.paper.front,1));
                    return;
                }
                mirror=mirror==1?0:1;
            }
            case 113 -> {
                if (draft.fixed && !draft.confirming && origin.distSqr(player.blockPosition()) <= RANGE_SQUARED)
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
            case 122,123 -> {
                var prompt=draft.prompt;
                if(prompt==null||!prompt.id.toString().equals(value))return;
                draft.prompt=null;
                if(operation==122&&draft.fixed&&draft.paper!=null){
                    var overlapApproval=draft.overlapApproval;
                    update(player,draft,true);
                    draft.approval=prompt.blocks;
                    draft.overlapApproval=prompt.overlaps.isEmpty()?overlapApproval:prompt.overlaps;
                }
                return;
            }
            default -> { return; }
        }
        var placement = new BuilderPlanning.Placement(origin,rotation,mirror);
        if (draft.paper != null) {
            place(player,draft,placement);
            return;
        }
        draft.placement = placement;
        update(player,draft,false);
    }

    private static void update(ServerPlayer player,Draft draft,boolean confirm) {
        draft.revision++;
        draft.probe = null;
        draft.report = null;
        draft.prompt=null;
        draft.approval=Map.of();
        draft.overlapApproval=Set.of();
        draft.scan = draft.paper == null || draft.fixed ? new BuilderPlanning.Scan(draft.blueprint,draft.placement) : null;
        draft.confirming = confirm;
        var tag = packet("preview",draft);
        tag.store("schema", net.minecraft.core.UUIDUtil.CODEC,draft.blueprint.id);
        tag.putString("dimension",draft.dimension.identifier().toString());
        tag.putString("name",draft.blueprint.name);
        tag.putLong("size",draft.blueprint.size.asLong());
        tag.putInt("total",draft.blueprint.cells.size());
        tag.putLong("origin",draft.placement.origin().asLong());
        tag.putInt("rotation",draft.placement.rotation());
        tag.putInt("mirror",draft.placement.mirror());
        tag.putBoolean("hasPaper",draft.paper!=null);
        if (draft.paper != null) {
            var root=BuilderData.get(player.level()).root(draft.paper);
            tag.store("paper", net.minecraft.core.UUIDUtil.CODEC,draft.paper.itemId());
            tag.putInt("use",root.editing+1);
            tag.putInt("uses",root.uses());
            var data=BuilderData.get(player.level());
            tag.putBoolean("allConfirmed",data.fullyPlanned(root));
            tag.store("placement", net.minecraft.core.UUIDUtil.CODEC,draft.paper.id);
            var confirmed=new ListTag();
            for(var paper:data.placements(root)){
                if(!paper.confirmed||paper==draft.paper||!paper.dimension.equals(draft.dimension))continue;
                var row=new CompoundTag();
                row.store("id", net.minecraft.core.UUIDUtil.CODEC,paper.id);
                row.putLong("origin",paper.origin.asLong());
                row.putInt("rotation",paper.rotation);
                row.putInt("mirror",paper.mirror);
                row.putBoolean("conflicts",!BuilderPlanning.approved(paper.plan).isEmpty());
                confirmed.add(row);
            }
            tag.put("positions",confirmed);
            tag.putBoolean("fixed",draft.fixed);
            tag.putInt("reference",draft.paper.reference.get2DDataValue());
            tag.putInt("front",draft.paper.front.get2DDataValue());
            tag.putBoolean("confirmed",draft.fixed&&draft.paper.confirmed&&draft.paper.origin.equals(draft.placement.origin())
                &&draft.paper.rotation==draft.placement.rotation()&&draft.paper.mirror==draft.placement.mirror());
        }
        tag.putBoolean("confirming",confirm);
        BuilderNetwork.message(player,tag);
    }

    private static CompoundTag packet(String type,Draft draft) {
        var tag = new CompoundTag();
        tag.putString("type",type);
        tag.store("draft", net.minecraft.core.UUIDUtil.CODEC,draft.token);
        tag.putInt("revision",draft.revision);
        return tag;
    }

    private static void sendReport(ServerPlayer player,Draft draft,int page) {
        var result = packet("planning",draft);
        var report = draft.report;
        result.putString("error",report.getStringOr("error", ""));
        result.putLong("origin",report.getLongOr("origin", 0L));
        result.putIntArray("counts",report.getIntArray("counts").orElseGet(() -> new int[0]));
        result.put("marks",report.getListOrEmpty("marks"));
        var rows = report.getListOrEmpty("rows");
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
        var level = player.level();
        var data = BuilderData.get(level);
        var scan = draft.scan;
        draft.scan = null;
        if (draft.confirming && scan.error().isEmpty() && draft.valid(player)
                && draft.placement.origin().distSqr(player.blockPosition()) <= RANGE_SQUARED) {
            if(scan.authorizedBy(draft.approval)){
                var paper = draft.paper;
                var root=data.root(paper);
                var placements=data.placements(root);
                var box=region(draft.placement.origin(),draft.blueprint,draft.placement.rotation());
                var content=draft.blueprint.contentArea(draft.placement.origin(),draft.placement.rotation(),draft.placement.mirror());
                var overlaps=new LinkedHashSet<UUID>();
                var indices=new java.util.ArrayList<Integer>();
                for(int i=0;i<placements.size();i++){
                    var other=placements.get(i);
                    if(other==paper||!other.confirmed)continue;
                    if(!draft.dimension.equals(other.dimension)){
                        draft.confirming=false;
                        BuilderNetwork.notice(player,"Posicione as construções do mesmo papel em uma única dimensão.");
                        update(player,draft,false);
                        return;
                    }
                    var schema=data.blueprint(other);
                    if(!box.intersects(region(other.origin,schema,other.rotation)))continue;
                    if(content.intersects(schema.contentArea(other.origin,other.rotation,other.mirror))){
                        draft.confirming=false;
                        BuilderNetwork.notice(player,"Construções "+(root.editing+1)+" e "+(i+1)+" se sobrepõem. Ajuste a posição.");
                        update(player,draft,false);
                        return;
                    }
                    overlaps.add(other.id);
                    indices.add(i+1);
                }
                if(!draft.overlapApproval.containsAll(overlaps)){
                    draft.confirming=false;
                    var prompt=new Consent(UUID.randomUUID(),draft.approval,Set.copyOf(overlaps));
                    draft.prompt=prompt;
                    var tag=packet("replace_warning",draft);
                    tag.store("consent", net.minecraft.core.UUIDUtil.CODEC,prompt.id);
                    tag.putString("overlaps","A área da construção "+(root.editing+1)+" cruza as áreas "+indices
                        +". Os blocos das construções ficam em regiões distintas. Confirmar esta posição?");
                    BuilderNetwork.message(player,tag);
                    return;
                }
                for(var other:placements)other.approvedOverlaps.remove(paper.id);
                paper.approvedOverlaps.clear();
                paper.approvedOverlaps.addAll(overlaps);
                paper.confirmed = true;
                paper.positioned = true;
                paper.dimension = draft.dimension;
                paper.origin = draft.placement.origin();
                paper.rotation = draft.placement.rotation();
                paper.mirror = draft.placement.mirror();
                scan.save(paper,draft.approval);
                data.setDirty();
                if(!data.fullyPlanned(root)){
                    int next=(root.editing+1)%placements.size();
                    while(placements.get(next).confirmed)next=(next+1)%placements.size();
                    root.editing=next;
                    BuilderNetwork.notice(player,"Posicionando construção "+(next+1)+"/"+root.uses());
                    if(held(player,true)!=null)BuilderNetwork.editor(player,"close_placement",root.id);
                    return;
                }
                ItemMetadata.update(player.getMainHandItem(), tag -> tag.putBoolean("Confirmed", true));
                BuilderNetwork.notice(player,"Planejamento salvo. Coloque o esquema no posto e selecione Construir para iniciar.");
                update(player,draft,false);
                BuilderNetwork.editor(player,"close_placement",root.id);
                return;
            }
            var prompt=new Consent(UUID.randomUUID(),scan.conflicts(),Set.of());
            draft.prompt=prompt;
            var tag=packet("replace_warning",draft);
            tag.store("consent", net.minecraft.core.UUIDUtil.CODEC,prompt.id);
            tag.putInt("count",prompt.blocks.size());
            BuilderNetwork.message(player,tag);
        }
        draft.confirming = false;
        var post = draft.station == null ? null : EmploymentData.get(level).station(draft.station);
        if (post != null && !post.at(level,post.pos)) post = null;
        draft.report = scan.report(level,player,data,post);
        draft.report.putLong("origin",scan.placement.origin().asLong());
        sendReport(player,draft,0);
    }

    static net.minecraft.world.phys.AABB region(BlockPos origin,Blueprint blueprint,int rotation){
        return new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(origin.offset(blueprint.transformedSize(rotation))));
    }

    static void activate(ServerPlayer player,BuilderMenu menu,BuilderData.Paper paper) {
        if (!paper.dimension.equals(player.level().dimension())) {
            BuilderNetwork.notice(player,"O planejamento pertence a outra dimensão.");
            return;
        }
        if (ACTIVATIONS.containsKey(player.getUUID())) return;
        var data = BuilderData.get(player.level());
        var blueprint = data.blueprint(paper);
        if (blueprint == null || !data.fullyPlanned(paper) || !paper.issued || paper.job != null
                ||data.placements(paper).stream().anyMatch(p->!p.dimension.equals(paper.dimension))) {
            BuilderNetwork.notice(player,"Papel inválido ou já utilizado.");
            return;
        }
        var placement = new BuilderPlanning.Placement(paper.origin,paper.rotation,paper.mirror);
        ACTIVATIONS.put(player.getUUID(),new Activation(menu,paper,0,new BuilderPlanning.Scan(blueprint,placement)));
        BuilderNetwork.notice(player,"Revalidando o terreno antes de iniciar...");
    }

    private static void start(ServerPlayer player,BuilderMenu menu,BuilderData.Paper paper,boolean replace) {
        var data=BuilderData.get(player.level());
        String outcome=data.start(paper.id,replace);
        if(paper.job!=null)for(var placement:data.placements(paper))placement.sourceStation=menu.stationId;
        BuilderNetwork.notice(player,outcome);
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
                    || !player.level().dimension().equals(activation.paper.dimension) || activation.paper.job!=null
                    || !isPaper(activation.menu.stock.getItem(BuilderData.PLAN),activation.paper)) continue;
            budget -= activation.scan.advance(player.level(),player,Math.min(256,budget));
            if (!activation.scan.complete()) ACTIVATIONS.put(id,activation);
            else {
                var data=BuilderData.get(player.level());
                var placements=data.placements(activation.paper);
                var current=placements.get(activation.index);
                var approval=BuilderPlanning.approved(current.plan);
                if(activation.scan.authorizedBy(approval)){
                    activation.scan.save(current,approval);
                    data.setDirty();
                    int next=activation.index+1;
                    if(next<placements.size()){
                        var copy=placements.get(next);
                        var position=new BuilderPlanning.Placement(copy.origin,copy.rotation,copy.mirror);
                        ACTIVATIONS.put(id,new Activation(activation.menu,activation.paper,next,
                            new BuilderPlanning.Scan(data.blueprint(copy),position)));
                    }else start(player,activation.menu,activation.paper,!BuilderPlanning.approved(activation.paper.plan).isEmpty());
                }else{
                    String error=activation.scan.error();
                    BuilderNetwork.notice(player,"Construção "+(activation.index+1)+": "+(error.isEmpty()
                        ?"O terreno mudou. Confirme de novo os blocos que serão substituídos.":error));
                }
            }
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
            if (!draft.valid(player) || draft.paper == null && draft.placement.origin().distSqr(player.blockPosition())>RANGE_SQUARED) {
                clear(player);
                continue;
            }
            if (packetBudget>0 && draft.sentCells<draft.blueprint.cells.size()) {
                sendCells(player,draft);
                packetBudget--;
            }
            if (budget>0 && draft.scan!=null) {
                budget -= draft.scan.advance(player.level(),player,Math.min(256,budget));
                if (draft.scan.complete()) finish(player,draft);
            }
        }
    }

    private static boolean ownsPaper(ServerPlayer player,BuilderData.Paper paper) {
        var root=BuilderData.get(player.level()).root(paper);
        return root!=null&&player.isAlive() && !player.isSpectator() && paper.issued && root.job==null && paper.owner.equals(player.getUUID())
            && isPaper(player.getMainHandItem(),paper);
    }

    static boolean isPaper(ItemStack stack,BuilderData.Paper paper) {
        return stack.is(BuilderModule.PAPER.get()) && ItemMetadata.hasData(stack) && ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()
            && ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(paper.itemId());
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

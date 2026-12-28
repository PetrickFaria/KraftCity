package br.com.kraftcity.builder;

import net.neoforged.neoforge.network.PacketDistributor;

import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.network.codec.StreamCodec;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.employment.WorkNetwork;

import br.com.kraftcity.employment.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;

public final class BuilderNetwork {

    public static final int ENGINEER_SAVE=100, ENGINEER_CANCEL=101, ENGINEER_SCROLL=102, ENGINEER_SYNC=103, ENGINEER_BACK=104, ENGINEER_USE=105;
    public static final int PAPER_SYNC=117, PAPER_PROBE=118, PAPER_DEPLOY_AIR=119, PAPER_ADJUST=120, PAPER_COORDINATES=121, PAPER_COPY=124;
    public record Command(int menu,UUID station,int op,String value) implements CustomPacketPayload {
        public static final Type<Command> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "builder/command"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeInt(menu);b.writeUUID(station);b.writeInt(op);b.writeUtf(value,256);}
        static Command decode(FriendlyByteBuf b){return new Command(b.readInt(),b.readUUID(),b.readInt(),b.readUtf(256));}
        void handle(IPayloadContext c){var p=br.com.kraftcity.core.KraftNetworking.sender(c);if(p!=null){if(op>=100)editorCommand(p,station,op,value);else if(p.containerMenu instanceof BuilderMenu m&&m.containerId==menu&&m.stationId.equals(station)&&m.stillValid(p))menuCommand(p,m,op,value);}}
    }
    public record Message(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Message> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "builder/message"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
void encode(FriendlyByteBuf b){b.writeNbt(data);}static Message decode(FriendlyByteBuf b){var t=b.readNbt();if(t==null)throw new IllegalArgumentException("Empty builder packet");return new Message(t);}void handle(IPayloadContext c){br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.builder.client.BuilderClient.receive(data));}}
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("12");
        registrar.playToServer(Command.TYPE, StreamCodec.ofMember(Command::encode, Command::decode), Command::handle);registrar.playToClient(Message.TYPE, StreamCodec.ofMember(Message::encode, Message::decode), Message::handle);}
    public static void message(ServerPlayer p,CompoundTag t){PacketDistributor.sendToPlayer(p, new Message(t));}
    public static void notice(ServerPlayer p,String text){p.sendSystemMessage(Component.literal("[KraftCity] "+text));}
    public static void menuCommand(ServerPlayer p,BuilderMenu m,int op,String value){var d=BuilderData.get(p.level());try{switch(op){
        case 0->{
            var id=UUID.fromString(value);
            if(d.library.containsKey(id)){m.selectedSchema=id;m.unknownConsent=null;}
        }
        case 1,13->{
            var blueprint=d.library.get(m.selectedSchema);
            if(blueprint==null)return;
            if(!blueprint.hardProblems.isEmpty()){notice(p,blueprint.hardProblems.get(0));return;}
            if(blueprint.hasUnknownBlocks()){
                m.unknownConsent=new BuilderMenu.UnknownConsent(UUID.randomUUID(),blueprint.id,op,Blueprint.replacementFor(d));
                sendUnknownBlocks(p,m,0);
                return;
            }
            useSchema(p,m,blueprint,op,null);
            return;
        }
        case 2->BlueprintLibrary.refresh(p.level());
        case 3->{var stack=d.stock.getItem(BuilderData.PLAN);if(stack.is(BuilderModule.PAPER.get())&&ItemMetadata.hasData(stack)&&ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()){var id=ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();var paper=d.papers.get(id);if(paper!=null&&paper.owner.equals(p.getUUID())){BuilderDrafts.activate(p,m,paper);}}}
        case 4->{var id=UUID.fromString(value);var job=d.jobs.get(id);if(job!=null&&!job.verified)m.selectedJob=id;}
        case 5->{var j=d.jobs.get(m.selectedJob);if(j!=null&&j.owner.equals(p.getUUID())){if(j.cancelled)notice(p,d.resume(j));else{var level=p.level().getServer().getLevel(j.dimension);if(level!=null&&!j.verified)BuilderWork.pause(level,d,j);}}}
        case 6->{var j=d.jobs.get(m.selectedJob);if(j!=null&&j.owner.equals(p.getUUID())&&(value.isEmpty()||j.id.toString().equals(value))){var level=p.level().getServer().getLevel(j.dimension);if(level!=null)BuilderWork.cancel(level,d,j);}}
        case 8->{var s=m.station();if(s.canHire()&&p.distanceToSqr(Vec3.atCenterOf(s.pos))<64){WorkBlock.open(p,s,null,true);return;}}
        case 9->{
            m.planMaterials=value.equals("plan");
            m.sentMaterials=new CompoundTag();
            m.refreshRequirements=0;
            sendMaterials(p,m,value.equals("job"));
            return;
        }
        case 10->{br.com.kraftcity.logistics.DiscardBinding.begin(p,m.station());return;}
        case 11->{
            int page=Integer.parseInt(value);
            if(!m.getCarried().isEmpty()||page<BuilderMenu.PREPARATION||page>BuilderMenu.SETTINGS)return;
            m.page=page;
            m.unknownConsent=null;
        }
        case 12->br.com.kraftcity.logistics.DiscardBinding.unlink(p,m.station());
        case 14->{
            var pending=m.unknownConsent;
            if(pending==null||!pending.token().equals(UUID.fromString(value))
                    ||!pending.schema().equals(m.selectedSchema)||!m.getCarried().isEmpty())return;
            m.unknownConsent=null;
            var blueprint=d.library.get(pending.schema());
            if(blueprint!=null&&blueprint.hardProblems.isEmpty())
                useSchema(p,m,blueprint,pending.operation(),pending.plank());
            return;
        }
        case 15->m.unknownConsent=null;
        case 16->{sendUnknownBlocks(p,m,Integer.parseInt(value));return;}
        case 17->{
            if(!m.getCarried().isEmpty())return;
            var post=m.station();
            UUID selected=value.isEmpty()?m.selectedWorker:UUID.fromString(value);
            if(!post.hasWorker(selected))return;
            BuilderMenu.open(p,post,m.viaWorker(),selected,!value.isEmpty(),BuilderMenu.PROJECTS);
            return;
        }
        case 18->{
            int uses=Integer.parseInt(value);
            if(uses>=1&&uses<=BuilderData.Paper.MAX_USES)m.uses=uses;
        }
        case 19,20,21->{
            if(m.page!=BuilderMenu.SETTINGS)return;
            var request=value.split(",",2);
            if(op==21&&request.length!=2)return;
            WorkNetwork.manageBuilder(p,m,UUID.fromString(request[0]),op,op==21?Long.parseLong(request[1]):0);
        }
        case 22,23->{
            if(m.page!=BuilderMenu.PREPARATION||!m.getCarried().isEmpty())return;
            if(op==22)d.storeInkSacs();
            else d.withdrawInkSacs(p.getInventory());
        }
        default->{return;}}
    }catch(IllegalArgumentException ignored){}m.sync(p);}
    private static void useSchema(ServerPlayer p,BuilderMenu menu,Blueprint blueprint,int operation,
                                  net.minecraft.world.level.block.Block plank){
        var data=BuilderData.get(p.level());
        if(operation==1){
            int cost=blueprint.cells.size()*menu.uses;
            if(data.inkAvailable()<cost)notice(p,"Tinta insuficiente. Necessária: "+cost+" · disponível: "+data.inkAvailable()+".");
            else if(!data.print(blueprint.id,p.getUUID(),plank,menu.uses))notice(p,"Insira papel vazio e libere a saída.");
            else data.papers.get(data.printing).sourceStation=menu.stationId;
            menu.sync(p);
            return;
        }
        var hit=p.pick(6,0,false);
        var origin=hit instanceof net.minecraft.world.phys.BlockHitResult block&&hit.getType()==HitResult.Type.BLOCK
            ?block.getBlockPos().relative(block.getDirection()):p.blockPosition();
        var adapted=plank==null?blueprint:blueprint.withReplacement(plank,blueprint.unknownPositions());
        p.doCloseContainer();
        BuilderDrafts.open(p,adapted,null,menu.stationId,origin);
    }

    private static void sendUnknownBlocks(ServerPlayer p,BuilderMenu menu,int requested){
        var pending=menu.unknownConsent;
        if(pending==null||!pending.schema().equals(menu.selectedSchema))return;
        var blueprint=BuilderData.get(p.level()).library.get(pending.schema());
        if(blueprint==null)return;
        int last=Math.max(0,(blueprint.unknownBlocks.size()-1)/12);
        int page=Math.min(last,Math.max(0,requested));
        var tag=new CompoundTag();
        tag.putString("type","unknown_blocks");
        tag.putInt("menu",menu.containerId);
        tag.store("station", net.minecraft.core.UUIDUtil.CODEC,menu.stationId);
        tag.store("consent", net.minecraft.core.UUIDUtil.CODEC,pending.token());
        tag.putString("planks",pending.plank().asItem().getDescriptionId());
        tag.putInt("count",blueprint.unknownBlocks.values().stream().mapToInt(Integer::intValue).sum());
        tag.putInt("page",page);
        tag.putInt("last",last);
        var rows=new ListTag();
        blueprint.unknownBlocks.entrySet().stream().skip(12L*page).limit(12).forEach(entry->{
            var row=new CompoundTag();
            row.putString("id",entry.getKey());
            row.putInt("count",entry.getValue());
            rows.add(row);
        });
        tag.put("rows",rows);
        message(p,tag);
    }

    public static void send(ServerPlayer p,BuilderMenu m,boolean library){var d=BuilderData.get(p.level());var t=new CompoundTag();t.putString("type","menu");t.putInt("menu",m.containerId);t.store("station", net.minecraft.core.UUIDUtil.CODEC,m.stationId);t.putInt("ink",d.ink);t.putInt("charge",d.charge);t.putInt("print",d.printTicks);t.putInt("reservedInk",d.printPaid);t.putBoolean("printing",d.printing!=null);t.putLong("inkAvailable",d.inkAvailable());var plan=d.stock.getItem(BuilderData.PLAN);var planPaper=ItemMetadata.hasData(plan)&&ItemMetadata.copy(plan).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()?d.papers.get(ItemMetadata.copy(plan).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()):null;t.putBoolean("approvedReplacement",planPaper!=null&&planPaper.plan!=null&&planPaper.plan.contains("replacements"));t.putBoolean("planValid",plan.is(BuilderModule.PAPER.get())&&planPaper!=null&&planPaper.owner.equals(p.getUUID())&&planPaper.confirmed&&planPaper.issued&&planPaper.job==null);t.putBoolean("employed",m.station().hasWorker(m.selectedWorker));t.putInt("page",m.page);
        var selected=d.jobs.get(m.selectedJob);
        t.putInt("inkSacs",d.storedInkSacs());
        if(selected!=null&&selected.verified){
            m.selectedJob=null;
            var finished=d.papers.get(selected.paper);
            if(finished!=null){
                var root=d.root(finished);
                if(root!=null)for(var use:d.placements(root)){
                    var next=d.jobs.get(use.job);
                    if(next!=null&&!next.verified){m.selectedJob=next.id;break;}
                }
            }
            t.remove("selectedJob");
            if(m.selectedJob!=null)t.store("selectedJob", net.minecraft.core.UUIDUtil.CODEC,m.selectedJob);
        }
        if(m.page==BuilderMenu.PROJECTS&&m.selectedJob==null){
            var active=d.activeJob(m.station());
            if(active!=null)m.selectedJob=active.id;
        }
        t.putInt("uses",m.uses);
        if(planPaper!=null&&planPaper.owner.equals(p.getUUID())&&planPaper.parent==null){
            var blueprint=d.blueprint(planPaper);
            t.putBoolean("planValid",blueprint!=null&&planPaper.issued&&planPaper.job==null&&d.fullyPlanned(planPaper));
            t.putString("planName",blueprint==null?"Esquema indisponível":blueprint.name);
            var positions=new ListTag();
            for(var use:d.placements(planPaper)){
                var position=new CompoundTag();
                position.putBoolean("confirmed",use.confirmed);
                position.putLong("origin",use.origin.asLong());
                position.putInt("rotation",use.rotation);
                position.putInt("mirror",use.mirror);
                positions.add(position);
            }
            t.put("planPositions",positions);
        }
        t.putBoolean("discard",br.com.kraftcity.logistics.DiscardBinding.linked(p.level(),m.station()));if(m.station().hasWorker(m.selectedWorker)){
            var worker=m.selectedWorker;
            var progress=br.com.kraftcity.workforce.WorkforceData.get(p.level()).progress(worker,Profession.BUILDER.id());
            t.putInt("level",progress.level());
            t.putLong("xp",progress.xp());
            t.putInt("xp_fraction",progress.fraction());
            t.putInt("goal",BuilderWork.levelGoal(progress.level()));
            t.putString("workerName",br.com.residenciasaldeoes.data.ResidenceData.get(p.level()).residentName(worker));
        }
        var staff=new ListTag();
        var residences=br.com.residenciasaldeoes.data.ResidenceData.get(p.level());
        for(var id:m.station().workers()){
            var entry=new CompoundTag();
            entry.store("id", net.minecraft.core.UUIDUtil.CODEC,id);
            entry.putString("name",residences.residentName(id));
            var progress=br.com.kraftcity.workforce.WorkforceData.get(p.level()).progress(id,Profession.BUILDER.id());
            entry.putInt("level",progress.level());
            entry.putLong("xp",progress.xp());
            entry.putInt("xp_fraction",progress.fraction());
            entry.putInt("goal",BuilderWork.levelGoal(progress.level()));
            staff.add(entry);
        }
        t.put("crew",staff);
        t.putBoolean("vacancy",m.station().canHire()&&p.distanceToSqr(Vec3.atCenterOf(m.pos))<64);
        t.putLong("employment_epoch",Employment.epoch(m.station()));t.putString("status",d.libraryStatus);if(m.selectedSchema!=null)t.store("selectedSchema", net.minecraft.core.UUIDUtil.CODEC,m.selectedSchema);if(m.selectedJob!=null)t.store("selectedJob", net.minecraft.core.UUIDUtil.CODEC,m.selectedJob);
        if(library){var list=new ListTag();for(var b:d.library.values()){var e=new CompoundTag();e.store("id", net.minecraft.core.UUIDUtil.CODEC,b.id);e.putString("name",b.name);e.putLong("size",b.size.asLong());e.putInt("blocks",b.cells.size());e.putString("problem",b.hardProblems.isEmpty()?"":b.hardProblems.get(0));e.putBoolean("unknown",b.hasUnknownBlocks());list.add(e);}t.put("library",list);}
        var jobs=new ListTag();
        for(var j:d.jobs.values()){
            if(j.verified)continue;
            var paper=d.papers.get(j.paper);
            var blueprint=d.blueprint(paper);
            if(blueprint==null)continue;
            var summary=new CompoundTag();
            summary.store("id", net.minecraft.core.UUIDUtil.CODEC,j.id);
            var root=d.root(paper);
            int ordinal=root==null?1:d.placements(root).indexOf(paper)+1;
            int uses=root==null?1:root.uses();
            summary.putString("name",blueprint.name+(uses>1?" · "+ordinal+"/"+uses:""));
            summary.putInt("uses",uses);
            summary.putInt("use",ordinal);
            int completed=root==null?0:(int)d.placements(root).stream()
                .map(use->d.jobs.get(use.job)).filter(java.util.Objects::nonNull).filter(use->use.verified).count();
            summary.putInt("completed",completed);
            summary.putInt("queued",Math.max(0,uses-completed-1));
            summary.putString("status",j.cancelled?"Cancelada"
                :j.paused&&!j.status.equals(BuilderSafety.EVACUATION_STATUS)?"Pausada":j.status);
            var missing=BuilderWork.confirmedShortage(d,j);
            if(missing!=null)summary.putString("missing",missing.item().getDescriptionId());
            summary.putBoolean("replace",j.replace);
            summary.putInt("done",j.done.cardinality());
            summary.putInt("placed",j.placed);
            summary.putInt("total",blueprint.cells.size());
            summary.putInt("pending",blueprint.cells.size()-j.done.cardinality());
            summary.putInt("assigned",(int)j.workers.values().stream().filter(role->role>=0).count());
            summary.putInt("workers",j.paused?0:j.activeCrew.size());
            summary.putBoolean("verified",j.verified);
            summary.putBoolean("paused",j.paused);
            summary.putBoolean("cancelled",j.cancelled);
            summary.putBoolean("canManage",j.owner.equals(p.getUUID()));
            jobs.add(summary);
        }
        t.put("jobs",jobs);
        if(t.equals(m.sentSnapshot))return;
        m.sentSnapshot=t;
        message(p,t);
    }
    public static void sendMaterials(ServerPlayer player,BuilderMenu menu,boolean pending){
        var level=player.level();
        var data=BuilderData.get(level);
        var job=pending?data.jobs.get(menu.selectedJob):null;
        var blueprint=job!=null?data.blueprint(data.papers.get(job.paper)):data.library.get(menu.selectedSchema);
        BuilderData.Paper plan=null;
        if(menu.planMaterials){
            var stack=data.stock.getItem(BuilderData.PLAN);
            if(stack.is(BuilderModule.PAPER.get())&&ItemMetadata.hasData(stack)&&ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
                var paper=data.papers.get(ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                if(paper!=null&&paper.owner.equals(player.getUUID())&&data.fullyPlanned(paper))plan=paper;
            }
            blueprint=data.blueprint(plan);
        }

        var packet=new CompoundTag();
        packet.putString("type","materials");
        packet.putInt("menu",menu.containerId);
        packet.store("station", net.minecraft.core.UUIDUtil.CODEC,menu.stationId);
        packet.putBoolean("pending",pending);
        packet.putBoolean("plan",menu.planMaterials);
        packet.putString("name",blueprint==null?"Selecione um esquema":blueprint.name+(plan!=null?" · "+plan.uses()+" construções":""));
        if(blueprint!=null){
            var totals=job==null?blueprint.plannedMaterials(Blueprint.replacementFor(data)):blueprint.materials;
            Map<net.minecraft.world.item.Item,Integer> remaining=totals;
            if(plan!=null){
                totals=new java.util.LinkedHashMap<>();
                remaining=new java.util.LinkedHashMap<>();
                for(var placement:data.placements(plan)){
                    for(var material:data.blueprint(placement).materials.entrySet())
                        totals.merge(material.getKey(),material.getValue(),Integer::sum);
                    var recorded=placement.plan==null?new CompoundTag():placement.plan.getCompoundOrEmpty("remaining");
                    for(var key:recorded.keySet()){
                        var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(key));
                        if(item!=null)remaining.merge(item,recorded.getIntOr(key, 0),Integer::sum);
                    }
                }
            }
            if(job!=null){
                if(!job.id.equals(menu.requirementsJob)||level.getGameTime()>=menu.refreshRequirements){
                    menu.requirements=BuilderWork.requirements(player.level().getServer().getLevel(job.dimension),job,blueprint);
                    menu.requirementsJob=job.id;
                    menu.refreshRequirements=level.getGameTime()+100;
                }
                remaining=menu.requirements;
            }
            var source=BuilderSupply.available(level,menu.station(),player,remaining);
            packet.put("rows",materialRows(data,totals,remaining,source,BuilderWork.reservedStock(level,data,job)));
        }
        if(!packet.equals(menu.sentMaterials)){
            menu.sentMaterials=packet.copy();
            message(player,packet);
        }
    }

    static ListTag materialRows(BuilderData data,Map<net.minecraft.world.item.Item,Integer> totals,
            Map<net.minecraft.world.item.Item,Integer> remaining,Map<net.minecraft.world.item.Item,Integer> linked,
            Map<net.minecraft.world.item.Item,Integer> reservations){
        var rows=new ListTag();
        for(var entry:totals.entrySet()){
            var item=entry.getKey();
            int count=entry.getValue();
            int needed=remaining.getOrDefault(item,0);
            int stock=BuilderWork.stockCount(data.stock,item);
            int reserved=Math.min(stock,reservations.getOrDefault(item,0));
            int chests=linked.getOrDefault(item,0);
            var row=new CompoundTag();
            row.putString("item",item.getDescriptionId());
            row.putInt("total",count);
            row.putInt("remaining",needed);
            row.putInt("satisfied",Math.max(0,count-needed));
            row.putInt("stock",stock);
            row.putInt("reserved",reserved);
            row.putInt("linked",chests);
            row.putInt("missing",Math.max(0,needed-(stock-reserved)-chests));
            rows.add(row);
        }
        return rows;
    }

    public static void editor(ServerPlayer p,String mode,UUID paper){var t=new CompoundTag();t.putString("type","editor");t.putString("mode",mode);if(paper!=null)t.store("paper", net.minecraft.core.UUIDUtil.CODEC,paper);message(p,t);}
    public static void editorCommand(ServerPlayer player,UUID token,int op,String value){
        if(op>=ENGINEER_SAVE&&op<=ENGINEER_USE)EngineerPaper.command(player,op,value);
        else if(op>=PAPER_SYNC&&op<=PAPER_COORDINATES||op==PAPER_COPY)BuilderDrafts.paperCommand(player,token,op,value);
        else BuilderDrafts.command(player,op,value);
    }
    public static void flight(ServerLevel l,net.minecraft.world.entity.npc.villager.Villager v,BlockPos to,net.minecraft.world.level.block.state.BlockState state,int duration){var direction=new Vec3(to.getX()+.5-v.getX(),0,to.getZ()+.5-v.getZ()).normalize();double hand=Math.sin(v.tickCount*.55)>.0?.28:-.28;var from=v.position().add(direction.scale(.35)).add(direction.z*hand,1.2,-direction.x*hand);var t=new CompoundTag();t.putString("type","flight");t.putInt("entity",v.getId());t.putInt("state",Block.getId(state));t.putLong("target",to.asLong());t.putDouble("x",from.x);t.putDouble("y",from.y);t.putDouble("z",from.z);t.putInt("duration",Math.max(1,duration));t.putLong("time",l.getGameTime());for(var p:l.players())if(p.distanceToSqr(v)<=16384)message(p,t);}
    public static void works(ServerLevel level){
        var data=BuilderData.get(level);
        var workforce=EmploymentData.get(level);
        for(var player:level.players()){
            var packet=new CompoundTag();
            packet.putString("type","works");
            packet.putString("dimension",level.dimension().identifier().toString());
            var jobs=new ListTag();
            for(var job:data.jobs.values()){
                if(!job.dimension.equals(level.dimension())||job.cancelled||job.verified)continue;
                var paper=data.papers.get(job.paper);
                var blueprint=data.blueprint(paper);
                if(blueprint==null)continue;
                var extent=blueprint.transformedSize(job.rotation);
                var center=blueprint.labelCenter(job.origin,job.rotation,job.mirror);
                if(player.distanceToSqr(center)>16384&&player.distanceToSqr(Vec3.atCenterOf(job.origin))>16384)continue;
                var row=new CompoundTag();
                row.store("id", net.minecraft.core.UUIDUtil.CODEC,job.id);
                var root=data.root(paper);
                int ordinal=root==null?1:data.placements(root).indexOf(paper)+1;
                row.putString("name",blueprint.name+(root!=null&&root.uses()>1?" · "+ordinal+"/"+root.uses():""));
                row.putLong("site",job.origin.asLong());
                row.putLong("extent",extent.asLong());
                row.putDouble("labelX",center.x);
                row.putDouble("labelY",center.y);
                row.putDouble("labelZ",center.z);
                row.putLongArray("posts",job.workers.keySet().stream().map(workforce::assigned)
                    .filter(java.util.Objects::nonNull).mapToLong(post->post.pos.asLong()).distinct().toArray());
                row.putInt("done",job.done.cardinality());
                row.putInt("total",blueprint.cells.size());
                var missing=BuilderWork.confirmedShortage(data,job);
                if(missing==null&&!job.status.startsWith("Construindo ")&&!job.status.equals("Obra em andamento."))
                    row.putString("status",job.status);
                var workers=new ListTag();
                var impediment=BuilderWork.impediment(data,job);
                for(var id:job.workers.keySet()){
                        if(!(level.getEntity(id) instanceof net.minecraft.world.entity.npc.villager.Villager villager))continue;
                        var worker=new CompoundTag();
                        worker.putInt("entity",villager.getId());
                        worker.putBoolean("working",!job.paused&&job.activeCrew.contains(id));
                        if(missing!=null&&job.workers.get(id)>=0&&!villager.isNoAi()&&BuilderWork.ownsNavigation(villager)
                                &&job.tasks.values().stream().noneMatch(task->task.worker.equals(id)))
                            worker.putString("missing",missing.item().getDescriptionId());
                        if(!impediment.isEmpty()&&(job.workers.get(id)>=0||job.standBlockedSince.containsKey(id)))
                            worker.putString("impediment",impediment);
                        workers.add(worker);
                }
                row.put("workers",workers);
                jobs.add(row);
            }
            packet.put("jobs",jobs);
            message(player,packet);
        }
    }
    public static void stop(){BuilderDrafts.stop();EngineerPaper.stop();}
}

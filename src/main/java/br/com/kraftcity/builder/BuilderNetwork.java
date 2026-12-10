package br.com.kraftcity.builder;

import br.com.kraftcity.employment.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.api.distmarker.Dist;

public final class BuilderNetwork {
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("residenciasaldeoes","builder"),()->"3","3"::equals,"3"::equals);
    public record Command(int menu,UUID station,int op,String value){
        void encode(FriendlyByteBuf b){b.writeInt(menu);b.writeUUID(station);b.writeInt(op);b.writeUtf(value,256);}
        static Command decode(FriendlyByteBuf b){return new Command(b.readInt(),b.readUUID(),b.readInt(),b.readUtf(256));}
        void handle(Supplier<NetworkEvent.Context> c){var p=c.get().getSender();if(p!=null){if(op>=100)editorCommand(p,op,value);else if(p.containerMenu instanceof BuilderMenu m&&m.containerId==menu&&m.stationId.equals(station)&&m.stillValid(p))menuCommand(p,m,op,value);}c.get().setPacketHandled(true);}
    }
    public record Message(CompoundTag data){void encode(FriendlyByteBuf b){b.writeNbt(data);}static Message decode(FriendlyByteBuf b){var t=b.readNbt();if(t==null)throw new IllegalArgumentException("Empty builder packet");return new Message(t);}void handle(Supplier<NetworkEvent.Context> c){DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->br.com.kraftcity.builder.client.BuilderClient.receive(data));c.get().setPacketHandled(true);}}
    public static void register(){CHANNEL.messageBuilder(Command.class,0,NetworkDirection.PLAY_TO_SERVER).encoder(Command::encode).decoder(Command::decode).consumerMainThread(Command::handle).add();CHANNEL.messageBuilder(Message.class,1,NetworkDirection.PLAY_TO_CLIENT).encoder(Message::encode).decoder(Message::decode).consumerMainThread(Message::handle).add();}
    public static void message(ServerPlayer p,CompoundTag t){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Message(t));}
    public static void notice(ServerPlayer p,String text){p.sendSystemMessage(Component.literal("[KraftCity] "+text));}
    public static void menuCommand(ServerPlayer p,BuilderMenu m,int op,String value){var d=BuilderData.get(p.getLevel());try{switch(op){
        case 0->{var id=UUID.fromString(value);if(d.library.containsKey(id))m.selectedSchema=id;}
        case 1->{
            var blueprint=d.library.get(m.selectedSchema);
            if(blueprint==null)return;
            if(!blueprint.problems.isEmpty()){notice(p,blueprint.problems.get(0));return;}
            if(!d.print(blueprint.id,p.getUUID()))notice(p,"Insira papel vazio, tinta suficiente e libere a saída.");
            else d.papers.get(d.printing).sourceStation=m.stationId;
        }
        case 2->BlueprintLibrary.refresh(p.getLevel());
        case 3->{var stack=d.stock.getItem(BuilderData.PLAN);if(stack.is(BuilderModule.PAPER.get())&&stack.hasTag()&&stack.getTag().hasUUID("KraftCityPaper")){var id=stack.getTag().getUUID("KraftCityPaper");var paper=d.papers.get(id);if(paper!=null&&paper.owner.equals(p.getUUID())){BuilderDrafts.activate(p,m,paper);}}}
        case 4->{var id=UUID.fromString(value);if(d.jobs.containsKey(id))m.selectedJob=id;}
        case 5->{var j=d.jobs.get(m.selectedJob);if(j!=null&&j.owner.equals(p.getUUID())){if(j.cancelled)notice(p,d.resume(j));else{var level=p.getServer().getLevel(j.dimension);if(level!=null&&!j.verified)BuilderWork.pause(level,d,j);}}}
        case 6->{var j=d.jobs.get(m.selectedJob);if(j!=null&&j.owner.equals(p.getUUID())){var level=p.getServer().getLevel(j.dimension);if(level!=null)BuilderWork.cancel(level,d,j);}}
        case 7->m.replace=!m.replace;
        case 8->{var s=m.station();if(s.worker==null){p.closeContainer();WorkBlock.open(p,s,null,true);return;}}
        case 9->{sendMaterials(p,m,value.equals("job"));return;}
        case 10->{br.com.kraftcity.logistics.DiscardBinding.begin(p,m.station());return;}
        case 11->m.recovery=!m.recovery;
        case 12->br.com.kraftcity.logistics.DiscardBinding.unlink(p,m.station());
        case 13->{
            var blueprint=d.library.get(m.selectedSchema);
            if(blueprint==null)return;
            var hit=p.pick(6,0,false);
            var origin=hit instanceof net.minecraft.world.phys.BlockHitResult block&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK
                ?block.getBlockPos().relative(block.getDirection()):p.blockPosition();
            p.closeContainer();
            BuilderDrafts.open(p,blueprint,null,m.stationId,origin);
            return;
        }
        default->{return;}}
    }catch(IllegalArgumentException ignored){}m.sync(p);}
    public static void send(ServerPlayer p,BuilderMenu m,boolean library){var d=BuilderData.get(p.getLevel());var t=new CompoundTag();t.putString("type","menu");t.putInt("menu",m.containerId);t.putUUID("station",m.stationId);t.putInt("ink",d.ink);t.putInt("charge",d.charge);t.putInt("print",d.printTicks);t.putInt("reservedInk",d.printPaid);t.putBoolean("printing",d.printing!=null);t.putBoolean("replace",m.replace);t.putLong("inkAvailable",d.inkAvailable());var plan=d.stock.getItem(BuilderData.PLAN);var planPaper=plan.hasTag()&&plan.getTag().hasUUID("KraftCityPaper")?d.papers.get(plan.getTag().getUUID("KraftCityPaper")):null;t.putBoolean("checkedPlan",planPaper!=null&&planPaper.plan!=null);t.putBoolean("planValid",plan.is(BuilderModule.PAPER.get())&&planPaper!=null&&planPaper.owner.equals(p.getUUID())&&planPaper.confirmed&&planPaper.issued&&planPaper.job==null);t.putBoolean("employed",m.station().worker!=null);t.putBoolean("recovery",m.recovery);
        t.putBoolean("overflow",java.util.stream.IntStream.range(BuilderData.STORAGE,BuilderData.INK).anyMatch(slot->!d.stock.getItem(slot).isEmpty()));
        t.putBoolean("discard",br.com.kraftcity.logistics.DiscardBinding.linked(p.getLevel(),m.station()));if(m.station().worker!=null)t.putInt("level",br.com.kraftcity.industry.IndustrialRules.level(p.getLevel(),m.station()));t.putLong("employment_epoch",Employment.epoch(m.station()));t.putString("status",d.libraryStatus);if(m.selectedSchema!=null)t.putUUID("selectedSchema",m.selectedSchema);if(m.selectedJob!=null)t.putUUID("selectedJob",m.selectedJob);
        if(library){var list=new ListTag();for(var b:d.library.values()){var e=new CompoundTag();e.putUUID("id",b.id);e.putString("name",b.name);e.putLong("size",b.size.asLong());e.putInt("blocks",b.cells.size());e.putString("problem",b.problems.isEmpty()?"":b.problems.get(0));list.add(e);}t.put("library",list);}
        var jobs=new ListTag();
        for(var j:d.jobs.values()){
            var paper=d.papers.get(j.paper);
            var blueprint=d.library.get(paper.schema);
            var summary=new CompoundTag();
            summary.putUUID("id",j.id);
            summary.putString("name",blueprint.name);
            summary.putString("status",j.cancelled?"Cancelada":j.paused?"Pausada":j.status);
            summary.putBoolean("replace",j.replace);
            summary.putInt("done",j.done.cardinality());
            summary.putInt("placed",j.placed);
            summary.putInt("total",blueprint.cells.size());
            summary.putInt("pending",blueprint.cells.size()-j.done.cardinality());
            summary.putInt("assigned",(int)j.workers.values().stream().filter(role->role>=0).count());
            var level=p.getServer().getLevel(j.dimension);
            summary.putInt("workers",level==null||j.paused?0:(int)j.tasks.values().stream()
                .filter(task->task.lastActive>=level.getGameTime()-12
                    &&level.getEntity(task.worker) instanceof net.minecraft.world.entity.npc.Villager worker
                    &&BuilderWork.ownsNavigation(worker)).map(task->task.worker).distinct().count());
            summary.putBoolean("verified",j.verified);
            summary.putBoolean("paused",j.paused);
            summary.putBoolean("cancelled",j.cancelled);
            jobs.add(summary);
        }
        t.put("jobs",jobs);
        message(p,t);
    }
    public static void sendMaterials(ServerPlayer p,BuilderMenu m,boolean pending){var d=BuilderData.get(p.getLevel());var j=pending?d.jobs.get(m.selectedJob):null;var b=j!=null?d.library.get(d.papers.get(j.paper).schema):d.library.get(m.selectedSchema);var t=new CompoundTag();t.putString("type","materials");t.putInt("menu",m.containerId);t.putUUID("station",m.stationId);t.putString("name",b==null?"Selecione um esquema":b.name);var counts=new LinkedHashMap<net.minecraft.world.item.Item,Integer>();
        if(b!=null){if(j==null)counts.putAll(b.materials);else counts.putAll(BuilderWork.requirements(p.getServer().getLevel(j.dimension),j,b));}
        var rows=new ListTag();for(var e:counts.entrySet()){int have=0;for(int i=0;i<BuilderData.STORAGE;i++)if(d.stock.getItem(i).is(e.getKey()))have+=d.stock.getItem(i).getCount();var row=new CompoundTag();row.putString("item",e.getKey().getDescriptionId());row.putInt("total",e.getValue());row.putInt("stock",have);row.putInt("missing",Math.max(0,e.getValue()-have));rows.add(row);}t.put("rows",rows);message(p,t);
    }
    public static void editor(ServerPlayer p,String mode,UUID paper){var t=new CompoundTag();t.putString("type","editor");t.putString("mode",mode);if(paper!=null)t.putUUID("paper",paper);message(p,t);}
    public static void selection(ServerPlayer p,BlockPos a,BlockPos b){var t=new CompoundTag();t.putString("type","selection");t.putLong("a",a.asLong());t.putLong("b",b.asLong());message(p,t);}
    public static void editorCommand(ServerPlayer player,int op,String value){
        var data=player.getPersistentData();
        if(op!=100&&op!=101){BuilderDrafts.command(player,op,value);return;}
        if(!player.getMainHandItem().is(BuilderModule.ENGINEER.get()))return;
        if(op==101){
            data.remove("KCEngineerA");
            data.remove("KCEngineerB");
            BlueprintLibrary.cancel(player.getUUID());
            message(player,selectionClear());
            return;
        }
        if(!data.contains("KCEngineerA")||!data.contains("KCEngineerB")
                ||!data.getString("KCEngineerDim").equals(player.level.dimension().location().toString())){
            notice(player,"Selecione os dois cantos primeiro.");
            return;
        }
        notice(player,BlueprintLibrary.capture(player,BlockPos.of(data.getLong("KCEngineerA")),BlockPos.of(data.getLong("KCEngineerB")),value));
    }
    static CompoundTag selectionClear(){
        var tag=new CompoundTag();
        tag.putString("type","selection_clear");
        return tag;
    }
    public static void flight(ServerLevel l,net.minecraft.world.entity.npc.Villager v,BlockPos to,net.minecraft.world.level.block.state.BlockState state,int duration){var direction=new Vec3(to.getX()+.5-v.getX(),0,to.getZ()+.5-v.getZ()).normalize();double hand=Math.sin(v.tickCount*.55)>.0?.28:-.28;var from=v.position().add(direction.scale(.35)).add(direction.z*hand,1.2,-direction.x*hand);var t=new CompoundTag();t.putString("type","flight");t.putInt("entity",v.getId());t.putInt("state",Block.getId(state));t.putLong("target",to.asLong());t.putDouble("x",from.x);t.putDouble("y",from.y);t.putDouble("z",from.z);t.putInt("duration",Math.max(1,duration));t.putLong("time",l.getGameTime());for(var p:l.players())if(p.distanceToSqr(v)<=16384)message(p,t);}
    public static void works(ServerLevel l){var d=BuilderData.get(l);for(var p:l.players()){var t=new CompoundTag();t.putString("type","works");var list=new ListTag();for(var j:d.jobs.values())if(j.dimension.equals(l.dimension())&&!j.cancelled&&p.distanceToSqr(Vec3.atCenterOf(j.origin))<=16384){var b=d.library.get(d.papers.get(j.paper).schema);var e=new CompoundTag();e.putUUID("id",j.id);e.putString("name",b.name);e.putLong("origin",j.origin.above(b.size.getY()+2).asLong());var extent=j.rotation%2==0?b.size:new BlockPos(b.size.getZ(),b.size.getY(),b.size.getX());e.putLong("site",j.origin.asLong());e.putLong("extent",extent.asLong());
            var workforce=EmploymentData.get(l);e.putLongArray("posts",j.workers.keySet().stream().map(workforce::assigned)
                .filter(java.util.Objects::nonNull).mapToLong(post->post.pos.asLong()).distinct().toArray());e.putInt("done",j.done.cardinality());e.putInt("total",b.cells.size());var workers=new ListTag();for(var task:j.tasks.values())if(l.getEntity(task.worker) instanceof net.minecraft.world.entity.npc.Villager v){var w=new CompoundTag();w.putInt("entity",v.getId());w.putBoolean("working",!j.paused&&task.lastActive>=l.getGameTime()-12&&BuilderWork.ownsNavigation(v));workers.add(w);}e.put("workers",workers);list.add(e);}t.put("jobs",list);message(p,t);}}
    public static void stop(){BuilderDrafts.stop();}
}

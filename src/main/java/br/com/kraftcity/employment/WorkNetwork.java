package br.com.kraftcity.employment;

import net.neoforged.neoforge.network.PacketDistributor;

import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.network.codec.StreamCodec;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.commerce.SpecialtyWork;
import br.com.kraftcity.commerce.CommercialWork;

import br.com.kraftcity.workforce.WorkforceData;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class WorkNetwork {

    public record Candidate(UUID id, String name, long professionalLevels) {
        public int level(Profession job) { return job == null ? 0 : levelAt(job.ordinal()); }
        public int level(br.com.kraftcity.military.MilitaryRole role) {
            return levelAt(Profession.values().length + role.ordinal());
        }
        private int levelAt(int index) { return (int) (professionalLevels >>> (index * 3) & 7); }
    }

    private static Candidate candidate(UUID worker, String name, Profession.Sector sector, WorkforceData workforce) {
        long levels = 0;
        var jobs = Profession.values();
        if (sector == Profession.Sector.MILITARY) {
            for (var role : br.com.kraftcity.military.MilitaryRole.values())
                levels |= (long) Math.clamp(workforce.progress(worker, role.historyKey()).level(), 0, 5)
                        << ((jobs.length + role.ordinal()) * 3);
        } else {
            for (var job : jobs) if (job.sector == sector)
                levels |= (long) Math.clamp(workforce.progress(worker, job.id()).level(), 0, 5) << (job.ordinal() * 3);
        }
        return new Candidate(worker, name, levels);
    }
    public record Hire(int menu,UUID station,UUID worker,int profession) implements CustomPacketPayload {
        public static final Type<Hire> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/hire"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeVarInt(menu);b.writeUUID(station);b.writeUUID(worker);b.writeInt(profession);}
        static Hire decode(FriendlyByteBuf b){return new Hire(b.readVarInt(),b.readUUID(),b.readUUID(),b.readInt());}
        void handle(IPayloadContext ctx){var p=br.com.kraftcity.core.KraftNetworking.sender(ctx);
            if(p!=null&&p.containerMenu instanceof WorkMenu m&&m.containerId==menu&&m.stationId.equals(station)){
                if(profession==-2)m.openHiring(p);else if(profession==-3)m.recoverBalance(p);else m.openPayment(p,worker,profession);
            }

        }
    }
    public record Dismiss(int menu,UUID station,long epoch) implements CustomPacketPayload {
        public static final Type<Dismiss> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/dismiss"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeVarInt(menu);b.writeUUID(station);b.writeLong(epoch);}
        static Dismiss decode(FriendlyByteBuf b){return new Dismiss(b.readVarInt(),b.readUUID(),b.readLong());}
        void handle(IPayloadContext ctx){
            var player=br.com.kraftcity.core.KraftNetworking.sender(ctx);
            if(player!=null&&player.containerMenu.containerId==menu&&player.containerMenu.stillValid(player)){
                var current=player.containerMenu;
                EmploymentData.Station target=null;
                if(current instanceof WorkMenu work&&!work.hiring&&work.stationId.equals(station))target=work.station();
                if(current instanceof br.com.kraftcity.builder.BuilderMenu builder&&builder.stationId.equals(station))target=builder.station();
                if(current instanceof br.com.kraftcity.military.SoldierMenu soldier&&soldier.stationId.equals(station))target=soldier.station();
                UUID worker=current instanceof br.com.kraftcity.builder.BuilderMenu builder?builder.selectedWorker:
                    target==null?null:target.worker;
                if(target!=null&&Employment.dismissWorker(player,target,epoch,viaWorker(current),worker)){
                    player.closeContainer();
                    if(player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target.pos))<64)WorkBlock.open(player,target);
                }
            }

        }
    }
    public record Snapshot(int menu,UUID station,List<Candidate> candidates,int cost,String worker,boolean employed,long epoch,int level,long xp,int size,boolean preview,boolean paymentBalance,int elapsed,int duration,long heat,String operationStatus,String status,boolean discardLinked,boolean collectorSourceLinked,List<SpecialtyWork.IngredientQuota> quotas,int grillMeatToday,long herdQuotas) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/snapshot"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeVarInt(menu);b.writeUUID(station);b.writeVarInt(candidates.size());for(var c:candidates){b.writeUUID(c.id);b.writeUtf(c.name,128);b.writeLong(c.professionalLevels);}b.writeInt(cost);b.writeUtf(worker,128);b.writeBoolean(employed);b.writeLong(epoch);b.writeInt(level);b.writeLong(xp);b.writeInt(size);b.writeBoolean(preview);b.writeBoolean(paymentBalance);b.writeInt(elapsed);b.writeInt(duration);b.writeLong(heat);b.writeUtf(operationStatus,256);b.writeUtf(status,256);b.writeBoolean(discardLinked);b.writeBoolean(collectorSourceLinked);
            b.writeVarInt(quotas.size());
            for (var quota : quotas) {
                b.writeIdentifier(quota.item());
                b.writeVarInt(quota.used());
                b.writeVarInt(quota.limit());
            }
            b.writeVarInt(grillMeatToday);
            b.writeVarLong(herdQuotas);
        }
        static Snapshot decode(FriendlyByteBuf b){int menu=b.readVarInt();UUID id=b.readUUID();int count=b.readVarInt();if(count<0||count>65536)throw new IllegalArgumentException("Candidate snapshot too large");var list=new ArrayList<Candidate>();for(int i=0;i<count;i++)list.add(new Candidate(b.readUUID(),b.readUtf(128),b.readLong()));return new Snapshot(menu,id,List.copyOf(list),b.readInt(),b.readUtf(128),b.readBoolean(),b.readLong(),b.readInt(),b.readLong(),b.readInt(),b.readBoolean(),b.readBoolean(),b.readInt(),b.readInt(),b.readLong(),b.readUtf(256),b.readUtf(256),b.readBoolean(),b.readBoolean(),readQuotas(b),b.readVarInt(),b.readVarLong());}
        private static List<SpecialtyWork.IngredientQuota> readQuotas(FriendlyByteBuf b){
            int count=b.readVarInt();
            if(count<0||count>256)throw new IllegalArgumentException("Ingredient quota snapshot too large");
            var quotas=new ArrayList<SpecialtyWork.IngredientQuota>(count);
            for(int index=0;index<count;index++)
                quotas.add(new SpecialtyWork.IngredientQuota(b.readIdentifier(),b.readVarInt(),b.readVarInt()));
            return List.copyOf(quotas);
        }
        void handle(IPayloadContext ctx){br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.employment.client.WorkScreen.receive(this));}
    }
    public record Activity(int entity,UUID worker,Profession profession,boolean working,boolean producing,
                           boolean floating,net.minecraft.world.item.ItemStack stowed,String militaryLabel) implements CustomPacketPayload {
        public static final Type<Activity> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/activity"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){
            b.writeVarInt(entity);b.writeUUID(worker);b.writeEnum(profession);b.writeBoolean(working);
            b.writeBoolean(producing);b.writeBoolean(floating);
            net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode((net.minecraft.network.RegistryFriendlyByteBuf)b,stowed);
            b.writeUtf(militaryLabel, 16);
        }
        static Activity decode(FriendlyByteBuf b){
            return new Activity(b.readVarInt(),b.readUUID(),b.readEnum(Profession.class),b.readBoolean(),
                    b.readBoolean(),b.readBoolean(),net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.decode((net.minecraft.network.RegistryFriendlyByteBuf)b),
                    b.readUtf(16));
        }
        void handle(IPayloadContext c){
            br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.employment.client.WorkerPose.receive(
                    entity,worker,profession,working,producing,floating,stowed,militaryLabel));

        }
    }
    public record Upgrade(int menu,UUID station) implements CustomPacketPayload {
        public static final Type<Upgrade> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/upgrade"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf data){data.writeVarInt(menu);data.writeUUID(station);}
        static Upgrade decode(FriendlyByteBuf data){return new Upgrade(data.readVarInt(),data.readUUID());}
        void handle(IPayloadContext ctx){
            var player=br.com.kraftcity.core.KraftNetworking.sender(ctx);
            if(player!=null&&player.containerMenu.containerId==menu){
                var current=player.containerMenu;
                if(!current.stillValid(player)){
                    if(current instanceof br.com.kraftcity.builder.BuilderMenu builder&&builder.stationId.equals(station))
                        LevelPaymentMenu.feedback(player,"O posto do Construtor está inacessível ou o vínculo mudou.");

                    return;
                }
                EmploymentData.Station post=null;
                if(current instanceof WorkMenu work&&!work.hiring&&work.stationId.equals(station))post=work.station();
                if(current instanceof br.com.kraftcity.military.SoldierMenu soldier&&soldier.stationId.equals(station))post=soldier.station();
                if(current instanceof br.com.kraftcity.builder.BuilderMenu builder&&builder.stationId.equals(station))post=builder.station();
                UUID selected=current instanceof br.com.kraftcity.builder.BuilderMenu builder?builder.selectedWorker:
                    post==null?null:post.worker;
                if(post!=null&&post.hasWorker(selected))
                    LevelPaymentMenu.open(player,post,selected,post.profession,LevelPaymentMenu.level(post,player,selected),viaWorker(current));
                else if(current instanceof br.com.kraftcity.builder.BuilderMenu builder&&builder.stationId.equals(station))
                    LevelPaymentMenu.feedback(player,"O posto não tem um Construtor vinculado.");
            }

        }
    }
    public record Appearance(int menu,UUID station) implements CustomPacketPayload {
        public static final Type<Appearance> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/appearance"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf data){data.writeVarInt(menu);data.writeUUID(station);}
        static Appearance decode(FriendlyByteBuf data){return new Appearance(data.readVarInt(),data.readUUID());}
        void handle(IPayloadContext ctx){
            var player=br.com.kraftcity.core.KraftNetworking.sender(ctx);
            if(player!=null&&player.containerMenu.containerId==menu&&player.containerMenu.stillValid(player)){
                var current=player.containerMenu;
                EmploymentData.Station post=null;
                if(current instanceof WorkMenu work&&!work.hiring&&work.stationId.equals(station))post=work.station();
                if(current instanceof br.com.kraftcity.military.SoldierMenu soldier&&soldier.stationId.equals(station))post=soldier.station();
                if(current instanceof br.com.kraftcity.builder.BuilderMenu builder&&builder.stationId.equals(station))post=builder.station();
                if(post!=null){
                    UUID selected=current instanceof br.com.kraftcity.builder.BuilderMenu builder?builder.selectedWorker:post.worker;
                    br.com.residenciasaldeoes.menu.AnchorMenu.openWorkAppearance(player,post,viaWorker(current),selected);
                }
            }

        }
    }
    public static void manageBuilder(ServerPlayer player,br.com.kraftcity.builder.BuilderMenu menu,
                                     UUID worker,int action,long epoch){
        if(player.containerMenu!=menu||!menu.stillValid(player)||!menu.getCarried().isEmpty())return;
        var post=menu.station();
        if(!post.hasWorker(worker))return;
        switch(action){
            case 19->LevelPaymentMenu.open(player,post,worker,Profession.BUILDER,LevelPaymentMenu.level(post,player,worker),menu.viaWorker());
            case 20->br.com.residenciasaldeoes.menu.AnchorMenu.openWorkAppearance(player,post,menu.viaWorker(),worker);
            case 21->{
                if(Employment.dismissWorker(player,post,epoch,menu.viaWorker(),worker)
                        &&!menu.stillValid(player)){
                    if(player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(post.pos))<64)
                        br.com.kraftcity.builder.BuilderMenu.open(player,post,null,post.worker,false,menu.page);
                    else player.closeContainer();
                }
            }
            default->{}
        }
    }

    private static UUID viaWorker(net.minecraft.world.inventory.AbstractContainerMenu menu){
        if(menu instanceof WorkMenu work)return work.viaWorker();
        if(menu instanceof br.com.kraftcity.military.SoldierMenu soldier)return soldier.viaWorker();
        if(menu instanceof br.com.kraftcity.builder.BuilderMenu builder)return builder.viaWorker();
        return null;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("42");
        WorkerLocator.register(registrar);
        registrar.playToServer(Appearance.TYPE, StreamCodec.ofMember(Appearance::encode, Appearance::decode), Appearance::handle);
        registrar.playToServer(Upgrade.TYPE, StreamCodec.ofMember(Upgrade::encode, Upgrade::decode), Upgrade::handle);
        registrar.playToClient(Activity.TYPE, StreamCodec.ofMember(Activity::encode, Activity::decode), Activity::handle);
        registrar.playToServer(Dismiss.TYPE, StreamCodec.ofMember(Dismiss::encode, Dismiss::decode), Dismiss::handle);
        registrar.playToServer(Hire.TYPE, StreamCodec.ofMember(Hire::encode, Hire::decode), Hire::handle);
        registrar.playToClient(Snapshot.TYPE, StreamCodec.ofMember(Snapshot::encode, Snapshot::decode), Snapshot::handle);
    }
    public static void send(ServerPlayer p,WorkMenu menu,String status){
        var s=menu.station();if(s==null)return;var home=br.com.residenciasaldeoes.data.ResidenceData.get(p.level());
        var workforce=WorkforceData.get(p.level());
        var candidates = menu.hiring ? Employment.candidates(p.level()).stream()
                .map(v -> candidate(v.getUUID(), home.residentName(v.getUUID()), s.sector, workforce))
                .toList() : List.<Candidate>of();
        var progress=s.worker!=null&&s.profession!=null?br.com.kraftcity.workforce.WorkforceData.get(p.level()).progress(s.worker,s.profession.id()):new br.com.kraftcity.workforce.WorkforceData.Progress(0,0);
        String operationStatus=s.commerce.getStringOr("status", "");
        boolean bakery=s.profession==Profession.BAKER;
        int elapsed=bakery?BakerWork.displayedProgress(s):s.commerce.getIntOr("elapsed", 0);
        int level=s.worker!=null?br.com.kraftcity.industry.IndustrialRules.level(p.level(),s):progress.level();
        int duration=s.sector==Profession.Sector.COMMERCIAL?BakerWork.RECIPE_TICKS:CommercialWork.duration(level);
        if(s.profession==Profession.MINER){
            operationStatus=s.industry.getStringOr("mining_status", "");
        }else if(s.profession==Profession.FISHERMAN){
            duration=br.com.kraftcity.industry.FishermanWork.duration(level);
            elapsed=br.com.kraftcity.industry.FishermanWork.displayedElapsed(s,duration);
        }else if(s.profession==Profession.BEEKEEPER){
            operationStatus=br.com.kraftcity.industry.ApiaryWork.populationLabel(p.level(),s);
        }else if(s.profession==Profession.AQUARIST){
            operationStatus=br.com.kraftcity.aquarium.AquaristWork.status(s);
        }else if(s.profession==Profession.WOLF_TRAINER){
            operationStatus=br.com.kraftcity.industry.WolfTrainerWork.populationLabel(p.level(),s);
        }else if(br.com.kraftcity.industry.IndustrialRules.husbandry(s.profession)){
            int capacity=br.com.kraftcity.industry.IndustrialRules.husbandryCapacity(br.com.kraftcity.industry.IndustrialRules.size(p.level(),s));
            operationStatus="Animais "+br.com.kraftcity.industry.ButcherWork.recordedAnimalCount(s)+"/"+capacity;
        }
        if(bakery && s.worker!=null && p.level().getEntity(s.worker) instanceof net.minecraft.world.entity.npc.villager.Villager baker){
            int limit=BakerWork.wheatLimit(level);
            int collected=BakerWork.collected(p.level(),baker);
            operationStatus="Trigo hoje: "+collected+"/"+limit+" (restam "+Math.max(0,limit-collected)+") · "+operationStatus;
        }
        var worker=s.worker!=null&&p.level().getEntity(s.worker) instanceof net.minecraft.world.entity.npc.villager.Villager v?v:null;
        var quotas=SpecialtyWork.visibleQuotas(p.level(),s,worker);
        int meatToday=s.profession==Profession.GRILL_COOK?SpecialtyWork.grillMeatToday(p.level(),worker):0;
        PacketDistributor.sendToPlayer(p, new Snapshot(menu.containerId,s.id,candidates,EmploymentConfig.cost(s.sector),s.worker==null?"Sem trabalhador":menu.fieldLayout?workerName(p,s,home):home.residentName(s.worker),s.worker!=null,Employment.epoch(s),level,progress.xp(),(s.profession==Profession.MINER?br.com.kraftcity.industry.MinerWork.selectedSize(s):br.com.kraftcity.industry.IndustrialRules.size(p.level(),s)),br.com.kraftcity.logistics.LimitViews.mode(s)==br.com.kraftcity.logistics.LimitViews.Mode.AREA,menu.fieldLayout&&s.getItem(EmploymentData.PAYMENT).is(net.minecraft.world.item.Items.EMERALD),elapsed,duration,s.commerce.getLongOr("heat", 0L),operationStatus,status,br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(s.profession)&&br.com.kraftcity.logistics.DiscardBinding.linked(p.level(),s),br.com.kraftcity.logistics.DiscardBinding.sourceLinked(p.level(),s),quotas,meatToday,br.com.kraftcity.industry.HerdQuotas.packed(s)));
    }
    private static String workerName(ServerPlayer player,EmploymentData.Station station,br.com.residenciasaldeoes.data.ResidenceData home){
        var entity=player.level().getEntity(station.worker);
        var custom=entity==null?null:entity.getCustomName();
        String name=custom==null?home.residentName(station.worker):custom.getString();
        return name.length()<=128?name:name.substring(0,Character.isHighSurrogate(name.charAt(127))?127:128);
    }
    private WorkNetwork(){}
}

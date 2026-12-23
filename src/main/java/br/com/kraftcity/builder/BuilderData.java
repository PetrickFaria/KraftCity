package br.com.kraftcity.builder;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.persistence.ItemStackNbt;
import br.com.kraftcity.persistence.KraftSavedData;
import com.mojang.serialization.DynamicOps;
import br.com.kraftcity.persistence.ItemMetadata;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** One server-wide authority; station tokens never contain any of this storage. */
public final class BuilderData extends SavedData {
    public static final String NAME="kraftcity_builder";
    public static final SavedDataType<BuilderData> TYPE = KraftSavedData.registryType(
            NAME, BuilderData::new, BuilderData::load, BuilderData::save);
    public static final int STORAGE=27;
    public static final int MAX_CHARGE=1_000, CHARGE_PER_EMERALD=500;
    public static final int MAX_INK=1_000, INK_PER_SAC=250;
    private static final int PREVIOUS_MAX_CHARGE=500, DATA_SCHEMA=2;
    public static final int INK=27,EMERALDS=28,BLANK=29,OUTPUT=30,PLAN=31;
    private final br.com.kraftcity.employment.ProfessionalInventoryOrder stockOrder=new br.com.kraftcity.employment.ProfessionalInventoryOrder();
    public final SimpleContainer stock=new SimpleContainer(32){
        @Override public void setChanged(){super.setChanged();stockOrder.changed();BuilderData.this.setDirty();}
    };
    private static final class WorkerStock extends SimpleContainer {
        private final BuilderData data;
        private final br.com.kraftcity.employment.ProfessionalInventoryOrder order=new br.com.kraftcity.employment.ProfessionalInventoryOrder();
        private WorkerStock(BuilderData data){super(STORAGE);this.data=data;}
        @Override public void setChanged(){super.setChanged();order.changed();data.setDirty();}
    }
    private final Map<UUID,WorkerStock> personalStock=new LinkedHashMap<>();

    public SimpleContainer personalStock(UUID worker){
        return personalStock.computeIfAbsent(worker,id->new WorkerStock(this));
    }
    void organizeStorage(net.minecraft.server.MinecraftServer server){
        if(!br.com.kraftcity.employment.ProfessionalInventoryOrder.isBeingViewed(server,stock))stockOrder.organize(stock,STORAGE);
        for(var inventory:personalStock.values())if(!inventory.isEmpty()
                &&!br.com.kraftcity.employment.ProfessionalInventoryOrder.isBeingViewed(server,inventory))
            inventory.order.organize(inventory,STORAGE);
    }
    public final Map<UUID,Blueprint> library=new LinkedHashMap<>();
    public final Map<UUID,Paper> papers=new LinkedHashMap<>();
    public final Map<UUID,Job> jobs=new LinkedHashMap<>();
    private final Set<UUID> paperReturns=new LinkedHashSet<>();
    private int storedInkSacs;
    public int ink,charge;public UUID printing;public int printTicks,printPaid;public String libraryStatus="Biblioteca pronta.";
    public static final class Paper {
        public static final int MAX_USES=9;
        public final UUID id,schema,owner;public boolean confirmed,issued,positioned;public ResourceKey<Level> dimension=Level.OVERWORLD;public BlockPos origin=BlockPos.ZERO;public int rotation,mirror;public UUID job,sourceStation;public CompoundTag plan;
        boolean heldForReturn,recycled;
        UUID parent;
        final List<UUID> copies=new ArrayList<>();
        final Set<UUID> approvedOverlaps=new LinkedHashSet<>();
        int editing;
        public int uses(){return 1+copies.size();}
        UUID itemId(){return parent==null?id:parent;}
        net.minecraft.world.level.block.Block replacement;
        Set<BlockPos> replacementPositions=Set.of();
        private Blueprint cachedSource, adapted;
        public Direction reference=Direction.SOUTH, front=Direction.NORTH;
        public Paper(UUID id,UUID schema,UUID owner){this.id=id;this.schema=schema;this.owner=owner;}
    }
    public static final class Task {
        public int index,elapsed;public UUID worker;public long flightAt=-1,lastActive=-100;
        public long presentAt=Long.MIN_VALUE;
        public Task(int index,UUID worker){this.index=index;this.worker=worker;}
    }
    record Missing(int cell,Item item,int amount) {}

    public static final class Job {
        public final UUID id,paper,owner;public final ResourceKey<Level> dimension;public final BlockPos origin;public final int rotation,mirror;public final Direction front;public final boolean replace;
        final Map<BlockPos,net.minecraft.world.level.block.state.BlockState> approved;
        public boolean paused,cancelled,verified;public int cursor,placed;
        boolean prepared;
        transient net.minecraft.world.phys.AABB safetyArea;
        transient int reconcileCursor=-1,completionCursor;
        final Map<Integer,Integer> suspended=new LinkedHashMap<>();
        final Map<Integer,Long> retry=new HashMap<>();
        final Map<UUID,BlockPos> stands=new LinkedHashMap<>();
        final Map<UUID,Long> standRetry=new HashMap<>();
        final Map<UUID,Long> standBlockedSince=new HashMap<>();
        final Set<Item> shortage=new LinkedHashSet<>();
        final Map<Item,Integer> notified=new LinkedHashMap<>();
        int[] order;
        int orderStart;
        int nextCell=-1;
        transient int storageBlocked=-1;
        transient UUID supplyTrip;
        transient List<Integer> sequence;
        transient BuilderSupport.Search support;
        Missing blocked;
        enum SupplyStatus { UNCHECKED, FETCHING, BLOCKED, MISSING }
        transient Missing checkedSupply;
        transient SupplyStatus supplyStatus=SupplyStatus.UNCHECKED;
        transient long nextSupplyCheck;
        boolean materialBlocked;
        boolean needsCharge;
        int crewWork=-1;
        final Map<UUID,Integer> crewCredit=new LinkedHashMap<>();
        final Set<UUID> activeCrew=new LinkedHashSet<>();
        long nextRecruit,nextMaterialCheck;
        long lastPlacementAt=-1;
        String diagnostic="";
        Map<Item,Integer> materialNeeds=Map.of();public final BitSet done=new BitSet(),credits=new BitSet();
        final BitSet creditedPlacements=new BitSet();
        public final Map<UUID,Integer> workers=new LinkedHashMap<>();public final Map<Integer,Task> tasks=new LinkedHashMap<>();
        public String status="Convocando Construtores.";String reportedImpediment="";
        public BlockPos standingPosition(UUID worker){return stands.get(worker);}
        public Job(UUID id,Paper p,boolean replace){this.id=id;paper=p.id;owner=p.owner;dimension=p.dimension;origin=p.origin;rotation=p.rotation;mirror=p.mirror;front=p.front;approved=BuilderPlanning.approved(p.plan);this.replace=replace&&!approved.isEmpty();}
    }
    public static BuilderData get(ServerLevel l){return KraftSavedData.get(l.getServer().overworld(), TYPE);}
    boolean addBlueprint(Blueprint blueprint){
        if(library.size()>=BuilderModule.MAX_FILES.get()||library.containsKey(blueprint.id)
                ||library.values().stream().anyMatch(existing->existing.digest.equals(blueprint.digest))
                ||library.values().stream().mapToLong(existing->existing.cells.size()).sum()+blueprint.cells.size()>BuilderModule.LIBRARY_BLOCKS.get())return false;
        library.put(blueprint.id,blueprint);
        setDirty();
        return true;
    }
    Blueprint blueprint(Paper paper){
        if(paper==null)return null;
        var blueprint=library.get(paper.schema);
        if(blueprint==null||paper.replacement==null)return blueprint;
        if(paper.cachedSource!=blueprint){
            paper.cachedSource=blueprint;
            paper.adapted=blueprint.withReplacement(paper.replacement,paper.replacementPositions);
        }
        return paper.adapted;
    }

    Paper root(Paper paper){return paper.parent==null?paper:papers.get(paper.parent);}

    public List<Paper> placements(Paper root){
        var placements=new ArrayList<Paper>(root.uses());
        placements.add(root);
        for(var id:root.copies){
            var copy=papers.get(id);
            if(copy!=null&&root.id.equals(copy.parent))placements.add(copy);
        }
        return placements;
    }

    boolean fullyPlanned(Paper paper){
        var placements=placements(paper);
        return placements.size()==paper.uses()&&placements.stream().allMatch(p->p.confirmed);
    }

    Job activeJob(br.com.kraftcity.employment.EmploymentData.Station station){
        for(var job:jobs.values()){
            if(job.cancelled||job.verified||!station.dimension.equals(job.dimension))continue;
            var paper=papers.get(job.paper);
            if(paper!=null&&station.id.equals(paper.sourceStation))return job;
            for(var worker:station.workers())if(job.workers.getOrDefault(worker,-1)>=0)return job;
        }
        return null;
    }

    public void refill(){
        refillInk();
        var emeralds=stock.getItem(EMERALDS);
        if(!emeralds.is(Items.EMERALD))return;
        int added=Math.min(emeralds.getCount(),(MAX_CHARGE-charge)/CHARGE_PER_EMERALD);
        if(added<=0)return;
        stock.removeItem(EMERALDS,added);
        charge+=added*CHARGE_PER_EMERALD;
        setDirty();
    }

    private void refillInk(){
        int added=(int)Math.min(availableSacs(),(MAX_INK-ink)/INK_PER_SAC);
        if(added<=0)return;
        consumeSacs(added);
        ink+=added*INK_PER_SAC;
        setDirty();
    }

    public int storedInkSacs(){return storedInkSacs;}

    public void storeInkSacs(){
        var stack=stock.getItem(INK);
        if(!stack.is(Items.INK_SAC)||ItemMetadata.hasData(stack))return;
        int amount=Math.min(stack.getCount(),Integer.MAX_VALUE-storedInkSacs);
        if(amount<=0)return;
        stock.removeItem(INK,amount);
        storedInkSacs+=amount;
        setDirty();
    }

    public void withdrawInkSacs(net.minecraft.world.entity.player.Inventory inventory){
        int amount=Math.min(storedInkSacs,Items.INK_SAC.getDefaultInstance().getMaxStackSize());
        if(amount==0)return;
        var stack=new ItemStack(Items.INK_SAC,amount);
        var remaining=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(
            new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(inventory),stack,false);
        storedInkSacs-=amount-remaining.getCount();
        setDirty();
    }

    private long availableSacs(){
        var slot=stock.getItem(INK);
        return (long)storedInkSacs+(slot.is(Items.INK_SAC)?slot.getCount():0);
    }

    private void consumeSacs(int amount){
        var slot=stock.getItem(INK);
        int fromSlot=slot.is(Items.INK_SAC)?Math.min(amount,slot.getCount()):0;
        if(fromSlot>0)stock.removeItem(INK,fromSlot);
        storedInkSacs-=amount-fromSlot;
    }

    public long inkAvailable(){
        return ink+availableSacs()*INK_PER_SAC;
    }

    public boolean spendInk(int amount){
        if(amount<0||inkAvailable()<amount)return false;
        if(amount>ink){
            int sacs=1+(amount-ink-1)/INK_PER_SAC;
            consumeSacs(sacs);
            ink=(int)(ink+(long)sacs*INK_PER_SAC-amount);
        }else{
            ink-=amount;
        }
        setDirty();
        return true;
    }

    public boolean print(UUID schema,UUID owner){return print(schema,owner,null);}
    boolean print(UUID schema,UUID owner,net.minecraft.world.level.block.Block replacement){
        return print(schema,owner,replacement,1);
    }
    public boolean print(UUID schema,UUID owner,net.minecraft.world.level.block.Block replacement,int uses){
        var bp=library.get(schema);
        if(uses<1||uses>Paper.MAX_USES||bp==null||!bp.hardProblems.isEmpty()
                ||bp.hasUnknownBlocks()&&!Blueprint.canReplaceWith(replacement)||printing!=null
                ||!stock.getItem(BLANK).is(BuilderModule.BLANK.get())||!stock.getItem(OUTPUT).isEmpty())return false;
        int cost=uses*bp.cells.size();
        if(!spendInk(cost))return false;
        var paper=new Paper(UUID.randomUUID(),schema,owner);
        paper.replacement=replacement;
        if(replacement!=null)paper.replacementPositions=Set.copyOf(bp.unknownPositions());
        papers.put(paper.id,paper);
        for(int i=1;i<uses;i++){
            var copy=new Paper(UUID.randomUUID(),schema,owner);
            copy.parent=paper.id;
            copy.replacement=replacement;
            copy.replacementPositions=paper.replacementPositions;
            paper.copies.add(copy.id);
            papers.put(copy.id,copy);
        }
        printing=paper.id;printTicks=0;printPaid=cost;
        stock.removeItem(BLANK,1);setDirty();return true;
    }

    public void printTick(){
        refill();
        if(printing==null)return;
        var paper=papers.get(printing);
        var blueprint=paper==null?null:library.get(paper.schema);
        if(blueprint==null){
            libraryStatus="Gravação suspensa: referência ausente.";
            return;
        }
        int cost=paper.uses()*blueprint.cells.size();
        int reserve=(int)Math.min(inkAvailable(),cost-printPaid);
        if(reserve>0){
            spendInk(reserve);
            printPaid+=reserve;
        }
        setDirty();
        if(printPaid<cost){
            libraryStatus="Gravação pausada: reponha tinta ("+printPaid+"/"+cost+").";
            return;
        }
        if(++printTicks<100)return;
        printTicks=100;
        if(!stock.getItem(OUTPUT).isEmpty()){
            libraryStatus="Gravação aguardando saída livre.";
            return;
        }
        for(var placement:placements(paper)){
            placement.issued=true;
            placement.sourceStation=paper.sourceStation;
        }
        var item=new ItemStack(BuilderModule.PAPER.get());
        ItemMetadata.update(item, tag -> {
            tag.store("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC, paper.id);
            tag.putInt("Uses", paper.uses());
            tag.putString("BlueprintName", blueprint.name);
        });
        stock.setItem(OUTPUT,item);
        printing=null;
        printTicks=0;
        printPaid=0;
    }

    public String start(UUID paper,boolean replace){
        var p=papers.get(paper);
        if(p==null||p.parent!=null||!fullyPlanned(p))return "Confirme todas as posições do papel antes de iniciar.";
        if(p.uses()>1&&!BuilderDrafts.isPaper(stock.getItem(PLAN),p))return "Insira o papel original no posto.";
        var placements=placements(p);
        for(int i=0;i<placements.size();i++){
            var first=placements.get(i);
            if(!p.dimension.equals(first.dimension))return "As construções do papel devem ficar na mesma dimensão.";
            if(blueprint(first)==null)return "Esquema indisponível.";
            var region=BuilderDrafts.region(first.origin,blueprint(first),first.rotation);
            for(int j=0;j<i;j++){
                var second=placements.get(j);
                if(region.intersects(BuilderDrafts.region(second.origin,blueprint(second),second.rotation))
                        &&(blueprint(first).contentArea(first.origin,first.rotation,first.mirror)
                            .intersects(blueprint(second).contentArea(second.origin,second.rotation,second.mirror))
                            ||!first.approvedOverlaps.contains(second.id)&&!second.approvedOverlaps.contains(first.id)))
                    return "Construções "+(j+1)+" e "+(i+1)+" se sobrepõem.";
            }
            if(occupiedByOtherQueue(first))return "Outra obra ativa reserva a região da construção "+(i+1)+".";
        }
        return startPlacement(p,replace);
    }

    private String startPlacement(Paper paper,boolean replace){
        var blueprint=blueprint(paper);
        if(!paper.issued||!paper.confirmed||paper.job!=null||blueprint==null)return "Papel inválido ou já utilizado.";
        if(!blueprint.problems.isEmpty())return blueprint.problems.get(0);
        if(jobs.values().stream().filter(job->!job.cancelled&&!job.verified).count()>=BuilderModule.MAX_JOBS.get())
            return "Limite de obras ativas.";
        if(occupiedByOtherQueue(paper))return "Outra obra ativa ocupa esta região.";
        var job=new Job(UUID.randomUUID(),paper,replace);
        paper.job=job.id;
        jobs.put(job.id,job);
        if(paper.parent==null&&BuilderDrafts.isPaper(stock.getItem(PLAN),paper)){
            paper.heldForReturn=true;
            stock.removeItem(PLAN,1);
        }
        BuilderSafety.invalidate();
        setDirty();
        return "Obra iniciada.";
    }
    void completedPaper(Job job){
        var paper=papers.get(job.paper);
        var root=paper==null?null:root(paper);
        if(job.verified&&root!=null&&root.heldForReturn&&!root.recycled&&allBuilt(root))paperReturns.add(root.id);
    }

    private boolean allBuilt(Paper root){
        var placements=placements(root);
        return placements.size()==root.uses()&&placements.stream().allMatch(p->p.job!=null
            &&jobs.containsKey(p.job)&&jobs.get(p.job).verified);
    }

    private boolean occupiedByOtherQueue(Paper placement){
        var blueprint=blueprint(placement);
        if(blueprint==null)return false;
        var box=BuilderDrafts.region(placement.origin,blueprint,placement.rotation);
        for(var job:jobs.values()){
            if(job.cancelled||job.verified||!job.dimension.equals(placement.dimension))continue;
            var active=papers.get(job.paper);
            if(active==null||active.itemId().equals(placement.itemId()))continue;
            var queue=root(active);
            if(queue==null)continue;
            for(var other:placements(queue)){
                var work=jobs.get(other.job);
                if(work!=null&&work.verified)continue;
                var otherBlueprint=blueprint(other);
                if(otherBlueprint!=null&&box.intersects(BuilderDrafts.region(other.origin,otherBlueprint,other.rotation)))return true;
            }
        }
        return false;
    }

    void advanceQueues(){
        for(var paper:papers.values()){
            if(paper.copies.isEmpty()||paper.job==null||!paper.heldForReturn||paper.recycled)continue;
            var placements=placements(paper);
            for(int i=1;i<placements.size();i++){
                var previous=jobs.get(placements.get(i-1).job);
                if(previous==null||!previous.verified)break;
                var next=placements.get(i);
                if(next.job!=null)continue;
                String result=startPlacement(next,true);
                if(next.job==null)previous.status="Fila aguardando: "+result;
                break;
            }
        }
    }

    void recyclePapers(boolean checkLegacySlots){
        // The receipt and the output slot are persisted in the same SavedData.
        while(stock.getItem(OUTPUT).isEmpty()&&!paperReturns.isEmpty()){
            var pending=paperReturns.iterator();
            var paper=papers.get(pending.next());
            pending.remove();
            if(paper==null||!paper.heldForReturn||paper.recycled)continue;
            paper.heldForReturn=false;
            paper.recycled=true;
            stock.setItem(OUTPUT,new ItemStack(BuilderModule.BLANK.get()));
        }
        if(checkLegacySlots){
            recycleLegacySlot(PLAN);
            for(int slot=0;slot<INK;slot++)recycleLegacySlot(slot);
        }
    }

    private void recycleLegacySlot(int slot){
        var stack=stock.getItem(slot);
        if(!stack.is(BuilderModule.PAPER.get())||!ItemMetadata.hasData(stack)||!ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isPresent())return;
        var paper=papers.get(ItemMetadata.copy(stack).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(paper==null||paper.heldForReturn||paper.recycled)return;
        var job=jobs.get(paper.job);
        if(job==null||!job.verified||!job.paper.equals(paper.id)||!allBuilt(paper))return;
        paper.recycled=true;
        stock.setItem(slot,new ItemStack(BuilderModule.BLANK.get()));
    }

    public String resume(Job j){
        if(!j.cancelled)return "Obra já ativa.";
        if(j.verified)return "Obra concluída.";
        var placement=papers.get(j.paper);
        if(placement==null||blueprint(placement)==null)return "Esquema indisponível.";
        if(jobs.values().stream().filter(other->!other.cancelled&&!other.verified).count()>=BuilderModule.MAX_JOBS.get())
            return "Limite de obras ativas.";
        var root=root(placement);
        if(root==null)return "Papel indisponível.";
        for(var copy:placements(root)){
            var job=jobs.get(copy.job);
            if((job==null||!job.verified)&&occupiedByOtherQueue(copy))return "Outra obra ativa ocupa uma região da fila.";
        }
        j.cancelled=false;
        j.paused=false;
        j.reconcileCursor=0;
        j.retry.clear();
        j.status="Retomando obra existente.";
        BuilderSafety.invalidate();
        setDirty();
        return "Obra retomada.";
    }
    public UUID assigned(UUID worker){for(var j:jobs.values())if(!j.cancelled&&j.workers.containsKey(worker))return j.id;return null;}
    public CompoundTag save(CompoundTag root) {
        return save(root, ItemStackNbt.serverOps());
    }

    private CompoundTag save(CompoundTag root, DynamicOps<Tag> ops) {root.putInt("schema",DATA_SCHEMA);root.putInt("ink",ink);root.putInt("charge",charge);root.put("stock",items(stock, ops));if(printing!=null)root.store("printing", net.minecraft.core.UUIDUtil.CODEC,printing);root.putInt("printTicks",printTicks);root.putInt("printPaid",printPaid);
        if(storedInkSacs>0)root.putInt("storedInkSacs",storedInkSacs);
        var personal=new ListTag();
        personalStock.forEach((id,inventory)->{
            var contents=items(inventory, ops);
            if(contents.isEmpty())return;
            var row=new CompoundTag();
            row.store("worker", net.minecraft.core.UUIDUtil.CODEC,id);
            row.put("items",contents);
            personal.add(row);
        });
        root.put("worker_stock",personal);
        var lib=new ListTag();for(var b:library.values())lib.add(b.save());root.put("library",lib);var ps=new ListTag();for(var p:papers.values()){var t=new CompoundTag();t.store("id", net.minecraft.core.UUIDUtil.CODEC,p.id);t.store("schemaId", net.minecraft.core.UUIDUtil.CODEC,p.schema);t.store("owner", net.minecraft.core.UUIDUtil.CODEC,p.owner);t.putBoolean("confirmed",p.confirmed);t.putBoolean("positioned",p.positioned);t.putBoolean("issued",p.issued);if(p.heldForReturn)t.putBoolean("heldForReturn",true);if(p.recycled)t.putBoolean("recycled",true);if(p.replacement!=null){
            t.putString("replacement",net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.replacement).toString());
            t.putLongArray("replacementPositions",p.replacementPositions.stream().mapToLong(BlockPos::asLong).toArray());
        }if(p.parent!=null)t.store("parent", net.minecraft.core.UUIDUtil.CODEC,p.parent);
        if(!p.copies.isEmpty()){
            var copies=new ListTag();
            p.copies.forEach(id->copies.add(net.minecraft.core.UUIDUtil.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, id).getOrThrow()));
            t.put("copies",copies);
            t.putInt("editing",p.editing);
        }
        if(!p.approvedOverlaps.isEmpty()){
            var overlaps=new ListTag();
            p.approvedOverlaps.forEach(id->overlaps.add(net.minecraft.core.UUIDUtil.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, id).getOrThrow()));
            t.put("approvedOverlaps",overlaps);
        }
        t.putString("dimension",p.dimension.identifier().toString());t.putLong("origin",p.origin.asLong());t.putInt("rotation",p.rotation);t.putInt("mirror",p.mirror);t.putInt("reference",p.reference.get2DDataValue());t.putInt("front",p.front.get2DDataValue());if(p.job!=null)t.store("job", net.minecraft.core.UUIDUtil.CODEC,p.job);if(p.sourceStation!=null)t.store("sourceStation", net.minecraft.core.UUIDUtil.CODEC,p.sourceStation);if(p.plan!=null)t.put("plan",p.plan.copy());ps.add(t);}root.put("papers",ps);
        var js=new ListTag();for(var j:jobs.values()){var t=new CompoundTag();t.store("id", net.minecraft.core.UUIDUtil.CODEC,j.id);t.store("paper", net.minecraft.core.UUIDUtil.CODEC,j.paper);t.putBoolean("replace",j.replace);t.putBoolean("paused",j.paused);if(!j.reportedImpediment.isEmpty())t.putString("reportedImpediment",j.reportedImpediment);t.putBoolean("cancelled",j.cancelled);t.putBoolean("verified",j.verified);
        var suspended=new CompoundTag();j.suspended.forEach((index,elapsed)->suspended.putInt(index.toString(),elapsed));t.put("suspended",suspended);
        var shortages=new CompoundTag();j.notified.forEach((item,amount)->shortages.putInt(
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(),amount));t.put("notifiedMissing",shortages);
        t.putInt("sequentialWork",1);
        t.putLongArray("creditedPlacements",j.creditedPlacements.toLongArray());
        t.putBoolean("prepared",j.prepared);
        t.putInt("crewWork",j.crewWork);
        var crewCredit=new CompoundTag();
        j.crewCredit.forEach((worker,amount)->crewCredit.putInt(worker.toString(),amount));
        t.put("crewCredit",crewCredit);
        if(j.lastPlacementAt>=0)t.putLong("lastPlacementAt",j.lastPlacementAt);
        if(j.blocked!=null){
            var blocked=new CompoundTag();
            blocked.putInt("cell",j.blocked.cell());
            blocked.putString("item",net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(j.blocked.item()).toString());
            blocked.putInt("amount",j.blocked.amount());
            t.put("blockingMaterial",blocked);
        }
        t.putInt("phaseCursor",j.cursor);t.putInt("placed",j.placed);t.putLongArray("done",j.done.toLongArray());t.putLongArray("credits",j.credits.toLongArray());t.putString("status",j.status);var ws=new ListTag();for(var w:j.workers.entrySet()){var e=new CompoundTag();e.store("id", net.minecraft.core.UUIDUtil.CODEC,w.getKey());e.putInt("role",w.getValue());var stand=j.standingPosition(w.getKey());if(stand!=null)e.putLong("stand",stand.asLong());ws.add(e);}t.put("workers",ws);var ts=new ListTag();for(var task:j.tasks.values()){var e=new CompoundTag();e.putInt("index",task.index);e.store("worker", net.minecraft.core.UUIDUtil.CODEC,task.worker);e.putInt("elapsed",task.elapsed);ts.add(e);}t.put("tasks",ts);js.add(t);}root.put("jobs",js);return root;
    }
    public static ListTag items(Container c) {
        return items(c, ItemStackNbt.serverOps());
    }
    private static ListTag items(Container c, DynamicOps<Tag> ops){var list=new ListTag();for(int i=0;i<c.getContainerSize();i++)if(!c.getItem(i).isEmpty()){var e=ItemStackNbt.write(ops, c.getItem(i));e.putInt("slot",i);list.add(e);}return list;}
    public static BuilderData load(CompoundTag root) {
        return load(root, ItemStackNbt.serverOps());
    }

    private static BuilderData load(CompoundTag root, DynamicOps<Tag> ops) {int schema=root.getIntOr("schema", 0);
        if(schema!=1&&schema!=DATA_SCHEMA)throw new IllegalArgumentException("Unknown builder schema");
        var d=new BuilderData();
        d.ink=root.getIntOr("ink", 0);
        int capacity=schema==1?PREVIOUS_MAX_CHARGE:MAX_CHARGE;
        int charge=root.getIntOr("charge", 0);
        if(d.ink<0||d.ink>MAX_INK||charge<0||charge>capacity)throw new IllegalArgumentException("Invalid builder charge");
        d.charge=charge*MAX_CHARGE/capacity;
        d.storedInkSacs=Math.max(0,root.getIntOr("storedInkSacs", 0));
        for(var raw:root.getListOrEmpty("stock")){var e=(CompoundTag)raw;int slot=e.getIntOr("slot", 0);if(slot<0||slot>=32)throw new IllegalArgumentException("Invalid builder slot");br.com.kraftcity.employment.EmploymentData.restoreStack(d.stock,slot,ItemStackNbt.read(ops, e));}
        for(var raw:root.getListOrEmpty("worker_stock")){
            var row=(CompoundTag)raw;
            var inventory=d.personalStock(row.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            for(var item:row.getListOrEmpty("items")){
                var stack=(CompoundTag)item;
                int slot=stack.getIntOr("slot", 0);
                if(slot<0||slot>=STORAGE)throw new IllegalArgumentException("Invalid worker stock slot");
                br.com.kraftcity.employment.EmploymentData.restoreStack(inventory,slot,ItemStackNbt.read(ops, stack));
            }
        }
        for(var raw:root.getListOrEmpty("library")){var t=(CompoundTag)raw;var b=Blueprint.readStored(t);d.library.put(b.id,b);}
        for(var raw:root.getListOrEmpty("papers")){var t=(CompoundTag)raw;var p=new Paper(t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),t.read("schemaId", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),t.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());p.confirmed=t.getBooleanOr("confirmed", false);p.positioned=t.getBooleanOr("positioned", false)||p.confirmed;p.issued=t.getBooleanOr("issued", false);p.heldForReturn=t.getBooleanOr("heldForReturn", false);p.recycled=t.getBooleanOr("recycled", false);
            if(t.read("parent", net.minecraft.core.UUIDUtil.CODEC).isPresent())p.parent=t.read("parent", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            for(var copy:t.getListOrEmpty("copies")){
                if(p.copies.size()==Paper.MAX_USES-1)break;
                var id=net.minecraft.core.UUIDUtil.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, copy).getOrThrow();
                if(!id.equals(p.id)&&!p.copies.contains(id))p.copies.add(id);
            }
            p.editing=Math.max(0,Math.min(p.uses()-1,t.getIntOr("editing", 0)));
            for(var overlap:t.getListOrEmpty("approvedOverlaps")){
                if(p.approvedOverlaps.size()==Paper.MAX_USES-1)break;
                p.approvedOverlaps.add(net.minecraft.core.UUIDUtil.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, overlap).getOrThrow());
            }
            if(br.com.kraftcity.persistence.NbtTypes.contains(t, "replacement", Tag.TAG_STRING)){
                var id=Identifier.tryParse(t.getStringOr("replacement", ""));
                if(id!=null){
                    var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
                    if(Blueprint.canReplaceWith(block)){
                        p.replacement=block;
                        var source=d.library.get(p.schema);
                        if(source!=null)
                            p.replacementPositions=Arrays.stream(t.getLongArray("replacementPositions").orElseGet(() -> new long[0]))
                                .mapToObj(BlockPos::of).filter(source.indices::containsKey)
                                .collect(java.util.stream.Collectors.toUnmodifiableSet());
                    }
                }
            }
            p.dimension=ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,Identifier.parse(t.getStringOr("dimension", "")));p.origin=BlockPos.of(t.getLongOr("origin", 0L));p.rotation=Math.floorMod(t.getIntOr("rotation", 0),4);p.mirror=Math.max(0,Math.min(2,t.getIntOr("mirror", 0)));if(br.com.kraftcity.persistence.NbtTypes.contains(t, "reference", Tag.TAG_INT))p.reference=Direction.from2DDataValue(t.getIntOr("reference", 0));p.front=br.com.kraftcity.persistence.NbtTypes.contains(t, "front", Tag.TAG_INT)?Direction.from2DDataValue(t.getIntOr("front", 0))
            :br.com.kraftcity.persistence.NbtTypes.contains(t, "reference", Tag.TAG_INT)?SchematicPlacement.unorient(p.reference.getOpposite(),p.rotation,p.mirror)
            :Direction.NORTH;p.job=t.read("job", net.minecraft.core.UUIDUtil.CODEC).isPresent()?t.read("job", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;p.sourceStation=t.read("sourceStation", net.minecraft.core.UUIDUtil.CODEC).isPresent()?t.read("sourceStation", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;p.plan=br.com.kraftcity.persistence.NbtTypes.contains(t, "plan", Tag.TAG_COMPOUND)?t.getCompoundOrEmpty("plan"):null;d.papers.put(p.id,p);}
        for(var raw:root.getListOrEmpty("jobs")){var t=(CompoundTag)raw;var p=d.papers.get(t.read("paper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());if(p==null||!d.library.containsKey(p.schema))throw new IllegalArgumentException("Orphan builder job");var j=new Job(t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),p,t.getBooleanOr("replace", false));j.paused=t.getBooleanOr("paused", false);j.reportedImpediment=t.getStringOr("reportedImpediment", "");j.cancelled=t.getBooleanOr("cancelled", false);j.verified=t.getBooleanOr("verified", false);
        j.prepared=t.getBooleanOr("prepared", false);
        if(t.contains("crewWork"))j.crewWork=t.getIntOr("crewWork", 0);
        var credit=t.getCompoundOrEmpty("crewCredit");
        for(var id:credit.keySet())j.crewCredit.put(UUID.fromString(id),credit.getIntOr(id, 0));
        if(br.com.kraftcity.persistence.NbtTypes.contains(t, "lastPlacementAt", Tag.TAG_LONG))j.lastPlacementAt=t.getLongOr("lastPlacementAt", 0L);
        int size=d.library.get(p.schema).cells.size();
        boolean migrated=t.getIntOr("sequentialWork", 0)>=1;
        // Expose progress from the two-phase order. The scheduler always rebuilds
        // from the completion bits, including when an old save supplies only "cursor".
        j.cursor=Math.max(0,Math.min(size,t.getIntOr("phaseCursor", 0)));
        if(migrated){
            var blocked=t.getCompoundOrEmpty("blockingMaterial");
            var key=Identifier.tryParse(blocked.getStringOr("item", ""));
            var material=key==null?null:net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key).orElse(null);
            int cell=blocked.getIntOr("cell", 0),amount=blocked.getIntOr("amount", 0);
            if(material!=null&&material!=Items.AIR&&cell>=0&&cell<size&&amount>0){
                j.blocked=new Missing(cell,material,amount);
                j.shortage.add(material);
            }
        }
        // Previous releases used twice as many active ticks for the same placement.
        int divisor=migrated?1:2;
        var suspended=t.getCompoundOrEmpty("suspended");
        for(var key:suspended.keySet()){
            try{
                int index=Integer.parseInt(key),elapsed=suspended.getIntOr(key, 0)/divisor;
                if(index>=0&&index<size&&elapsed>0)j.suspended.put(index,Math.min(200,elapsed));
            }catch(NumberFormatException ignored){}
        }
        if(!j.verified)j.reconcileCursor=0;
        var shortages=t.getCompoundOrEmpty("notifiedMissing");
        for(var itemKey:shortages.keySet()){
            var key=Identifier.tryParse(itemKey);
            var item=key==null?null:net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key).orElse(null);
            int amount=shortages.getIntOr(itemKey, 0);
            if(item!=null&&item!=Items.AIR&&amount>0&&amount<=64)j.notified.put(item,amount);
        }
        j.placed=t.getIntOr("placed", 0);j.done.or(BitSet.valueOf(t.getLongArray("done").orElseGet(() -> new long[0])));j.credits.or(BitSet.valueOf(t.getLongArray("credits").orElseGet(() -> new long[0])));
        // Older saves recorded completion without separating placed blocks from those found in place.
        // Treat their completed cells as already accounted for while preserving each worker's stored XP.
        j.creditedPlacements.or(br.com.kraftcity.persistence.NbtTypes.contains(t, "creditedPlacements", Tag.TAG_LONG_ARRAY)
            ?BitSet.valueOf(t.getLongArray("creditedPlacements").orElseGet(() -> new long[0])):j.done);
        j.status=t.getStringOr("status", "");for(var e:t.getListOrEmpty("workers")){var w=(CompoundTag)e;var worker=w.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();int role=w.getIntOr("role", 0);j.workers.put(worker,role);
            if(role>=0&&role<4&&br.com.kraftcity.persistence.NbtTypes.contains(w, "stand", Tag.TAG_LONG)){
                var stand=BlockPos.of(w.getLongOr("stand", 0L));
                if(BuilderAccess.inShell(j,d.library.get(p.schema),stand,role)&&!j.stands.containsValue(stand))
                    j.stands.put(worker,stand);
            }
        }for(var e:t.getListOrEmpty("tasks")){var task=(CompoundTag)e;var a=new Task(task.getIntOr("index", 0),task.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());a.elapsed=Math.max(0,task.getIntOr("elapsed", 0)/divisor);if(a.index>=0&&a.index<size&&j.workers.containsKey(a.worker)&&!j.done.get(a.index)&&j.tasks.values().stream().noneMatch(existing->existing.worker.equals(a.worker)))j.tasks.putIfAbsent(a.index,a);}
        d.jobs.put(j.id,j);}
        d.jobs.values().stream().filter(j->j.verified).forEach(d::completedPaper);
        d.printing=root.read("printing", net.minecraft.core.UUIDUtil.CODEC).isPresent()?root.read("printing", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;d.printPaid=Math.max(0,root.getIntOr("printPaid", 0));d.printTicks=Math.max(0,Math.min(100,root.getIntOr("printTicks", 0)));d.setDirty(schema!=DATA_SCHEMA);return d;
    }
}

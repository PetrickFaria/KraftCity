package br.com.kraftcity.builder;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** One server-wide authority; station tokens never contain any of this storage. */
public final class BuilderData extends SavedData {
    public static final String NAME="kraftcity_builder";
    public static final int STORAGE=27;
    public static final int MAX_CHARGE=1_000, CHARGE_PER_EMERALD=250;
    private static final int PREVIOUS_MAX_CHARGE=500, DATA_SCHEMA=2;
    public static final int INK=27,EMERALDS=28,BLANK=29,OUTPUT=30,PLAN=31;
    private final br.com.kraftcity.employment.ProfessionalInventoryOrder stockOrder=new br.com.kraftcity.employment.ProfessionalInventoryOrder();
    public final SimpleContainer stock=new SimpleContainer(32){
        @Override public void setChanged(){super.setChanged();stockOrder.changed();BuilderData.this.setDirty();}
    };
    void organizeStorage(){stockOrder.organize(stock,STORAGE);}
    public final Map<UUID,Blueprint> library=new LinkedHashMap<>();
    public final Map<UUID,Paper> papers=new LinkedHashMap<>();
    public final Map<UUID,Job> jobs=new LinkedHashMap<>();
    private final Set<UUID> paperReturns=new LinkedHashSet<>();
    public int ink,charge;public UUID printing;public int printTicks,printPaid;public String libraryStatus="Biblioteca pronta.";
    public static final class Paper {
        public final UUID id,schema,owner;public boolean confirmed,issued,positioned;public ResourceKey<Level> dimension=Level.OVERWORLD;public BlockPos origin=BlockPos.ZERO;public int rotation,mirror;public UUID job,sourceStation;public CompoundTag plan;
        boolean heldForReturn,recycled;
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
        boolean awaitingFront,prepared;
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
        boolean materialBlocked;
        boolean needsCharge;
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
    public static BuilderData get(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(BuilderData::load,BuilderData::new,NAME);}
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

    public void refill(){while(ink<=900&&stock.getItem(INK).is(Items.INK_SAC)){stock.removeItem(INK,1);ink+=100;setDirty();}while(charge<=MAX_CHARGE-CHARGE_PER_EMERALD&&stock.getItem(EMERALDS).is(Items.EMERALD)){stock.removeItem(EMERALDS,1);charge+=CHARGE_PER_EMERALD;setDirty();}}
    public long inkAvailable(){return (long)ink+(stock.getItem(INK).is(Items.INK_SAC)?stock.getItem(INK).getCount()*100L:0);}
    public boolean spendInk(int amount){if(amount<0||inkAvailable()<amount)return false;while(amount>0){refill();int n=Math.min(amount,ink);ink-=n;amount-=n;}setDirty();return true;}
    public boolean print(UUID schema,UUID owner){return print(schema,owner,null);}
    boolean print(UUID schema,UUID owner,net.minecraft.world.level.block.Block replacement){
        var bp=library.get(schema);
        if(bp==null||!bp.hardProblems.isEmpty()||bp.hasUnknownBlocks()&&!Blueprint.canReplaceWith(replacement)||printing!=null||!stock.getItem(BLANK).is(BuilderModule.BLANK.get())||!stock.getItem(OUTPUT).isEmpty()||inkAvailable()<Math.min(1000,bp.cells.size()))return false;var p=new Paper(UUID.randomUUID(),schema,owner);p.replacement=replacement;if(replacement!=null)p.replacementPositions=Set.copyOf(bp.unknownPositions());papers.put(p.id,p);printing=p.id;printTicks=0;printPaid=0;stock.removeItem(BLANK,1);setDirty();return true;}
    public void printTick(){refill();if(printing==null)return;var p=papers.get(printing);var bp=p==null?null:library.get(p.schema);if(bp==null){libraryStatus="Gravação suspensa: referência ausente.";return;}int reserve=(int)Math.min(inkAvailable(),bp.cells.size()-printPaid);if(reserve>0){spendInk(reserve);printPaid+=reserve;}
        if(printPaid<bp.cells.size()){libraryStatus="Gravação pausada: reponha tinta ("+printPaid+"/"+bp.cells.size()+").";setDirty();return;}if(++printTicks<100){setDirty();return;}printTicks=100;if(!stock.getItem(OUTPUT).isEmpty()){libraryStatus="Gravação aguardando saída livre.";setDirty();return;}p.issued=true;var item=new ItemStack(BuilderModule.PAPER.get());item.getOrCreateTag().putUUID("KraftCityPaper",p.id);stock.setItem(OUTPUT,item);printing=null;printTicks=0;printPaid=0;setDirty();}
    public String start(UUID paper,boolean replace){var p=papers.get(paper);if(p==null||!p.issued||!p.confirmed||p.job!=null||!library.containsKey(p.schema))return "Papel inválido ou já utilizado.";var bp=blueprint(p);if(!bp.problems.isEmpty())return bp.problems.get(0);if(jobs.values().stream().filter(j->!j.cancelled&&j.done.cardinality()<library.get(papers.get(j.paper).schema).cells.size()).count()>=BuilderModule.MAX_JOBS.get())return "Limite de obras ativas.";
        var size=bp.transformedSize(p.rotation);for(var other:jobs.values())if(!other.cancelled){var op=papers.get(other.paper);var ob=library.get(op.schema);var os=ob.transformedSize(other.rotation);if(other.dimension.equals(p.dimension)&&other.done.cardinality()<ob.cells.size()&&new net.minecraft.world.phys.AABB(other.origin,other.origin.offset(os)).intersects(new net.minecraft.world.phys.AABB(p.origin,p.origin.offset(size))))return "Outra obra ativa ocupa esta região.";}
        var j=new Job(UUID.randomUUID(),p,replace);p.job=j.id;jobs.put(j.id,j);
        if(BuilderDrafts.isPaper(stock.getItem(PLAN),p)){
            p.heldForReturn=true;
            stock.removeItem(PLAN,1);
        }
        BuilderSafety.invalidate();setDirty();return "Obra iniciada.";
    }
    void completedPaper(Job job){
        var paper=papers.get(job.paper);
        if(job.verified&&paper!=null&&paper.heldForReturn&&!paper.recycled)paperReturns.add(paper.id);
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
        if(!stack.is(BuilderModule.PAPER.get())||!stack.hasTag()||!stack.getTag().hasUUID("KraftCityPaper"))return;
        var paper=papers.get(stack.getTag().getUUID("KraftCityPaper"));
        if(paper==null||paper.heldForReturn||paper.recycled)return;
        var job=jobs.get(paper.job);
        if(job==null||!job.verified||!job.paper.equals(paper.id))return;
        paper.recycled=true;
        stock.setItem(slot,new ItemStack(BuilderModule.BLANK.get()));
    }

    public String resume(Job j){if(!j.cancelled)return "Obra já ativa.";var b=library.get(papers.get(j.paper).schema);if(j.done.cardinality()>=b.cells.size())return "Obra concluída.";if(jobs.values().stream().filter(o->!o.cancelled&&o.done.cardinality()<library.get(papers.get(o.paper).schema).cells.size()).count()>=BuilderModule.MAX_JOBS.get())return "Limite de obras ativas.";var size=b.transformedSize(j.rotation);var box=new net.minecraft.world.phys.AABB(j.origin,j.origin.offset(size));for(var o:jobs.values())if(o!=j&&!o.cancelled&&o.dimension.equals(j.dimension)){var other=library.get(papers.get(o.paper).schema);if(o.done.cardinality()<other.cells.size()&&box.intersects(new net.minecraft.world.phys.AABB(o.origin,o.origin.offset(other.transformedSize(o.rotation)))))return "Outra obra ativa ocupa esta região.";}j.cancelled=false;j.paused=false;j.reconcileCursor=0;j.retry.clear();j.status="Retomando obra existente.";BuilderSafety.invalidate();setDirty();return "Obra retomada.";}
    public UUID assigned(UUID worker){for(var j:jobs.values())if(!j.cancelled&&j.workers.containsKey(worker))return j.id;return null;}
    @Override public CompoundTag save(CompoundTag root){root.putInt("schema",DATA_SCHEMA);root.putInt("ink",ink);root.putInt("charge",charge);root.put("stock",items(stock));if(printing!=null)root.putUUID("printing",printing);root.putInt("printTicks",printTicks);root.putInt("printPaid",printPaid);
        var lib=new ListTag();for(var b:library.values())lib.add(b.save());root.put("library",lib);var ps=new ListTag();for(var p:papers.values()){var t=new CompoundTag();t.putUUID("id",p.id);t.putUUID("schemaId",p.schema);t.putUUID("owner",p.owner);t.putBoolean("confirmed",p.confirmed);t.putBoolean("positioned",p.positioned);t.putBoolean("issued",p.issued);if(p.heldForReturn)t.putBoolean("heldForReturn",true);if(p.recycled)t.putBoolean("recycled",true);if(p.replacement!=null){
            t.putString("replacement",net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(p.replacement).toString());
            t.putLongArray("replacementPositions",p.replacementPositions.stream().mapToLong(BlockPos::asLong).toArray());
        }t.putString("dimension",p.dimension.location().toString());t.putLong("origin",p.origin.asLong());t.putInt("rotation",p.rotation);t.putInt("mirror",p.mirror);t.putInt("reference",p.reference.get2DDataValue());t.putInt("front",p.front.get2DDataValue());if(p.job!=null)t.putUUID("job",p.job);if(p.sourceStation!=null)t.putUUID("sourceStation",p.sourceStation);if(p.plan!=null)t.put("plan",p.plan.copy());ps.add(t);}root.put("papers",ps);
        var js=new ListTag();for(var j:jobs.values()){var t=new CompoundTag();t.putUUID("id",j.id);t.putUUID("paper",j.paper);t.putBoolean("replace",j.replace);t.putBoolean("paused",j.paused);if(!j.reportedImpediment.isEmpty())t.putString("reportedImpediment",j.reportedImpediment);t.putBoolean("cancelled",j.cancelled);t.putBoolean("verified",j.verified);
        var suspended=new CompoundTag();j.suspended.forEach((index,elapsed)->suspended.putInt(index.toString(),elapsed));t.put("suspended",suspended);
        var shortages=new CompoundTag();j.notified.forEach((item,amount)->shortages.putInt(
            net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item).toString(),amount));t.put("notifiedMissing",shortages);
        t.putInt("sequentialWork",1);
        t.putBoolean("southernStands",true);
        t.putLongArray("creditedPlacements",j.creditedPlacements.toLongArray());
        t.putBoolean("awaitingFront",j.awaitingFront);
        t.putBoolean("prepared",j.prepared);
        if(j.lastPlacementAt>=0)t.putLong("lastPlacementAt",j.lastPlacementAt);
        if(j.blocked!=null){
            var blocked=new CompoundTag();
            blocked.putInt("cell",j.blocked.cell());
            blocked.putString("item",net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(j.blocked.item()).toString());
            blocked.putInt("amount",j.blocked.amount());
            t.put("blockingMaterial",blocked);
        }
        t.putInt("phaseCursor",j.cursor);t.putInt("placed",j.placed);t.putLongArray("done",j.done.toLongArray());t.putLongArray("credits",j.credits.toLongArray());t.putString("status",j.status);var ws=new ListTag();for(var w:j.workers.entrySet()){var e=new CompoundTag();e.putUUID("id",w.getKey());e.putInt("role",w.getValue());var stand=j.standingPosition(w.getKey());if(stand!=null)e.putLong("stand",stand.asLong());ws.add(e);}t.put("workers",ws);var ts=new ListTag();for(var task:j.tasks.values()){var e=new CompoundTag();e.putInt("index",task.index);e.putUUID("worker",task.worker);e.putInt("elapsed",task.elapsed);ts.add(e);}t.put("tasks",ts);js.add(t);}root.put("jobs",js);return root;
    }
    public static ListTag items(Container c){var list=new ListTag();for(int i=0;i<c.getContainerSize();i++)if(!c.getItem(i).isEmpty()){var e=c.getItem(i).save(new CompoundTag());e.putInt("slot",i);list.add(e);}return list;}
    public static BuilderData load(CompoundTag root){int schema=root.getInt("schema");
        if(schema!=1&&schema!=DATA_SCHEMA)throw new IllegalArgumentException("Unknown builder schema");
        var d=new BuilderData();
        d.ink=root.getInt("ink");
        int capacity=schema==1?PREVIOUS_MAX_CHARGE:MAX_CHARGE;
        int charge=root.getInt("charge");
        if(d.ink<0||d.ink>1000||charge<0||charge>capacity)throw new IllegalArgumentException("Invalid builder charge");
        d.charge=charge*MAX_CHARGE/capacity;
        for(var raw:root.getList("stock",Tag.TAG_COMPOUND)){var e=(CompoundTag)raw;int slot=e.getInt("slot");if(slot<0||slot>=32)throw new IllegalArgumentException("Invalid builder slot");br.com.kraftcity.employment.EmploymentData.restoreStack(d.stock,slot,ItemStack.of(e));}
        for(var raw:root.getList("library",Tag.TAG_COMPOUND)){var t=(CompoundTag)raw;var b=Blueprint.readStored(t);d.library.put(b.id,b);}
        for(var raw:root.getList("papers",Tag.TAG_COMPOUND)){var t=(CompoundTag)raw;var p=new Paper(t.getUUID("id"),t.getUUID("schemaId"),t.getUUID("owner"));p.confirmed=t.getBoolean("confirmed");p.positioned=t.getBoolean("positioned")||p.confirmed;p.issued=t.getBoolean("issued");p.heldForReturn=t.getBoolean("heldForReturn");p.recycled=t.getBoolean("recycled");
            if(t.contains("replacement",Tag.TAG_STRING)){
                var id=ResourceLocation.tryParse(t.getString("replacement"));
                if(id!=null){
                    var block=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(id);
                    if(Blueprint.canReplaceWith(block)){
                        p.replacement=block;
                        var source=d.library.get(p.schema);
                        if(source!=null)
                            p.replacementPositions=Arrays.stream(t.getLongArray("replacementPositions"))
                                .mapToObj(BlockPos::of).filter(source.indices::containsKey)
                                .collect(java.util.stream.Collectors.toUnmodifiableSet());
                    }
                }
            }
            p.dimension=ResourceKey.create(Registry.DIMENSION_REGISTRY,new ResourceLocation(t.getString("dimension")));p.origin=BlockPos.of(t.getLong("origin"));p.rotation=Math.floorMod(t.getInt("rotation"),4);p.mirror=Math.max(0,Math.min(2,t.getInt("mirror")));if(t.contains("reference",Tag.TAG_INT))p.reference=Direction.from2DDataValue(t.getInt("reference"));p.front=t.contains("front",Tag.TAG_INT)?Direction.from2DDataValue(t.getInt("front"))
            :t.contains("reference",Tag.TAG_INT)?SchematicPlacement.unorient(p.reference.getOpposite(),p.rotation,p.mirror)
            :Direction.NORTH;p.job=t.hasUUID("job")?t.getUUID("job"):null;p.sourceStation=t.hasUUID("sourceStation")?t.getUUID("sourceStation"):null;p.plan=t.contains("plan",Tag.TAG_COMPOUND)?t.getCompound("plan"):null;d.papers.put(p.id,p);}
        for(var raw:root.getList("jobs",Tag.TAG_COMPOUND)){var t=(CompoundTag)raw;var p=d.papers.get(t.getUUID("paper"));if(p==null||!d.library.containsKey(p.schema))throw new IllegalArgumentException("Orphan builder job");var j=new Job(t.getUUID("id"),p,t.getBoolean("replace"));j.paused=t.getBoolean("paused");j.reportedImpediment=t.getString("reportedImpediment");j.cancelled=t.getBoolean("cancelled");j.verified=t.getBoolean("verified");
        j.awaitingFront=t.getBoolean("awaitingFront");
        j.prepared=t.getBoolean("prepared");
        if(t.contains("lastPlacementAt",Tag.TAG_LONG))j.lastPlacementAt=t.getLong("lastPlacementAt");
        int size=d.library.get(p.schema).cells.size();
        boolean migrated=t.getInt("sequentialWork")>=1;
        // Expose progress from the two-phase order. The scheduler always rebuilds
        // from the completion bits, including when an old save supplies only "cursor".
        j.cursor=Math.max(0,Math.min(size,t.getInt("phaseCursor")));
        if(migrated){
            var blocked=t.getCompound("blockingMaterial");
            var key=ResourceLocation.tryParse(blocked.getString("item"));
            var material=key==null?null:net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(key);
            int cell=blocked.getInt("cell"),amount=blocked.getInt("amount");
            if(material!=null&&material!=Items.AIR&&cell>=0&&cell<size&&amount>0){
                j.blocked=new Missing(cell,material,amount);
                j.shortage.add(material);
            }
        }
        // Previous releases used twice as many active ticks for the same placement.
        int divisor=migrated?1:2;
        var suspended=t.getCompound("suspended");
        for(var key:suspended.getAllKeys()){
            try{
                int index=Integer.parseInt(key),elapsed=suspended.getInt(key)/divisor;
                if(index>=0&&index<size&&elapsed>0)j.suspended.put(index,Math.min(200,elapsed));
            }catch(NumberFormatException ignored){}
        }
        if(!j.verified)j.reconcileCursor=0;
        var shortages=t.getCompound("notifiedMissing");
        for(var itemKey:shortages.getAllKeys()){
            var key=ResourceLocation.tryParse(itemKey);
            var item=key==null?null:net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(key);
            int amount=shortages.getInt(itemKey);
            if(item!=null&&item!=Items.AIR&&amount>0&&amount<=64)j.notified.put(item,amount);
        }
        j.placed=t.getInt("placed");j.done.or(BitSet.valueOf(t.getLongArray("done")));j.credits.or(BitSet.valueOf(t.getLongArray("credits")));
        // Older saves recorded completion without separating placed blocks from those found in place.
        // Treat their completed cells as already accounted for while preserving each worker's stored XP.
        j.creditedPlacements.or(t.contains("creditedPlacements",Tag.TAG_LONG_ARRAY)
            ?BitSet.valueOf(t.getLongArray("creditedPlacements")):j.done);
        j.status=t.getString("status");for(var e:t.getList("workers",Tag.TAG_COMPOUND)){var w=(CompoundTag)e;var worker=w.getUUID("id");int role=w.getInt("role");j.workers.put(worker,role);
            if(role>=0&&role<4&&w.contains("stand",Tag.TAG_LONG)){
                var stand=BlockPos.of(w.getLong("stand"));
                int validRole=t.getBoolean("southernStands")?role:0;
                if(BuilderAccess.inShell(j,d.library.get(p.schema),stand,validRole)&&!j.stands.containsValue(stand))j.stands.put(worker,stand);
                else if(role==0)j.awaitingFront=true;
            }
        }for(var e:t.getList("tasks",Tag.TAG_COMPOUND)){var task=(CompoundTag)e;var a=new Task(task.getInt("index"),task.getUUID("worker"));a.elapsed=Math.max(0,task.getInt("elapsed")/divisor);if(a.index>=0&&a.index<size&&j.workers.containsKey(a.worker)&&!j.done.get(a.index)&&j.tasks.values().stream().noneMatch(existing->existing.worker.equals(a.worker)))j.tasks.putIfAbsent(a.index,a);}
        d.jobs.put(j.id,j);if(j.verified)d.completedPaper(j);}
        d.printing=root.hasUUID("printing")?root.getUUID("printing"):null;d.printPaid=Math.max(0,root.getInt("printPaid"));d.printTicks=Math.max(0,Math.min(100,root.getInt("printTicks")));d.setDirty(schema!=DATA_SCHEMA);return d;
    }
}

package br.com.kraftcity.employment;

import br.com.kraftcity.persistence.ItemStackNbt;
import br.com.kraftcity.persistence.KraftSavedData;
import com.mojang.serialization.DynamicOps;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Single authority for block-owned inventories. Portable items carry an identity, never item copies. */
public final class EmploymentData extends SavedData {
    public static final String NAME="kraftcity_employment";
    private static final SavedDataType<EmploymentData> TYPE = KraftSavedData.registryType(
            NAME, EmploymentData::new, EmploymentData::load, EmploymentData::save);
    public static final int COMMON=18, TOOL=27, INPUT_A=28, INPUT_B=29, EQUIPMENT=30, PAYMENT=31, SLOTS=32;
    public static final int BAKER_INPUT=32, BAKER_OUTPUT=33, BAKER_CARGO=34, SPECIALTY_INPUT=35, COMMERCIAL_SLOTS=39;
    private long revision;
    public long revision(){return revision;}
    private final Map<UUID,Station> stations=new LinkedHashMap<>();
    private List<Station> stationSnapshot;
    private Map<ResourceKey<Level>, Map<Long, List<Station>>> stationChunks;
    // Transient. The station records remain the source of truth for saves and lookups.
    private final Map<UUID, Station> assignmentCache = new HashMap<>();
    public static EmploymentData get(ServerLevel level) {
        return KraftSavedData.get(level.getServer().overworld(), TYPE);
    }
    private final CompoundTag detachedSoldiers=new CompoundTag();
    public void saveDetachedSoldier(UUID id,CompoundTag snapshot){detachedSoldiers.put(id.toString(),snapshot.copy());setDirty();}
    public CompoundTag detachedSoldier(UUID id){return detachedSoldiers.getCompoundOrEmpty(id.toString()).copy();}
    public void forgetDetachedSoldier(UUID id){if(detachedSoldiers.contains(id.toString())){detachedSoldiers.remove(id.toString());setDirty();}}
    private final Map<UUID,UUID> infections=new LinkedHashMap<>();
    boolean rememberInfection(UUID zombie,UUID worker){
        if(infections.containsKey(zombie)||awaitingCure(worker))return false;
        infections.put(zombie,worker);
        setDirty();
        return true;
    }
    UUID infectedWorker(UUID zombie){return infections.get(zombie);}
    public boolean awaitingCure(UUID worker){return infections.containsValue(worker);}
    UUID forgetInfection(UUID zombie){
        var worker=infections.remove(zombie);
        if(worker!=null)setDirty();
        return worker;
    }
    public Collection<Station> stations(){
        if(stationSnapshot==null)stationSnapshot=List.copyOf(stations.values());
        return stationSnapshot;
    }
    public List<Station> nearbyStations(ServerLevel level, net.minecraft.world.phys.AABB bounds, int radius) {
        if (stationChunks == null) {
            stationChunks = new HashMap<>();
            for (var station : stations()) {
                station.indexedPos = station.pos;
                station.indexedDimension = station.dimension;
                stationChunks.computeIfAbsent(station.dimension, ignored -> new HashMap<>())
                        .computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(station.pos), ignored -> new ArrayList<>())
                        .add(station);
            }
        }
        var index = stationChunks.get(level.dimension());
        if (index == null) return List.of();
        int minX = (net.minecraft.util.Mth.floor(bounds.minX) - radius) >> 4;
        int minZ = (net.minecraft.util.Mth.floor(bounds.minZ) - radius) >> 4;
        int maxX = (net.minecraft.util.Mth.floor(bounds.maxX) + radius) >> 4;
        int maxZ = (net.minecraft.util.Mth.floor(bounds.maxZ) + radius) >> 4;
        var result = new ArrayList<Station>();
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            var nearby = index.get(net.minecraft.world.level.ChunkPos.asLong(x,z));
            if (nearby != null) result.addAll(nearby);
        }
        return result;
    }

    void remove(UUID id) {
        var removed = stations.remove(id);
        if (removed == null) return;
        removed.invalidateAssignments();
        stationSnapshot = null;
        stationChunks = null;
        revision++;
        setDirty();
    }
    public Station station(UUID id){return stations.get(id);}
    public Station assigned(UUID worker) {
        if (worker == null) return null;
        var cached = assignmentCache.get(worker);
        if (cached != null && cached.active && cached.hasWorker(worker)) return cached;
        assignmentCache.remove(worker);
        for (var station : stations()) {
            if (!station.active || !station.hasWorker(worker)) continue;
            assignmentCache.put(worker, station);
            return station;
        }
        return null;
    }
    public Station create(Profession.Sector sector,ServerLevel level,BlockPos pos){
        Station s=new Station(this,UUID.randomUUID(),sector);s.active=true;s.dimension=level.dimension();s.pos=pos.immutable();stations.put(s.id,s);stationSnapshot=null;stationChunks=null;setDirty();return s;
    }
    public static final class Station extends SimpleContainer {
        private final EmploymentData owner;
        public final UUID id;
        public final Profession.Sector sector;
        public Profession profession;
        public UUID worker;
        private final List<UUID> additionalBuilders=new ArrayList<>(3);
        public boolean active;
        public ResourceKey<Level> dimension=Level.OVERWORLD;
        public BlockPos pos=BlockPos.ZERO;
        /** Additive stage-03 state; absent in schema-1 worlds means untouched defaults. */
        public CompoundTag industry=new CompoundTag();
        /** Stage 04: optional, no item copies or migration of existing slots. */
        public CompoundTag commerce=new CompoundTag();
        public CompoundTag military=new CompoundTag();
        private final ProfessionalInventoryOrder stockOrder=new ProfessionalInventoryOrder();
        private BlockPos indexedPos;
        private ResourceKey<Level> indexedDimension;
        public final SimpleContainer equipment=new SimpleContainer(6){@Override public void setChanged(){super.setChanged();Station.this.setChanged();}};
        private Station(EmploymentData owner,UUID id,Profession.Sector sector){super(sector==Profession.Sector.COMMERCIAL?COMMERCIAL_SLOTS:SLOTS);this.owner=owner;this.id=id;this.sector=sector;}
        @Override public void setChanged() {
            super.setChanged();
            stockOrder.changed();
            if (owner != null) {
                if (owner.stationChunks != null && (indexedPos != pos || indexedDimension != dimension)) owner.stationChunks = null;
                owner.revision++;
                owner.setDirty();
            }
        }
        public void organizeStorage(){
            if(!active||profession==null)return;
            int size=switch(sector){
                case INDUSTRIAL->profession==Profession.AQUARIST?0:COMMON;
                case COMMERCIAL->br.com.kraftcity.commerce.BakerWork.STORAGE;
                case MILITARY->br.com.kraftcity.military.SoldierMenu.STORAGE;
                case BUILDER->0; // The builder has its own server-wide stock.
            };
            if(size>0)stockOrder.organize(this,size);
        }
        /** The retired third row remains available to recover old saves by index. */
        public boolean recoverIndustrialStorage(){
            if(sector!=Profession.Sector.INDUSTRIAL||profession==Profession.AQUARIST)return false;
            return recoverOldStock(this);
        }

        public boolean at(ServerLevel level,BlockPos position){return active&&dimension.equals(level.dimension())&&pos.equals(position);}

        void setActive(boolean active) {
            if (this.active == active) return;
            this.active = active;
            invalidateAssignments();
        }

        private void invalidateAssignments() {
            if (worker != null) owner.assignmentCache.remove(worker);
            for (var builder : additionalBuilders) owner.assignmentCache.remove(builder);
        }

        public boolean hasWorker(UUID id){
            return id!=null&&(id.equals(worker)||sector==Profession.Sector.BUILDER&&additionalBuilders.contains(id));
        }

        public List<UUID> workers(){
            if(worker==null)return List.of();
            if(additionalBuilders.isEmpty())return List.of(worker);
            var result=new ArrayList<UUID>(4);
            result.add(worker);
            result.addAll(additionalBuilders);
            return List.copyOf(result);
        }

        public boolean canHire(){
            return worker==null||sector==Profession.Sector.BUILDER&&additionalBuilders.size()<3;
        }

        void hireWorker(UUID id){
            if(!canHire()||hasWorker(id))throw new IllegalStateException("Invalid workstation vacancy");
            if(worker==null)worker=id;
            else additionalBuilders.add(id);
            owner.assignmentCache.remove(id);
        }

        void releaseWorker(UUID id){
            if(id.equals(worker))worker=additionalBuilders.isEmpty()?null:additionalBuilders.remove(0);
            else additionalBuilders.remove(id);
            owner.assignmentCache.remove(id);
        }
    }

    public static boolean recoverOldStock(SimpleContainer stock){
        boolean pending=false;
        for(int slot=COMMON;slot<TOOL;slot++){
            var source=stock.getItem(slot);
            if(source.isEmpty())continue;
            int count=source.getCount();
            for(int pass=0;pass<2&&!source.isEmpty();pass++){
                for(int target=0;target<COMMON&&!source.isEmpty();target++){
                    var existing=stock.getItem(target);
                    if(pass==0&&(existing.isEmpty()||!ItemStack.isSameItemSameComponents(source,existing))
                            ||pass==1&&!existing.isEmpty())continue;
                    int limit=Math.min(stock.getMaxStackSize(),source.getMaxStackSize());
                    int moved=Math.min(source.getCount(),limit-existing.getCount());
                    if(moved<=0)continue;
                    if(existing.isEmpty())stock.setItem(target,source.split(moved));
                    else{existing.grow(moved);source.shrink(moved);}
                }
            }
            if(count!=source.getCount())stock.setItem(slot,source.isEmpty()?ItemStack.EMPTY:source);
            pending|=!source.isEmpty();
        }
        return pending;
    }
    /** Keep saved contents if a mod or configuration that permitted larger stacks is absent. */
    public static void restoreStack(SimpleContainer inventory,int slot,ItemStack stack){
        int limit=inventory.getMaxStackSize(stack);
        if(stack.getCount()<=limit){
            inventory.setItem(slot,stack);
            return;
        }
        int count=stack.getCount();
        stack.setCount(limit);
        inventory.setItem(slot,stack);
        stack.setCount(count);
        inventory.setChanged();
    }

    public CompoundTag save(CompoundTag root) {
        return save(root, ItemStackNbt.serverOps());
    }

    private CompoundTag save(CompoundTag root, DynamicOps<Tag> ops) {
        root.putInt("schema",1);root.putBoolean("wolf_trainer_split",true);ListTag entries=new ListTag();
        for(Station s:stations.values()){
            CompoundTag t=new CompoundTag();t.store("id", net.minecraft.core.UUIDUtil.CODEC,s.id);t.putString("sector",s.sector.name());
            if(s.profession!=null)t.putString("profession",s.profession.id().toString());
            if(s.worker!=null)t.store("worker", net.minecraft.core.UUIDUtil.CODEC,s.worker);
            if(!s.additionalBuilders.isEmpty()){
                var crew=new ListTag();
                s.additionalBuilders.forEach(id->crew.add(net.minecraft.core.UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, id).getOrThrow()));
                t.put("builder_crew",crew);
            }
            t.putBoolean("active",s.active);t.putString("dimension",s.dimension.identifier().toString());t.putLong("position",s.pos.asLong());
            ListTag items=new ListTag();for(int i=0;i<s.getContainerSize();i++)if(!s.getItem(i).isEmpty()){
                CompoundTag item=ItemStackNbt.write(ops, s.getItem(i));item.putInt("slot",i);items.add(item);
            }
            t.put("military",s.military.copy());ListTag gear=new ListTag();for(int i=0;i<6;i++){CompoundTag e=ItemStackNbt.write(ops, s.equipment.getItem(i));e.putInt("slot",i);gear.add(e);}t.put("military_equipment",gear);
            t.put("items",items);t.put("industry",s.industry.copy());t.put("commerce",s.commerce.copy());entries.add(t);
        }
        root.put("stations",entries);root.put("detachedSoldiers",detachedSoldiers.copy());
        var infected=new CompoundTag();
        infections.forEach((zombie,worker)->infected.store(zombie.toString(), net.minecraft.core.UUIDUtil.CODEC,worker));
        root.put("infections",infected);
        return root;
    }
    public static EmploymentData load(CompoundTag root) {
        return load(root, ItemStackNbt.serverOps());
    }

    private static EmploymentData load(CompoundTag root, DynamicOps<Tag> ops) {
        if(root.getIntOr("schema", 0)!=1)throw new IllegalArgumentException("Unsupported employment schema");
        EmploymentData data=new EmploymentData();data.detachedSoldiers.merge(root.getCompoundOrEmpty("detachedSoldiers"));
        var infections=root.getCompoundOrEmpty("infections");
        for(var key:infections.keySet())if(infections.read(key, net.minecraft.core.UUIDUtil.CODEC).isPresent())
            data.infections.put(UUID.fromString(key),infections.read(key, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        boolean oldWolfProfession=!root.getBooleanOr("wolf_trainer_split", false);
        for(Tag raw:root.getListOrEmpty("stations")){
            CompoundTag t=(CompoundTag)raw;Station s=new Station(data,t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),Profession.Sector.valueOf(t.getStringOr("sector", "")));
            s.military=t.getCompoundOrEmpty("military").copy();for(Tag rawGear:t.getListOrEmpty("military_equipment")){var e=(CompoundTag)rawGear;int slot=e.getIntOr("slot", 0);if(slot<0||slot>=6)throw new IllegalArgumentException("Invalid military equipment slot");restoreStack(s.equipment,slot,ItemStackNbt.read(ops, e));}
            s.industry=t.getCompoundOrEmpty("industry").copy();s.commerce=t.getCompoundOrEmpty("commerce").copy();
            s.profession=Profession.byId(t.getStringOr("profession", ""));s.worker=t.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()?t.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;
            br.com.kraftcity.military.MilitaryRole.migrate(s);
            if(s.sector==Profession.Sector.BUILDER){
                for(var member:t.getListOrEmpty("builder_crew")){
                    var id=net.minecraft.core.UUIDUtil.CODEC.parse(NbtOps.INSTANCE, member).getOrThrow();
                    if(!s.hasWorker(id)&&s.canHire())s.hireWorker(id);
                }
            }
            if(oldWolfProfession&&s.profession==Profession.BREEDER){
                s.profession=Profession.WOLF_TRAINER;
                s.industry.putBoolean("legacy_wolf_post",true);
            }
            s.active=t.getBooleanOr("active", false);s.dimension=ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,Identifier.parse(t.getStringOr("dimension", "")));s.pos=BlockPos.of(t.getLongOr("position", 0L));
            for(Tag item:t.getListOrEmpty("items")){CompoundTag e=(CompoundTag)item;int slot=e.getIntOr("slot", 0);if(slot<0||slot>=s.getContainerSize())throw new IllegalArgumentException("Invalid station slot");restoreStack(s,slot,ItemStackNbt.read(ops, e));}
            s.recoverIndustrialStorage();
            if(data.stations.putIfAbsent(s.id,s)!=null)throw new IllegalArgumentException("Duplicate station identity");
        }
        if(oldWolfProfession)data.setDirty();return data;
    }
}

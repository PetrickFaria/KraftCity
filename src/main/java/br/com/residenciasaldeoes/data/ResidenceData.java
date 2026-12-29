package br.com.residenciasaldeoes.data;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import br.com.kraftcity.persistence.KraftSavedData;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import java.util.*;

/** Persisted links for all residential anchors in one world. */
public class ResidenceData extends SavedData {
    public static final String NAME = "residenciasaldeoes_residences";
    public static final SavedDataType<ResidenceData> TYPE = KraftSavedData.type(
            NAME, ResidenceData::new, ResidenceData::load, ResidenceData::save);
    public static final int MAX_RESIDENT_FRAGMENT_STORAGE = 20;
    public static final int MIN_SIZE = 3;
    public static final int MAX_SIZE = 15;
    public static final int MIN_HEIGHT = 3;
    public static final int MAX_HEIGHT = 25;
    public static final class Home {
        public ResourceKey<Level> dimension;
        public BlockPos pos;
        public int size = MIN_SIZE;
        private int height = MIN_HEIGHT;
        public final LinkedHashSet<UUID> residents = new LinkedHashSet<>();
        public final List<PendingProduction> pendingProduction = new ArrayList<>();
        public final List<PendingCollection> pendingCollections = new ArrayList<>();
        public final CompoundTag mealTables = new CompoundTag();
        public UUID mealCourier;
        public long lastCollectionPeriod = Long.MIN_VALUE;
        public long lastQueuedCollectionPeriod = Long.MIN_VALUE;
        Home(ResourceKey<Level> dim, BlockPos p) { dimension=dim; pos=p.immutable(); }

        public boolean contains(BlockPos feet) {
            int radius = size / 2;
            return Math.abs(feet.getX() - pos.getX()) <= radius
                && Math.abs(feet.getZ() - pos.getZ()) <= radius
                && feet.getY() > pos.getY() && feet.getY() <= pos.getY() + height;
        }

        public int height() { return height; }
        public BlockPos minCorner() { return pos.offset(-size / 2, 1, -size / 2); }
        public BlockPos maxCorner() { return pos.offset(size / 2, height, size / 2); }
        public AABB bounds() { return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(minCorner()), net.minecraft.world.phys.Vec3.atLowerCornerOf(maxCorner().offset(1, 1, 1))); }
        public Iterable<BlockPos> cells() { return BlockPos.betweenClosed(minCorner(), maxCorner()); }
    }
    public record PendingProduction(long dueGameTime, long period) {}
    public record PendingCollection(long dueGameTime, long period) {}
    private final Map<String, Home> homes = new LinkedHashMap<>();
    private final Map<ResourceKey<Level>, Map<Long, List<Home>>> homesByChunk = new HashMap<>();
    private boolean homesByChunkReady;

    /** A spatial lookup only. This does not load the anchor or any neighboring chunk. */
    public boolean residentialAt(ResourceKey<Level> dimension, BlockPos feet) {
        indexHomes();
        var chunks = homesByChunk.get(dimension);
        if (chunks == null) return false;
        var candidates = chunks.get(ChunkPos.asLong(feet));
        if (candidates == null) return false;
        for (Home home : candidates) if (home.contains(feet)) return true;
        return false;
    }
    public Collection<Home> near(ResourceKey<Level> dimension, BlockPos center, int radius) {
        indexHomes();
        var chunks=homesByChunk.get(dimension);
        if (chunks==null) return List.of();
        var result=new LinkedHashSet<Home>();
        for (int x=SectionPos.blockToSectionCoord(center.getX()-radius);
             x<=SectionPos.blockToSectionCoord(center.getX()+radius);x++) {
            for (int z=SectionPos.blockToSectionCoord(center.getZ()-radius);
                 z<=SectionPos.blockToSectionCoord(center.getZ()+radius);z++) {
                var homesInChunk=chunks.get(ChunkPos.asLong(x,z));
                if (homesInChunk!=null) result.addAll(homesInChunk);
            }
        }
        return result;
    }

    private void indexHomes() {
        if (!homesByChunkReady) {
            homesByChunk.clear();
            for (Home home : homes.values()) {
                int radius = home.size / 2;
                var chunks = homesByChunk.computeIfAbsent(home.dimension, key -> new HashMap<>());
                for (int x = SectionPos.blockToSectionCoord(home.pos.getX() - radius);
                        x <= SectionPos.blockToSectionCoord(home.pos.getX() + radius); x++) {
                    for (int z = SectionPos.blockToSectionCoord(home.pos.getZ() - radius);
                            z <= SectionPos.blockToSectionCoord(home.pos.getZ() + radius); z++) {
                        chunks.computeIfAbsent(ChunkPos.asLong(x, z), key -> new ArrayList<>()).add(home);
                    }
                }
            }
            homesByChunkReady = true;
        }
    }

    private final Map<UUID, String> owners = new HashMap<>();
    /** Stable identity copied in the villager's persistent NBT by capture/release mods. */
    private final Map<UUID, UUID> residentIdentityOwners = new HashMap<>();
    private final Map<UUID, UUID> residentIdentityByVillager = new HashMap<>();
    private final Map<UUID, BedClaim> bedsByVillager = new HashMap<>();
    private final Map<String, UUID> bedOwners = new HashMap<>();
    private final Map<UUID, String> residentNames = new HashMap<>();
    /** Name state captured at link time; managedName is null until the mod assigns a name. */
    private final Map<UUID, ResidentNameState> residentNameStates = new HashMap<>();
    /** Restores a resident's pre-link name when an unloaded villager next joins the level. */
    private final Map<UUID, ResidentNameState> pendingNameRestorations = new HashMap<>();
    /** Legacy queue from saves created before name-state records were introduced. */
    private final Set<UUID> pendingDefaultNameRemoval = new HashSet<>();
    /** PNG textures are persisted by villager UUID and removed whenever the resident is unlinked. */
    private final Map<UUID, ResidentSkin> residentSkins = new HashMap<>();
    public enum SkinOrigin { ORIGINAL, AUTOMATIC, MANUAL }
    private final Map<UUID,SkinOrigin> skinOrigins = new HashMap<>();

    public SkinOrigin skinOrigin(UUID id){
        return skinOrigins.getOrDefault(id,residentSkins.containsKey(id)?SkinOrigin.MANUAL:SkinOrigin.ORIGINAL);
    }

    /** Per-resident visual opacity; absent legacy entries default to fully opaque. */
    private final Map<UUID, Integer> residentOpacities = new HashMap<>();
    /** Per-resident visual geometry; legacy residents are traditional by default. */
    private final Map<UUID, ResidentModelType> residentModels = new HashMap<>();
    /** Last known age category, needed when a resident's entity chunk is unloaded at dawn. */
    private final Map<UUID, Boolean> residentBabyStates = new HashMap<>();
    private final Map<UUID, Integer> residentHunger = new HashMap<>();
    /** Per-resident fragment balance; in-transit fragments still count against the cap. */
    private final Map<UUID, Integer> residentFragmentBalances = new HashMap<>();
    private final Map<UUID, Integer> residentFragmentsInTransit = new HashMap<>();
    private final Map<UUID, Long> residentLinkedAtGameTime = new HashMap<>();
    /** Retained when reading/writing saves from versions that used a tick interval. */
    private final Map<String, Long> lastAcceptedDawnGameTime = new HashMap<>();
    /** Last accepted absolute day period per dimension; independent of an arbitrary tick throttle. */
    private final Map<String, Long> lastAcceptedDawnPeriod = new HashMap<>();
    /** Monotonic per-world event IDs allow several deliberately triggered dawns in one day. */
    private long nextProductionDawnEventId = 1L;
    public record BedClaim(ResourceKey<Level> dimension, BlockPos home, BlockPos bed) {}
    public record ResidentNameState(String originalName, boolean originalVisible, String managedName) {}
    public record ResidentSkin(String key, byte[] png, SkinApplicationMode mode) {
        public ResidentSkin(String key, byte[] png) { this(key, png, SkinApplicationMode.COMPLETE); }
        public ResidentSkin { png = png.clone(); }
        @Override public byte[] png() { return png.clone(); }
    }
    private static String key(ResourceKey<Level> dim, BlockPos pos) { return dim.identifier()+"|"+pos.asLong(); }
    public BedClaim bedClaim(UUID villager){return bedsByVillager.get(villager);}
    public UUID bedOwner(ResourceKey<Level> dim,BlockPos bed){return bedOwners.get(key(dim,bed));}
    public boolean isBedReserved(ResourceKey<Level> dim,BlockPos bed,UUID villager){UUID owner=bedOwners.get(key(dim,bed));return owner!=null&&!owner.equals(villager);}
    public boolean ownsBed(ResourceKey<Level> dim,BlockPos bed,UUID villager){return villager.equals(bedOwner(dim,bed));}
    public boolean reserveBed(UUID villager,ResourceKey<Level> dim,BlockPos home,BlockPos bed){String k=key(dim,bed);UUID owner=bedOwners.get(k);if(owner!=null&&!owner.equals(villager))return false;releaseBed(villager);bedsByVillager.put(villager,new BedClaim(dim,home.immutable(),bed.immutable()));bedOwners.put(k,villager);setDirty();return true;}
    public void releaseBed(UUID villager){BedClaim old=bedsByVillager.remove(villager);if(old!=null){bedOwners.remove(key(old.dimension(),old.bed()),villager);setDirty();}}
    public static ResidenceData get(ServerLevel level) { return KraftSavedData.get(level.getServer().overworld(), TYPE); }
    public Home home(ResourceKey<Level> dim, BlockPos pos) {
        String k=key(dim,pos); Home h=homes.get(k);
        if(h==null){h=new Home(dim,pos);homes.put(k,h);homesByChunkReady=false;setDirty();}
        return h;
    }
    public Home home(ServerLevel level, BlockPos pos) {
        Home existing = existingHome(level.dimension(), pos);
        if (existing != null) return existing;
        var block = level.hasChunkAt(pos) ? level.getBlockEntity(pos) : null;
        int width = MIN_SIZE;
        int height = MIN_HEIGHT;
        if (block instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity anchor) {
            width = anchor.getSize();
            height = anchor.getHeight();
        }
        Home created = home(level.dimension(), pos);
        created.size = width;
        created.height = height;
        return created;
    }
    public Home existingHome(ResourceKey<Level> dim, BlockPos pos) { return homes.get(key(dim,pos)); }
    public Home owner(UUID villager) { String k=owners.get(villager); return k==null?null:homes.get(k); }
    public int size(Home h) { return h.size; }
    public String residentName(UUID id) { return residentNames.getOrDefault(id, "Aldeão"); }
    public ResidentSkin residentSkin(UUID id) { ResidentSkin skin=residentSkins.get(id);return skin==null?null:new ResidentSkin(skin.key(),skin.png(),skin.mode()); }
    public int residentOpacity(UUID id) { return residentOpacities.getOrDefault(id,100); }
    public boolean residentIsBaby(UUID id) { return residentBabyStates.getOrDefault(id,false); }
    public int residentHunger(UUID id) {
        return residentHunger.getOrDefault(id, br.com.residenciasaldeoes.ResidentHunger.MAX);
    }

    public void setResidentHunger(UUID id, int hunger) {
        int max = br.com.residenciasaldeoes.ResidentHunger.MAX;
        int value = Math.max(0, Math.min(max, hunger));
        if (value == residentHunger(id)) return;
        if (value == max) residentHunger.remove(id);
        else residentHunger.put(id, value);
        setDirty();
    }

    public void forgetResidentHunger(UUID id) {
        if (residentHunger.remove(id) != null) setDirty();
    }
    public int residentFragmentBalance(UUID id) { return residentFragmentBalances.getOrDefault(id,0); }
    public int residentFragmentsInTransit(UUID id) { return residentFragmentsInTransit.getOrDefault(id,0); }
    public int previewResidentFragmentCredit(UUID id,int amount) {
        return Math.min(Math.max(0,amount),Math.max(0,MAX_RESIDENT_FRAGMENT_STORAGE-residentFragmentBalance(id)));
    }
    public int creditResidentFragments(UUID id,int amount) {
        int accepted=previewResidentFragmentCredit(id,amount);
        if(accepted>0){residentFragmentBalances.put(id,residentFragmentBalance(id)+accepted);setDirty();}
        return accepted;
    }
    /** Reserves existing balance for a courier without freeing its 20-fragment capacity. */
    public List<ResidentFragmentSource> reserveResidentFragments(ResourceKey<Level> dim,BlockPos home,int amount) {
        Home residence=homes.get(key(dim,home));
        if(residence==null||amount<=0)return List.of();
        int remaining=amount;List<ResidentFragmentSource> sources=new ArrayList<>();
        for(UUID id:residence.residents){
            int available=Math.max(0,residentFragmentBalance(id)-residentFragmentsInTransit(id));
            int reserved=Math.min(available,remaining);
            if(reserved>0){residentFragmentsInTransit.put(id,residentFragmentsInTransit(id)+reserved);sources.add(new ResidentFragmentSource(id,reserved));remaining-=reserved;}
            if(remaining==0)break;
        }
        if(!sources.isEmpty())setDirty();
        return List.copyOf(sources);
    }
    /** Releases a reservation when cargo is returned to the residential output. */
    public void releaseResidentFragments(List<ResidentFragmentSource> sources) {
        boolean changed=false;
        for(ResidentFragmentSource source:sources){int held=residentFragmentsInTransit(source.resident());int released=Math.min(held,source.amount());
            if(released>0){putPositive(residentFragmentsInTransit,source.resident(),held-released);changed=true;}}
        if(changed)setDirty();
    }
    /** Removes delivered fragments from both the saved resident balance and courier reservation. */
    public List<ResidentFragmentSource> deliverResidentFragments(List<ResidentFragmentSource> sources,int amount) {
        int remaining=Math.max(0,amount);List<ResidentFragmentSource> retained=new ArrayList<>();boolean changed=false;
        for(ResidentFragmentSource source:sources){int delivered=Math.min(source.amount(),remaining);int held=residentFragmentsInTransit(source.resident());
            int debit=Math.min(held,delivered);int balance=residentFragmentBalance(source.resident());
            putPositive(residentFragmentsInTransit,source.resident(),held-debit);putPositive(residentFragmentBalances,source.resident(),Math.max(0,balance-debit));
            remaining-=delivered;int left=source.amount()-delivered;if(left>0)retained.add(new ResidentFragmentSource(source.resident(),left));
            if(debit>0)changed=true;
        }
        if(changed)setDirty();
        return List.copyOf(retained);
    }
    /** Player withdrawals free capacity only from stock not currently carried by a courier. */
    public int consumeAvailableResidentFragments(ResourceKey<Level> dim,BlockPos home,int amount) {
        Home residence=homes.get(key(dim,home));if(residence==null||amount<=0)return 0;
        int remaining=amount;boolean changed=false;
        for(UUID id:residence.residents){int balance=residentFragmentBalance(id),available=Math.max(0,balance-residentFragmentsInTransit(id));
            int consumed=Math.min(available,remaining);if(consumed>0){putPositive(residentFragmentBalances,id,balance-consumed);remaining-=consumed;changed=true;}
            if(remaining==0)break;
        }
        if(changed)setDirty();return amount-remaining;
    }
    private static void putPositive(Map<UUID,Integer> map,UUID id,int value){if(value<=0)map.remove(id);else map.put(id,value);}
    public record ResidentFragmentSource(UUID resident,int amount) {}
    /** Refreshes the persisted age category only when this resident grows up or is first observed. */
    public void updateResidentAge(Villager villager) {
        UUID id=villager.getUUID();
        if(owner(id)==null)return;
        boolean baby=villager.isBaby();
        Boolean previous=residentBabyStates.put(id,baby);
        if(previous==null||previous!=baby)setDirty();
    }
    public void setResidentOpacity(UUID id,int opacity) { int value=Math.max(0,Math.min(100,opacity));if(value==100)residentOpacities.remove(id);else residentOpacities.put(id,value);setDirty(); }
    public ResidentModelType residentModel(UUID id) { return residentModels.getOrDefault(id,ResidentModelType.VILLAGER); }
    public void setResidentModel(UUID id,ResidentModelType type) { if(type==null||type==ResidentModelType.VILLAGER)residentModels.remove(id);else residentModels.put(id,type);setDirty(); }
    public void setResidentSkin(UUID id,String key,byte[] png,SkinApplicationMode mode) {
        saveResidentSkin(id,key,png,mode,SkinOrigin.MANUAL);
    }

    public void setAutomaticSkin(UUID id,String key,byte[] png){
        if(skinOrigin(id)!=SkinOrigin.MANUAL)saveResidentSkin(id,key,png,SkinApplicationMode.COMPLETE,
                png.length==0?SkinOrigin.ORIGINAL:SkinOrigin.AUTOMATIC);
    }

    private void saveResidentSkin(UUID id,String key,byte[] png,SkinApplicationMode mode,SkinOrigin origin){
        if(origin==SkinOrigin.ORIGINAL)skinOrigins.remove(id);
        else skinOrigins.put(id,origin);
        if(key==null||key.isBlank()||png==null||png.length==0)residentSkins.remove(id);
        else residentSkins.put(id,new ResidentSkin(key,png,mode==null?SkinApplicationMode.COMPLETE:mode));
        setDirty();
    }
    /** Changes the mode without retransmitting an existing image. */
    public boolean setResidentSkinMode(UUID id,String key,SkinApplicationMode mode) {
        ResidentSkin existing=residentSkins.get(id);
        if(existing==null||!existing.key().equals(key))return false;
        skinOrigins.put(id,SkinOrigin.MANUAL);
        residentSkins.put(id,new ResidentSkin(existing.key(),existing.png(),mode==null?SkinApplicationMode.COMPLETE:mode));
        setDirty();
        return true;
    }
    public void applyPendingNameRestoration(Villager villager) {
        UUID id=villager.getUUID();ResidentNameState state=pendingNameRestorations.remove(id);
        if(state!=null){restoreName(villager,state);setDirty();}
        // Older saves queued only IDs known to have received a mod-generated name.
        if(pendingDefaultNameRemoval.remove(id)){villager.setCustomName(null);villager.setCustomNameVisible(false);setDirty();}
    }
    public void applyResidentName(Villager villager) {
        UUID id=villager.getUUID();
        if(owner(id)==null)return;
        ResidentNameState state=residentNameStates.get(id);
        String name=state!=null&&state.managedName()!=null?state.managedName():residentName(id);
        if(!villager.hasCustomName()||!name.equals(villager.getCustomName().getString()))villager.setCustomName(net.minecraft.network.chat.Component.literal(name));
        villager.setCustomNameVisible(true);
    }
    private void setResidentName(UUID id, String name) { residentNames.put(id,cleanName(name));setDirty(); }
    public void renameResident(UUID id,String name){String clean=cleanName(name);residentNames.put(id,clean);ResidentNameState state=residentNameStates.get(id);if(state!=null)residentNameStates.put(id,new ResidentNameState(state.originalName(),state.originalVisible(),clean));setDirty();}
    private static String cleanName(String name){String clean=name==null?"":name.trim();if(clean.isEmpty())clean="Aldeão";return clean.length()>64?clean.substring(0,64):clean;}
    public boolean setSize(Home h, int size) { return setDimensions(h, size, h.height); }

    public boolean setDimensions(Home h, int size, int height) {
        if (!validSize(size) || !validHeight(height)) return false;
        if (size < h.size && h.residents.size() > capacityFor(size)) return false;
        if (size == h.size && height == h.height) return true;
        if (size != h.size) homesByChunkReady = false;
        h.size = size;
        h.height = height;
        setDirty();
        return true;
    }
    public int capacity(Home h) { return capacityFor(h.size); }
    public static int capacityFor(int size) { return validSize(size) ? (size - 1) / 2 : 1; }
    public static boolean validSize(int size) { return size >= MIN_SIZE && size <= MAX_SIZE && size % 2 == 1; }
    public static boolean validHeight(int height) { return height >= MIN_HEIGHT && height <= MAX_HEIGHT; }
    public static int savedSize(CompoundTag tag) {
        int size = tag.getIntOr("size", 0);
        return validSize(size) ? size : MIN_SIZE;
    }
    public static int savedHeight(CompoundTag tag) {
        int height = tag.getIntOr("height", 0);
        return validHeight(height) ? height : savedSize(tag);
    }
    public String link(ServerLevel level, BlockPos pos, Villager v) {
        Home h=home(level,pos); Home existing=owner(v.getUUID());
        if(existing!=null) return "already";
        if(h.residents.size()>=capacity(h)) return "full";
        UUID id=v.getUUID();UUID identity=UUID.randomUUID();h.residents.add(id);owners.put(id,key(level.dimension(),pos));residentIdentityOwners.put(identity,id);residentIdentityByVillager.put(id,identity);residentBabyStates.put(id,v.isBaby());v.getPersistentData().store("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC,identity);residentLinkedAtGameTime.put(id,level.getServer().overworld().getGameTime());
        String originalName=v.hasCustomName()?v.getCustomName().getString():null;boolean originalVisible=v.isCustomNameVisible();
        String displayName=originalName==null?"Aldeão":originalName;
        residentNameStates.put(id,new ResidentNameState(originalName,originalVisible,originalName==null?displayName:null));
        setResidentName(id,displayName);
        if(originalName==null)v.setCustomName(net.minecraft.network.chat.Component.literal(displayName));
        v.setCustomNameVisible(true);
        br.com.kraftcity.military.Military.residentHealth(level,v);
        setDirty(); return "ok";
    }
    /** Reorders only this home's resident UUIDs. The final index is clamped to its current list. */
    public boolean reorderResident(ResourceKey<Level> dim,BlockPos pos,UUID resident,int destinationIndex) {
        Home h=homes.get(key(dim,pos));
        if(h==null||resident==null)return false;
        List<UUID> order=new ArrayList<>(h.residents);
        int from=order.indexOf(resident);
        if(from<0)return false;
        int to=Math.max(0,Math.min(order.size()-1,destinationIndex));
        if(from!=to){order.remove(from);order.add(to,resident);h.residents.clear();h.residents.addAll(order);setDirty();}
        return true;
    }
    public void unlink(ServerLevel level, UUID id) {
        unlink(level,id,level.getEntity(id) instanceof LivingEntity living?living:null);
    }
    /** Removes a resident after vanilla entity conversion, applying only its tracked mod name to the replacement. */
    public void unlinkConverted(ServerLevel level,Villager original,LivingEntity replacement){
        unlink(level,original.getUUID(),replacement);
    }
    private void unlink(ServerLevel level,UUID id,LivingEntity entity) {
        if(entity instanceof Villager villager){
            var tag=villager.getPersistentData();
            boolean hasResidentialRoute=tag.contains("residenciasaldeoes_night_door_task")
                    ||tag.getBooleanOr("residenciasaldeoes_home_return_active", false)
                    ||tag.getBooleanOr("residenciasaldeoes_home_return_forced", false);
            boolean wasSleeping=villager.isSleeping();
            if(wasSleeping)villager.stopSleeping();
            if(hasResidentialRoute||wasSleeping){
                villager.getNavigation().stop();
                villager.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
                villager.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
            }
            tag.remove("residenciasaldeoes_night_door_task");
            tag.remove("residenciasaldeoes_night_door_resume");
            tag.remove("residenciasaldeoes_home_return_active");
            tag.remove("residenciasaldeoes_home_return_forced");
            tag.remove("residenciasaldeoes_home_return_started");
            tag.remove("residenciasaldeoes_home_return_last_attempt");
            tag.remove("residenciasaldeoes_home_return_last_search");
            tag.remove("residenciasaldeoes_home_return_home");
            tag.remove("residenciasaldeoes_home_return_target");
            tag.remove("residenciasaldeoes_home_return_target_x");
            tag.remove("residenciasaldeoes_home_return_target_y");
            tag.remove("residenciasaldeoes_home_return_target_z");
            tag.remove("residenciasaldeoes_bed_retry_after");
        }
        ResidentNameState state=residentNameStates.get(id);
        if(state!=null){if(entity!=null)restoreName(entity,state);else pendingNameRestorations.put(id,state);}
        else if(pendingDefaultNameRemoval.remove(id)){
            ResidentNameState legacyDefault=new ResidentNameState(null,false,residentName(id));
            if(entity!=null)restoreName(entity,legacyDefault);else pendingNameRestorations.put(id,legacyDefault);
        }
        unlink(id);
        if(entity instanceof Villager villager)br.com.kraftcity.military.Military.residentHealth(level,villager);
    }
    public void unlink(UUID id) { net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new br.com.kraftcity.api.ResidentUnlinkedEvent(id));releaseBed(id);residentBabyStates.remove(id);residentFragmentBalances.remove(id);residentFragmentsInTransit.remove(id);skinOrigins.remove(id);boolean hadSkin=residentSkins.remove(id)!=null;boolean hadOpacity=residentOpacities.remove(id)!=null;boolean hadModel=residentModels.remove(id)!=null;boolean hadAppearance=hadSkin||hadOpacity||hadModel;if(hadAppearance)br.com.residenciasaldeoes.network.ModNetwork.clearResidentAppearance(id);residentLinkedAtGameTime.remove(id);UUID identity=residentIdentityByVillager.remove(id);if(identity!=null)residentIdentityOwners.remove(identity);Home h=owner(id); if(h!=null){h.residents.remove(id);if(id.equals(h.mealCourier))h.mealCourier=null;owners.remove(id);residentNames.remove(id);residentNameStates.remove(id);setDirty();} }
    /** Rebinds a captured resident when a capture mod recreates it with another UUID. */
    public boolean reconcileCapturedResident(ServerLevel level,Villager villager){
        UUID id=villager.getUUID();CompoundTag persistent=villager.getPersistentData();UUID identity=persistent.read("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC).isPresent()?persistent.read("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;
        UUID current=identity==null?null:residentIdentityOwners.get(identity);
        if(current==null&&owner(id)!=null){
            identity=residentIdentityByVillager.get(id);
            if(identity==null){identity=id;residentIdentityByVillager.put(id,identity);residentIdentityOwners.put(identity,id);setDirty();}
            if(!persistent.read("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC).isPresent()){persistent.store("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC,identity);setDirty();}
            return true;
        }
        if(current==null)return false;
        if(current.equals(id))return owner(id)!=null;
        if(br.com.kraftcity.employment.EmploymentData.get(level).awaitingCure(current))return false;
        // A copied capture item cannot take over while the registered entity is loaded.
        for(ServerLevel serverLevel:level.getServer().getAllLevels())if(serverLevel.getEntity(current)!=null)return false;
        if(owner(id)!=null)return false;
        Home home=owner(current);if(home==null||!replaceResidentInOrder(home,current,id))return false;
        owners.remove(current);owners.put(id,key(home.dimension,home.pos));
        moveKey(residentHunger,current,id);
        if(current.equals(home.mealCourier))home.mealCourier=id;
        moveKey(residentNames,current,id);moveKey(residentNameStates,current,id);moveKey(residentSkins,current,id);moveKey(skinOrigins,current,id);moveKey(residentOpacities,current,id);moveKey(residentModels,current,id);moveKey(residentBabyStates,current,id);moveKey(residentFragmentBalances,current,id);moveKey(residentFragmentsInTransit,current,id);moveKey(residentLinkedAtGameTime,current,id);
        BedClaim claim=bedsByVillager.remove(current);if(claim!=null){bedOwners.remove(key(claim.dimension(),claim.bed()),current);bedsByVillager.put(id,claim);bedOwners.put(key(claim.dimension(),claim.bed()),id);}
        residentIdentityByVillager.remove(current);residentIdentityByVillager.put(id,identity);residentIdentityOwners.put(identity,id);
        persistent.store("residenciasaldeoes_resident_identity", net.minecraft.core.UUIDUtil.CODEC,identity);net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new br.com.kraftcity.api.ResidentIdentityChangedEvent(current,id));setDirty();return true;
    }
    private static boolean replaceResidentInOrder(Home home,UUID oldId,UUID newId){
        List<UUID> order=new ArrayList<>(home.residents);int index=order.indexOf(oldId);
        if(index<0||order.contains(newId))return false;
        order.set(index,newId);home.residents.clear();home.residents.addAll(order);return true;
    }
    private static <T> void moveKey(Map<UUID,T> map,UUID oldId,UUID newId){T value=map.remove(oldId);if(value!=null)map.put(newId,value);}
    private static void restoreName(LivingEntity villager,ResidentNameState state){
        String currentName=villager.hasCustomName()?villager.getCustomName().getString():null;
        String expected=state.managedName()!=null?state.managedName():state.originalName();
        if(!Objects.equals(currentName,expected))return;
        if(state.originalName()!=null){villager.setCustomName(net.minecraft.network.chat.Component.literal(state.originalName()));villager.setCustomNameVisible(state.originalVisible());}
        else{villager.setCustomName(null);villager.setCustomNameVisible(false);}
    }
    public void unlinkAll(ServerLevel level, ResourceKey<Level> dim, BlockPos pos) {
        Home h=homes.get(key(dim,pos)); if(h!=null) for(UUID id:new ArrayList<>(h.residents)) unlink(level,id);
        unlinkAll(dim,pos);
    }
    /** Removes resident links while preserving this anchor's identity and configuration. */
    public void unlinkResidents(ServerLevel level, ResourceKey<Level> dim, BlockPos pos) {
        Home h=homes.get(key(dim,pos));
        if(h==null)return;
        for(UUID id:new ArrayList<>(h.residents))unlink(level,id);
        // Keep the Home record (including size) in SavedData. Only resident-related
        // records are changed; the anchor block entity and per-player preview stay intact.
        setDirty();
    }
    public void unlinkAll(ResourceKey<Level> dim, BlockPos pos) { Home h=homes.remove(key(dim,pos)); if(h!=null){homesByChunkReady=false;for(UUID id:new ArrayList<>(h.residents)){net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new br.com.kraftcity.api.ResidentUnlinkedEvent(id));owners.remove(id);UUID identity=residentIdentityByVillager.remove(id);if(identity!=null)residentIdentityOwners.remove(identity);releaseBed(id);residentNames.remove(id);residentNameStates.remove(id);residentBabyStates.remove(id);residentFragmentBalances.remove(id);residentFragmentsInTransit.remove(id);residentLinkedAtGameTime.remove(id);skinOrigins.remove(id);boolean hadSkin=residentSkins.remove(id)!=null;boolean hadOpacity=residentOpacities.remove(id)!=null;boolean hadModel=residentModels.remove(id)!=null;if(hadSkin||hadOpacity||hadModel)br.com.residenciasaldeoes.network.ModNetwork.clearResidentAppearance(id);}setDirty();} }
    public int count(ResourceKey<Level> dim, BlockPos pos) { Home h=homes.get(key(dim,pos)); return h==null?0:h.residents.size(); }
    public Set<UUID> residents(ResourceKey<Level> dim, BlockPos pos) { Home h=homes.get(key(dim,pos)); return h==null?Set.of():Collections.unmodifiableSet(h.residents); }
    public Collection<Home> homes(){return homes.values();}
    public long residentLinkedAtGameTime(UUID id,long currentGameTime){Long linked=residentLinkedAtGameTime.get(id);if(linked==null){residentLinkedAtGameTime.put(id,currentGameTime);setDirty();return currentGameTime;}return linked;}
    /** Allocates a unique ID for each detected dawn; IDs are persisted with queued production work. */
    public long nextProductionDawnEventId(){
        long eventId=nextProductionDawnEventId++;
        setDirty();
        return eventId;
    }
    public void queueProductionDawn(Home home,long dueGameTime,long eventId){PendingProduction task=new PendingProduction(dueGameTime,eventId);if(!home.pendingProduction.contains(task)){home.pendingProduction.add(task);home.pendingProduction.sort(Comparator.comparingLong(PendingProduction::dueGameTime));setDirty();}}
    public void completeProductionDawn(Home home,PendingProduction task){if(home.pendingProduction.remove(task))setDirty();}
    public boolean queueCollection(Home home,long eventId,long dueGameTime){if(eventId<=home.lastQueuedCollectionPeriod)return false;home.pendingCollections.add(new PendingCollection(dueGameTime,eventId));home.pendingCollections.sort(Comparator.comparingLong(PendingCollection::dueGameTime));home.lastQueuedCollectionPeriod=eventId;setDirty();return true;}
    public PendingCollection dueCollection(Home home,long currentGameTime){return home.pendingCollections.stream().filter(task->task.dueGameTime()<=currentGameTime&&task.period()>home.lastCollectionPeriod).min(Comparator.comparingLong(PendingCollection::dueGameTime)).orElse(null);}
    public void completeCollection(Home home,PendingCollection task){if(home.pendingCollections.remove(task)){home.lastCollectionPeriod=Math.max(home.lastCollectionPeriod,task.period());setDirty();}}
    public boolean acceptCollectionPeriod(Home home,long period){if(period<=home.lastCollectionPeriod)return false;home.lastCollectionPeriod=period;setDirty();return true;}
    public CompoundTag save(CompoundTag root) {
        var hunger = new ListTag();
        residentHunger.forEach((resident, value) -> {
            var entry = new CompoundTag();
            entry.store("resident", net.minecraft.core.UUIDUtil.CODEC, resident);
            entry.putInt("value", value);
            hunger.add(entry);
        });
        root.put("resident_hunger", hunger);
        root.putInt("resident_hunger_scale", br.com.residenciasaldeoes.ResidentHunger.MAX);
        ListTag list=new ListTag();
        for(var e:homes.entrySet()){Home h=e.getValue();CompoundTag t=new CompoundTag();t.putString("dimension",h.dimension.identifier().toString());t.putLong("pos",h.pos.asLong());t.putInt("size",h.size);t.putInt("height",h.height);if(!h.mealTables.isEmpty())t.put("meal_tables",h.mealTables.copy());if(h.mealCourier!=null)t.store("meal_courier", net.minecraft.core.UUIDUtil.CODEC,h.mealCourier);t.putLong("last_emerald_collection_period",h.lastCollectionPeriod);t.putLong("last_queued_emerald_collection_period",h.lastQueuedCollectionPeriod);ListTag production=new ListTag();for(PendingProduction task:h.pendingProduction){CompoundTag pendingTask=new CompoundTag();pendingTask.putLong("due",task.dueGameTime());pendingTask.putLong("period",task.period());production.add(pendingTask);}t.put("pending_production_tasks",production);ListTag collections=new ListTag();for(PendingCollection task:h.pendingCollections){CompoundTag pendingTask=new CompoundTag();pendingTask.putLong("due",task.dueGameTime());pendingTask.putLong("period",task.period());collections.add(pendingTask);}t.put("pending_emerald_collections",collections);ListTag ids=new ListTag();for(UUID id:h.residents){CompoundTag u=new CompoundTag();u.store("id", net.minecraft.core.UUIDUtil.CODEC,id);u.store("resident_identity", net.minecraft.core.UUIDUtil.CODEC,residentIdentityByVillager.getOrDefault(id,id));u.putBoolean("resident_is_baby",residentBabyStates.getOrDefault(id,false));u.putInt("resident_fragments",residentFragmentBalance(id));u.putInt("resident_fragments_in_transit",residentFragmentsInTransit(id));u.putString("name",residentName(id));Long linkedAt=residentLinkedAtGameTime.get(id);if(linkedAt!=null)u.putLong("linked_at_game_time",linkedAt);ResidentNameState state=residentNameStates.get(id);if(state!=null){CompoundTag ns=new CompoundTag();ns.putBoolean("has_original_name",state.originalName()!=null);if(state.originalName()!=null)ns.putString("original_name",state.originalName());ns.putBoolean("original_visible",state.originalVisible());ns.putBoolean("has_managed_name",state.managedName()!=null);if(state.managedName()!=null)ns.putString("managed_name",state.managedName());u.put("name_state",ns);}u.putBoolean("mod_default_name",state!=null&&state.originalName()==null&&state.managedName()!=null);ResidentSkin skin=residentSkins.get(id);if(skinOrigins.containsKey(id))u.putString("skin_origin",skinOrigin(id).name());if(skin!=null){u.putString("skin_key",skin.key());if(isZip(skin.png()))u.putByteArray("skin_bundle",skin.png());else u.putByteArray("skin_png",skin.png());u.putString("skin_mode",skin.mode().name());}int opacity=residentOpacity(id);if(opacity!=100)u.putByte("skin_opacity",(byte)opacity);ResidentModelType model=residentModel(id);if(model!=ResidentModelType.VILLAGER)u.putString("model_type",model.name());ids.add(u);}t.put("residents",ids);list.add(t);}
        root.put("homes",list);root.putLong("next_production_dawn_event_id",nextProductionDawnEventId);CompoundTag dawns=new CompoundTag();lastAcceptedDawnGameTime.forEach(dawns::putLong);root.put("last_accepted_production_dawn",dawns);CompoundTag periods=new CompoundTag();lastAcceptedDawnPeriod.forEach(periods::putLong);root.put("last_accepted_production_period",periods);ListTag claims=new ListTag();for(var e:bedsByVillager.entrySet()){BedClaim c=e.getValue();CompoundTag t=new CompoundTag();t.store("villager", net.minecraft.core.UUIDUtil.CODEC,e.getKey());t.putString("dimension",c.dimension().identifier().toString());t.putLong("home",c.home().asLong());t.putLong("bed",c.bed().asLong());claims.add(t);}root.put("bed_claims",claims);ListTag pending=new ListTag();for(var e:pendingNameRestorations.entrySet()){CompoundTag t=new CompoundTag();t.store("id", net.minecraft.core.UUIDUtil.CODEC,e.getKey());writeNameState(t,e.getValue());pending.add(t);}root.put("pending_name_restorations",pending);ListTag legacyPending=new ListTag();for(UUID id:pendingDefaultNameRemoval){CompoundTag t=new CompoundTag();t.store("id", net.minecraft.core.UUIDUtil.CODEC,id);legacyPending.add(t);}root.put("pending_name_removal",legacyPending);return root;
    }
    private static void writeNameState(CompoundTag t,ResidentNameState state){t.putBoolean("has_original_name",state.originalName()!=null);if(state.originalName()!=null)t.putString("original_name",state.originalName());t.putBoolean("original_visible",state.originalVisible());t.putBoolean("has_managed_name",state.managedName()!=null);if(state.managedName()!=null)t.putString("managed_name",state.managedName());}
    private static ResidentNameState readNameState(CompoundTag t){String original=t.getBooleanOr("has_original_name", false)?t.getStringOr("original_name", ""):null;String managed=t.getBooleanOr("has_managed_name", false)?t.getStringOr("managed_name", ""):null;return new ResidentNameState(original,t.getBooleanOr("original_visible", false),managed);}
    public static ResidenceData load(CompoundTag root) {
        ResidenceData d=new ResidenceData(); ListTag list=root.getListOrEmpty("homes");
        for (var saved : root.getListOrEmpty("resident_hunger")) {
            var entry = (CompoundTag) saved;
            if (entry.read("resident", net.minecraft.core.UUIDUtil.CODEC).isPresent() && br.com.kraftcity.persistence.NbtTypes.contains(entry, "value", Tag.TAG_INT)) {
                int max = br.com.residenciasaldeoes.ResidentHunger.MAX;
                int oldScale = br.com.kraftcity.persistence.NbtTypes.contains(root, "resident_hunger_scale", Tag.TAG_INT)
                        ? Math.max(1, root.getIntOr("resident_hunger_scale", 0)) : 20;
                int oldValue = Math.max(0, Math.min(oldScale, entry.getIntOr("value", 0)));
                int value = (int) Math.round((double) oldValue * max / oldScale);
                if (value < max) d.residentHunger.put(entry.read("resident", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), value);
            }
        }
        for(int n=0;n<list.size();n++){CompoundTag t=list.getCompoundOrEmpty(n);try{ResourceKey<Level> dim=ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.Identifier.parse(t.getStringOr("dimension", "")));Home h=new Home(dim,BlockPos.of(t.getLongOr("pos", 0L)));h.mealTables.merge(t.getCompoundOrEmpty("meal_tables"));if(t.read("meal_courier", net.minecraft.core.UUIDUtil.CODEC).isPresent())h.mealCourier=t.read("meal_courier", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();h.size=savedSize(t);h.height=savedHeight(t);h.lastCollectionPeriod=br.com.kraftcity.persistence.NbtTypes.contains(t, "last_emerald_collection_period", Tag.TAG_LONG)?t.getLongOr("last_emerald_collection_period", 0L):Long.MIN_VALUE;h.lastQueuedCollectionPeriod=br.com.kraftcity.persistence.NbtTypes.contains(t, "last_queued_emerald_collection_period", Tag.TAG_LONG)?t.getLongOr("last_queued_emerald_collection_period", 0L):h.lastCollectionPeriod;ListTag tasks=t.getListOrEmpty("pending_production_tasks");for(int j=0;j<tasks.size();j++){CompoundTag pending=tasks.getCompoundOrEmpty(j);h.pendingProduction.add(new PendingProduction(pending.getLongOr("due", 0L),pending.getLongOr("period", 0L)));}if(!t.contains("pending_production_tasks")){ListTag legacy=t.getListOrEmpty("pending_production_dawns");for(int j=0;j<legacy.size();j++)h.pendingProduction.add(new PendingProduction(((net.minecraft.nbt.LongTag)legacy.get(j)).longValue(),Long.MIN_VALUE));}ListTag collections=t.getListOrEmpty("pending_emerald_collections");for(int j=0;j<collections.size();j++){CompoundTag pending=collections.getCompoundOrEmpty(j);h.pendingCollections.add(new PendingCollection(pending.getLongOr("due", 0L),pending.getLongOr("period", 0L)));}ListTag ids=t.getListOrEmpty("residents");for(int i=0;i<ids.size();i++){CompoundTag u=ids.getCompoundOrEmpty(i);UUID id=u.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();UUID identity=u.read("resident_identity", net.minecraft.core.UUIDUtil.CODEC).isPresent()?u.read("resident_identity", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():id;h.residents.add(id);d.owners.put(id,key(dim,h.pos));d.residentIdentityOwners.put(identity,id);d.residentIdentityByVillager.put(id,identity);if(br.com.kraftcity.persistence.NbtTypes.contains(u, "resident_is_baby", Tag.TAG_BYTE))d.residentBabyStates.put(id,u.getBooleanOr("resident_is_baby", false));int fragments=Math.max(0,Math.min(MAX_RESIDENT_FRAGMENT_STORAGE,u.getIntOr("resident_fragments", 0)));int inTransit=Math.max(0,Math.min(fragments,u.getIntOr("resident_fragments_in_transit", 0)));if(fragments>0)d.residentFragmentBalances.put(id,fragments);if(inTransit>0)d.residentFragmentsInTransit.put(id,inTransit);if(br.com.kraftcity.persistence.NbtTypes.contains(u, "linked_at_game_time", Tag.TAG_LONG))d.residentLinkedAtGameTime.put(id,u.getLongOr("linked_at_game_time", 0L));String name=u.contains("name")?u.getStringOr("name", ""):"Aldeão";d.residentNames.put(id,name);if(br.com.kraftcity.persistence.NbtTypes.contains(u, "name_state", Tag.TAG_COMPOUND))d.residentNameStates.put(id,readNameState(u.getCompoundOrEmpty("name_state")));else if(u.getBooleanOr("mod_default_name", false))d.residentNameStates.put(id,new ResidentNameState(null,false,name));else d.residentNameStates.put(id,new ResidentNameState(name,true,null));if(br.com.kraftcity.persistence.NbtTypes.contains(u, "skin_origin", Tag.TAG_STRING)){try{d.skinOrigins.put(id,SkinOrigin.valueOf(u.getStringOr("skin_origin", "")));}catch(IllegalArgumentException ignored){}}String skinKey=u.getStringOr("skin_key", "");byte[] payload=br.com.kraftcity.persistence.NbtTypes.contains(u, "skin_bundle", Tag.TAG_BYTE_ARRAY)?u.getByteArray("skin_bundle").orElseGet(() -> new byte[0]):u.getByteArray("skin_png").orElseGet(() -> new byte[0]);if(!skinKey.isEmpty()&&payload.length>0&&payload.length<=br.com.residenciasaldeoes.data.WardrobePackage.MAX_ARCHIVE_BYTES)d.residentSkins.put(id,new ResidentSkin(skinKey,payload,"PARTIAL".equals(u.getStringOr("skin_mode", ""))?SkinApplicationMode.PARTIAL:SkinApplicationMode.COMPLETE));if(br.com.kraftcity.persistence.NbtTypes.contains(u, "skin_opacity", Tag.TAG_BYTE)){int opacity=u.getByteOr("skin_opacity", (byte) 0)&255;if(opacity<100)d.residentOpacities.put(id,opacity);}try{ResidentModelType model=ResidentModelType.valueOf(u.getStringOr("model_type", ""));if(model!=ResidentModelType.VILLAGER)d.residentModels.put(id,model);}catch(IllegalArgumentException ignored){} }d.homes.put(key(dim,h.pos),h);}catch(Exception ignored){}}
        CompoundTag dawns=root.getCompoundOrEmpty("last_accepted_production_dawn");for(String dimension:dawns.keySet())d.lastAcceptedDawnGameTime.put(dimension,dawns.getLongOr(dimension, 0L));CompoundTag periods=root.getCompoundOrEmpty("last_accepted_production_period");for(String dimension:periods.keySet())d.lastAcceptedDawnPeriod.put(dimension,periods.getLongOr(dimension, 0L));
        long greatestLegacyId=0L;
        for(Home home:d.homes.values()){
            greatestLegacyId=Math.max(greatestLegacyId,home.lastQueuedCollectionPeriod);
            greatestLegacyId=Math.max(greatestLegacyId,home.lastCollectionPeriod);
            for(PendingProduction task:home.pendingProduction)greatestLegacyId=Math.max(greatestLegacyId,task.period());
            for(PendingCollection task:home.pendingCollections)greatestLegacyId=Math.max(greatestLegacyId,task.period());
        }
        for(long period:d.lastAcceptedDawnPeriod.values())greatestLegacyId=Math.max(greatestLegacyId,period);
        d.nextProductionDawnEventId=br.com.kraftcity.persistence.NbtTypes.contains(root, "next_production_dawn_event_id", Tag.TAG_LONG)
                ?Math.max(root.getLongOr("next_production_dawn_event_id", 0L),greatestLegacyId+1L)
                :greatestLegacyId+1L;
        ListTag claims=root.getListOrEmpty("bed_claims");for(int i=0;i<claims.size();i++){CompoundTag t=claims.getCompoundOrEmpty(i);try{UUID id=t.read("villager", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();ResourceKey<Level> dim=ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.Identifier.parse(t.getStringOr("dimension", "")));BlockPos home=BlockPos.of(t.getLongOr("home", 0L)),bed=BlockPos.of(t.getLongOr("bed", 0L));if(d.owner(id)!=null&&d.bedOwners.putIfAbsent(key(dim,bed),id)==null)d.bedsByVillager.put(id,new BedClaim(dim,home,bed));}catch(Exception ignored){}}ListTag pending=root.getListOrEmpty("pending_name_restorations");for(int i=0;i<pending.size();i++)try{CompoundTag t=pending.getCompoundOrEmpty(i);d.pendingNameRestorations.put(t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),readNameState(t));}catch(Exception ignored){}ListTag legacy=root.getListOrEmpty("pending_name_removal");for(int i=0;i<legacy.size();i++)try{d.pendingDefaultNameRemoval.add(legacy.getCompoundOrEmpty(i).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());}catch(Exception ignored){}return d;
    }
    private static boolean isZip(byte[] data){return data.length>3&&data[0]=='P'&&data[1]=='K';}
}

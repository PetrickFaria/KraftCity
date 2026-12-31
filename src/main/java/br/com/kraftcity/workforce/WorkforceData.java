package br.com.kraftcity.workforce;

import br.com.kraftcity.military.Military;
import br.com.kraftcity.military.MilitaryRole;
import br.com.kraftcity.persistence.ItemStackNbt;
import br.com.kraftcity.persistence.KraftSavedData;
import com.mojang.serialization.DynamicOps;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import br.com.kraftcity.employment.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Server-owned, cross-dimension store, independent of residential data and GUI.
 * Access/mutation must occur on the server thread. Created lazily by future callers.
 * Unknown profession/workstation identifiers are retained without activating them.
 */
public final class WorkforceData extends SavedData {
    public static final String NAME = "kraftcity_workforce";
    private static final SavedDataType<WorkforceData> TYPE = KraftSavedData.registryType(
            NAME, WorkforceData::new, WorkforceData::load, WorkforceData::save);
    private static final int SCHEMA = 1;
    private final Map<UUID, WorkerRecord> workers = new LinkedHashMap<>();
    private final Map<UUID,Long> militaryKills=new LinkedHashMap<>();
    public long soldierKills(UUID id) {
        var key = historyKey(id, Profession.SOLDIER.id());
        return key.equals(Profession.SOLDIER.id()) ? militaryKills.getOrDefault(id, 0L) : progress(id, key).kills();
    }

    public void recordSoldierKill(UUID id) {
        var key = historyKey(id, Profession.SOLDIER.id());
        if (key.equals(Profession.SOLDIER.id())) {
            militaryKills.merge(id, 1L, Long::sum);
            setDirty();
        } else recordMilitaryWork(id, key, 0, true);
    }

    public static final int XP_PARTS = 12;
    public record Progress(int level, long xp, int fraction, long kills) {
        public Progress(int level,long xp){this(level,xp,0,0);}
        public Progress(int level,long xp,int fraction){this(level,xp,fraction,0);}
        public Progress {
            if(level<0||xp<0||fraction<0||fraction>=XP_PARTS||kills<0)throw new IllegalArgumentException("Invalid progression");
        }
    }

    public void recordMilitaryWork(UUID worker, Identifier role, long xp, boolean kill) {
        var previous = progress(worker, role);
        long kills = previous.kills() + (kill && previous.kills() < Long.MAX_VALUE ? 1 : 0);
        setProgress(worker, role, new Progress(Math.max(previous.level(), Military.levelForKills(kills)),
                previous.xp() + Math.min(xp, Long.MAX_VALUE - previous.xp()), previous.fraction(), kills));
    }

    public boolean hasLegacyMilitaryHistory(UUID worker) {
        var legacy = Profession.SOLDIER.id();
        return militaryKills.containsKey(worker) || history.getOrDefault(worker, Map.of()).containsKey(legacy)
                || workers.containsKey(worker) && workers.get(worker).profession().filter(legacy::equals).isPresent();
    }

    /** An occupied post identifies which specialty can adopt old, shared soldier data. */
    public void migrateMilitary(UUID worker, MilitaryRole role) {
        var current = workers.get(worker);
        var legacy = Profession.SOLDIER.id();
        if (current == null || current.workstation().isEmpty() || current.profession().filter(legacy::equals).isEmpty()) return;
        adoptMilitaryHistory(worker, role, current);
        var key = role.historyKey();
        put(new WorkerRecord(worker, Optional.of(key), Math.max(1, progress(worker,key).level()), current.workstation(),
                current.area(), current.inventory()));
    }

    /** Only call for an old post that identifies the former worker and specialty unambiguously. */
    public void recoverFormerMilitary(UUID worker, MilitaryRole role) {
        if (!hasLegacyMilitaryHistory(worker)) return;
        var current = workers.get(worker);
        adoptMilitaryHistory(worker, role, current);
        if (current != null && current.workstation().isEmpty()
                && current.profession().filter(Profession.SOLDIER.id()::equals).isPresent()) {
            var key = role.historyKey();
            put(new WorkerRecord(worker, Optional.of(key), progress(worker,key).level(), Optional.empty(),
                    current.area(), current.inventory()));
        }
    }

    private void adoptMilitaryHistory(UUID worker, MilitaryRole role, WorkerRecord current) {
        var legacy = Profession.SOLDIER.id();
        var key = role.historyKey();
        var entries = history.computeIfAbsent(worker, ignored -> new LinkedHashMap<>());
        if (entries.containsKey(key)) return;
        var previous = entries.remove(legacy);
        long kills = militaryKills.getOrDefault(worker, 0L);
        militaryKills.remove(worker);
        int level = Military.levelForKills(kills);
        if (current != null && current.profession().filter(legacy::equals).isPresent()) level = Math.max(level,current.level());
        if (previous != null) level = Math.max(level, previous.level());
        entries.put(key, new Progress(level, previous == null ? 0 : previous.xp(),
                previous == null ? 0 : previous.fraction(), kills));
        setDirty();
    }
    private final Map<UUID,Map<Identifier,Progress>> history=new LinkedHashMap<>();
    public boolean hasEmploymentHistory(UUID worker){
        var record=workers.get(worker);
        return history.getOrDefault(worker,Map.of()).entrySet().stream()
            .anyMatch(entry -> knownProfession(entry.getKey()) && validLevel(entry.getValue().level()))
            || record!=null && validLevel(record.level()) && record.profession().filter(WorkforceData::knownProfession).isPresent();
    }

    public boolean hasEmploymentHistory(UUID worker, br.com.kraftcity.employment.Profession profession){
        return validLevel(progress(worker,profession.id()).level());
    }

    private static boolean knownProfession(Identifier id){
        return MilitaryRole.isHistoryKey(id) || java.util.Arrays.stream(Profession.values()).anyMatch(job -> job.id().equals(id));
    }

    private static boolean validLevel(int level){
        return level>=1 && level<=5;
    }
    private Identifier historyKey(UUID worker, Identifier profession) {
        if (!profession.equals(Profession.SOLDIER.id())) return profession;
        var current = workers.get(worker);
        if (current == null || current.profession().isEmpty()) return profession;
        var key = current.profession().orElseThrow();
        return MilitaryRole.isHistoryKey(key) ? key : profession;
    }

    public Progress progress(UUID worker, Identifier profession) {
        return storedProgress(worker, historyKey(worker, profession));
    }

    private Progress storedProgress(UUID worker, Identifier profession) {
        Progress saved=history.getOrDefault(worker,Map.of()).get(profession);
        if(saved!=null)return saved;
        WorkerRecord current=workers.get(worker);
        return new Progress(current!=null&&current.profession().filter(profession::equals).isPresent()?current.level():0,0);
    }
    /** Restores an exact saved or administrative value. Earned work goes through awardExperience. */
    public void setProgress(UUID worker,Identifier profession,int level,long xp){
        var old = progress(worker, profession);
        setProgress(worker, historyKey(worker, profession), new Progress(level, xp, 0, old.kills()));
    }

    public void setLevel(UUID worker,Identifier profession,int level){
        var old=progress(worker,profession);
        setProgress(worker,historyKey(worker,profession),new Progress(level,old.xp(),old.fraction(),old.kills()));
    }

    public void awardExperience(UUID worker,Profession profession,long earned){
        var old=progress(worker,profession.id());
        awardExperience(worker,profession,old,earned,old.fraction());
    }

    public void addBuilderExperience(UUID worker,int parts){
        var old=progress(worker,Profession.BUILDER.id());
        int total=old.fraction()+parts;
        awardExperience(worker,Profession.BUILDER,old,total/XP_PARTS,total%XP_PARTS);
    }

    private void awardExperience(UUID worker,Profession profession,Progress old,long earned,int fraction){
        long xp=old.xp()+Math.min(earned,Long.MAX_VALUE-old.xp());
        // Some old active records represent effective Lv1 with a stored zero.
        int level=earnedLevel(profession,Math.max(1,old.level()),xp);
        setProgress(worker,profession.id(),new Progress(level,xp,fraction));
    }

    private static int earnedLevel(Profession profession,int level,long xp){
        while(profession.canLevelUp(level,xp))level++;
        return level;
    }

    private void restoreEarnedLevels(){
        for(var entry:history.entrySet()){
            for(var profession:Profession.values()){
                // These professions stored accumulated XP while automatic advancement was disabled.
                switch(profession){
                    case FISHERMAN, AQUARIST, MINER, BUILDER, BAKER, CONFECTIONER, GRILL_COOK -> {
                        var progress=entry.getValue().get(profession.id());
                        if(progress==null)continue;
                        var worker=workers.get(entry.getKey());
                        int savedLevel=progress.level();
                        if(savedLevel==0&&worker!=null&&worker.workstation().isPresent()
                                &&worker.profession().filter(profession.id()::equals).isPresent())savedLevel=1;
                        int level=earnedLevel(profession,savedLevel,progress.xp());
                        if(level>progress.level()){
                            setProgress(entry.getKey(),profession.id(),new Progress(level,progress.xp(),progress.fraction()));
                        }
                    }
                    default -> {}
                }
            }
        }
        setDirty();
    }

    private void setProgress(UUID worker,Identifier profession,Progress progress){
        history.computeIfAbsent(worker,k->new LinkedHashMap<>()).put(profession,progress);
        WorkerRecord current=workers.get(worker);
        if(current!=null&&current.profession().filter(profession::equals).isPresent())
            workers.put(worker,new WorkerRecord(worker,current.profession(),progress.level(),current.workstation(),current.area(),current.inventory()));
        setDirty();
    }
    public boolean rebindHistory(UUID previous,UUID current){
        if(previous.equals(current))return true;
        if(workers.containsKey(current)||history.containsKey(current)||militaryKills.containsKey(current))return false;
        WorkerRecord old=workers.remove(previous);var past=history.remove(previous);
        if(old!=null)workers.put(current,new WorkerRecord(current,old.profession(),old.level(),Optional.empty(),old.area(),old.inventory()));
        if(past!=null)history.put(current,past);
        var kills=militaryKills.remove(previous);
        if(kills!=null)militaryKills.put(current,kills);
        if(old!=null||past!=null||kills!=null)setDirty();return true;
    }

    public static WorkforceData get(ServerLevel level) {
        return KraftSavedData.get(level.getServer().overworld(), TYPE);
    }

    public void preserveLastCareer(UUID worker) {
        var last = workers.get(worker);
        if (last == null || last.profession().isEmpty() || !validLevel(last.level())) return;
        var profession = last.profession().orElseThrow();
        if (!history.getOrDefault(worker, Map.of()).containsKey(profession))
            setProgress(worker, profession, new Progress(last.level(), 0));
    }

    public Optional<WorkerRecord> worker(UUID id) { return Optional.ofNullable(workers.get(id)); }
    public Collection<WorkerRecord> workers() { return List.copyOf(workers.values()); }
    public void put(WorkerRecord worker) { workers.put(worker.id(), worker); setDirty(); }
    public boolean remove(UUID id) {
        if (workers.remove(id) == null) return false;
        setDirty();
        return true;
    }

    public CompoundTag save(CompoundTag tag) {
        return save(tag, ItemStackNbt.serverOps());
    }

    private CompoundTag save(CompoundTag tag, DynamicOps<Tag> ops) {
        tag.putInt("schema", SCHEMA);
        tag.putBoolean("wolf_trainer_split",true);
        tag.putBoolean("earned_levels_restored",true);
        ListTag entries = new ListTag();
        for (WorkerRecord worker : workers.values()) {
            CompoundTag entry = new CompoundTag();
            entry.store("id", net.minecraft.core.UUIDUtil.CODEC, worker.id());
            worker.profession().ifPresent(id -> entry.putString("profession", id.toString()));
            entry.putInt("level", worker.level());
            worker.workstation().ifPresent(post -> {
                CompoundTag p = new CompoundTag();
                p.putString("type", post.type().toString());
                p.putString("dimension", post.dimension().identifier().toString());
                p.putLong("position", post.position().asLong());
                entry.put("workstation", p);
            });
            worker.area().ifPresent(area -> {
                CompoundTag a = new CompoundTag();
                a.putString("dimension", area.dimension().identifier().toString());
                a.putLong("min", area.min().asLong());
                a.putLong("max", area.max().asLong());
                entry.put("area", a);
            });
            ListTag inventory = new ListTag();
            for (ItemStack stack : worker.inventory()) inventory.add(ItemStackNbt.write(ops, stack));
            entry.put("inventory", inventory);
            entries.add(entry);
        }
        tag.put("workers", entries);
        ListTag past=new ListTag();
        history.forEach((id,professions)->professions.forEach((profession,progress)->{
            CompoundTag e=new CompoundTag();e.store("id", net.minecraft.core.UUIDUtil.CODEC,id);e.putString("profession",profession.toString());
            e.putInt("level",progress.level());e.putLong("xp",progress.xp());
            if(progress.fraction()>0)e.putInt("xp_fraction",progress.fraction());
            if (progress.kills() > 0) e.putLong("kills", progress.kills());
            past.add(e);
        }));
        tag.put("profession_history",past);
        var kills=new CompoundTag();
        militaryKills.forEach((id,count)->kills.putLong(id.toString(),count));
        tag.put("soldier_kills",kills);
        return tag;
    }

    public static WorkforceData load(CompoundTag tag) {
        return load(tag, ItemStackNbt.serverOps());
    }

    private static WorkforceData load(CompoundTag tag, DynamicOps<Tag> ops) {
        if (tag.getIntOr("schema", 0) != SCHEMA) {
            throw new IllegalArgumentException("Unsupported KraftCity workforce schema: " + tag.getIntOr("schema", 0));
        }
        WorkforceData data = new WorkforceData();
        boolean oldWolfProfession=!tag.getBooleanOr("wolf_trainer_split", false);
        for (Tag raw : tag.getListOrEmpty("workers")) {
            CompoundTag entry = (CompoundTag) raw;
            Optional<Identifier> profession = br.com.kraftcity.persistence.NbtTypes.contains(entry, "profession", Tag.TAG_STRING)
                    ? Optional.of(savedProfession(entry.getStringOr("profession", ""),oldWolfProfession)) : Optional.empty();
            Optional<Workstation> post = Optional.empty();
            if (br.com.kraftcity.persistence.NbtTypes.contains(entry, "workstation", Tag.TAG_COMPOUND)) {
                CompoundTag p = entry.getCompoundOrEmpty("workstation");
                post = Optional.of(new Workstation(savedProfession(p.getStringOr("type", ""),oldWolfProfession),
                        dimension(p), BlockPos.of(p.getLongOr("position", 0L))));
            }
            Optional<WorkArea> area = Optional.empty();
            if (br.com.kraftcity.persistence.NbtTypes.contains(entry, "area", Tag.TAG_COMPOUND)) {
                CompoundTag a = entry.getCompoundOrEmpty("area");
                area = Optional.of(new WorkArea(dimension(a), BlockPos.of(a.getLongOr("min", 0L)), BlockPos.of(a.getLongOr("max", 0L))));
            }
            List<ItemStack> inventory = new java.util.ArrayList<>();
            for (Tag stack : entry.getListOrEmpty("inventory")) inventory.add(ItemStackNbt.read(ops, (CompoundTag) stack));
            WorkerRecord worker = new WorkerRecord(entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), profession, entry.getIntOr("level", 0), post, area, inventory);
            if (data.workers.putIfAbsent(worker.id(), worker) != null) {
                throw new IllegalArgumentException("Duplicate worker UUID: " + worker.id());
            }
        }
        for(Tag raw:tag.getListOrEmpty("profession_history")){
            CompoundTag e=(CompoundTag)raw;
            data.history.computeIfAbsent(e.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),k->new LinkedHashMap<>())
                .put(savedProfession(e.getStringOr("profession", ""),oldWolfProfession),new Progress(e.getIntOr("level", 0),e.getLongOr("xp", 0L),
                    Math.clamp(e.getIntOr("xp_fraction", 0),0,XP_PARTS-1), Math.max(0,e.getLongOr("kills", 0L))));
        }
        var kills=tag.getCompoundOrEmpty("soldier_kills");
        for(var key:kills.keySet())data.militaryKills.put(UUID.fromString(key),Math.max(0,kills.getLongOr(key, 0L)));
        data.setDirty(oldWolfProfession);
        if(!tag.getBooleanOr("earned_levels_restored", false))data.restoreEarnedLevels();
        return data;
    }

    private static Identifier savedProfession(String name,boolean oldWolfProfession){
        var id=Identifier.parse(name);
        return oldWolfProfession&&id.equals(Profession.BREEDER.id())?Profession.WOLF_TRAINER.id():id;
    }
    private static ResourceKey<Level> dimension(CompoundTag tag) {
        return ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, Identifier.parse(tag.getStringOr("dimension", "")));
    }
}

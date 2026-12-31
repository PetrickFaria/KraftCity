package br.com.kraftcity.employment;

import java.util.Arrays;
import net.minecraft.resources.Identifier;

/** Stable operational identities shared by employment and profession implementations. */
public enum Profession {
    FARMER("farmer", "Fazendeiro", Sector.INDUSTRIAL),
    BUTCHER("butcher", "Açougueiro", Sector.INDUSTRIAL),
    SHEPHERD("shepherd", "Pastoreiro", Sector.INDUSTRIAL),
    FISHERMAN("fisherman", "Pescador", Sector.INDUSTRIAL),
    BREEDER("breeder", "Criador", Sector.INDUSTRIAL),
    BEEKEEPER("beekeeper", "Apicultor", Sector.INDUSTRIAL),
    BAKER("baker", "Padeiro", Sector.COMMERCIAL),
    CONFECTIONER("confectioner", "Confeiteiro", Sector.COMMERCIAL),
    GRILL_COOK("grill_cook", "Churrasqueiro", Sector.COMMERCIAL),
    SOLDIER("soldier", "Soldado", Sector.MILITARY),
    BUILDER("builder", "Construtor", Sector.BUILDER),
    LUMBERJACK("lumberjack", "Lenhador", Sector.INDUSTRIAL),
    COLLECTOR("collector", "Coletor", Sector.INDUSTRIAL),
    WOLF_TRAINER("wolf_trainer", "Adestrador", Sector.INDUSTRIAL),
    MINER("miner", "Minerador", Sector.INDUSTRIAL),
    AQUARIST("aquarist", "Aquarista", Sector.INDUSTRIAL);

    public enum Sector { INDUSTRIAL, COMMERCIAL, MILITARY, BUILDER }
    public final String path, label;
    public final Sector sector;
    Profession(String path, String label, Sector sector) { this.path=path;this.id=Identifier.fromNamespaceAndPath("kraftcity",path); this.label=label; this.sector=sector; }
    private final Identifier id;

    public Identifier id() { return id; }
    public static Profession byId(String id) { return Arrays.stream(values()).filter(p->p.id().toString().equals(id)).findFirst().orElse(null); }

    public int experienceGoal(int level) {
        return switch (this) {
            case AQUARIST -> br.com.kraftcity.aquarium.AquaristWork.experienceGoal(level);
            case FISHERMAN -> br.com.kraftcity.industry.FishermanWork.captureGoal(level);
            case MINER -> br.com.kraftcity.industry.MinerWork.blockGoal(level);
            case BUILDER -> br.com.kraftcity.builder.BuilderWork.levelGoal(level);
            case BAKER, CONFECTIONER, GRILL_COOK -> br.com.kraftcity.commerce.CommercialWork.productionExperienceGoal(level);
            case FARMER, SHEPHERD, BEEKEEPER, LUMBERJACK ->
                level * br.com.kraftcity.industry.IndustrialRules.FARMER_XP_PER_LEVEL;
            case BUTCHER, BREEDER, COLLECTOR, WOLF_TRAINER -> level * EmploymentConfig.OTHER_LEVEL_ACTIONS.get();
            case SOLDIER -> 0; // Military progression uses the separate kill count.
        };
    }

    public boolean canLevelUp(int level, long experience) {
        if(level<1||level>=5)return false;
        int goal=experienceGoal(level);
        return goal>0&&experience>=goal;
    }
}

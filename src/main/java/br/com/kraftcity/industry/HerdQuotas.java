package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;

public final class HerdQuotas {
    private static final String KEY = "herd_quotas";

    public enum Species {
        COW("Vaca", net.minecraft.world.entity.EntityTypes.COW), PIG("Porco", net.minecraft.world.entity.EntityTypes.PIG), CHICKEN("Galinha", net.minecraft.world.entity.EntityTypes.CHICKEN);

        public final String label;
        public final EntityType<? extends Animal> type;

        Species(String label, EntityType<? extends Animal> type) {
            this.label = label;
            this.type = type;
        }
    }

    private HerdQuotas() {}

    public static List<Species> species(Profession profession) {
        if (profession == Profession.BUTCHER) return List.of(Species.COW, Species.PIG, Species.CHICKEN);
        if (profession == Profession.BREEDER) return List.of(Species.COW, Species.CHICKEN);
        return List.of();
    }

    public static boolean applies(Profession profession) {
        return profession == Profession.BUTCHER || profession == Profession.BREEDER;
    }

    public static int configured(int packed, Species species) {
        return packed >>> (species.ordinal() * 3) & 7;
    }

    public static int packed(EmploymentData.Station station) {
        return station.industry.getIntOr(KEY, 0);
    }

    public static int configured(EmploymentData.Station station, Species species) {
        return configured(packed(station), species);
    }

    public static int total(EmploymentData.Station station) {
        return species(station.profession).stream().mapToInt(species -> configured(station, species)).sum();
    }

    public static boolean adjust(ServerLevel level, EmploymentData.Station station, Species species, int delta) {
        if (!species(station.profession).contains(species) || delta != 1 && delta != -1) return false;
        int current = configured(station, species);
        if (delta < 0 && current == 0 || delta > 0 && total(station) >= IndustrialRules.husbandryCapacity(level, station))
            return false;
        station.industry.putBoolean("herd_configured", true);
        set(station, species, current + delta);
        return true;
    }

    private static void set(EmploymentData.Station station, Species species, int count) {
        int shift = species.ordinal() * 3;
        station.industry.putInt(KEY, (packed(station) & ~(7 << shift)) | count << shift);
        station.setChanged();
    }

    static void fit(EmploymentData.Station station, int capacity) {
        // Retain earlier controls first when the player shrinks the area.
        int remaining = capacity;
        for (var species : species(station.profession)) {
            int current = configured(station, species);
            int retained = Math.min(remaining, current);
            if (retained != current) set(station, species, retained);
            remaining -= retained;
        }
    }

    static Species identify(Animal animal) {
        for (var species : Species.values()) if (animal.getType() == species.type) return species;
        return null;
    }

    static void adoptLegacy(EmploymentData.Station station, Species species, int capacity) {
        if (station.industry.getBooleanOr("herd_configured", false) || !species(station.profession).contains(species)
                || total(station) >= capacity) return;
        set(station, species, configured(station, species) + 1);
    }
}

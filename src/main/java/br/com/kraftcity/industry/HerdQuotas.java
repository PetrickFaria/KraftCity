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
        // The first three ordinals are used by existing saves.
        COW("Vaca", EntityType.COW), PIG("Porco", EntityType.PIG), CHICKEN("Galinha", EntityType.CHICKEN),
        SHEEP("Ovelha", EntityType.SHEEP), RABBIT("Coelho", EntityType.RABBIT),
        MOOSHROOM("Coguvaca", EntityType.MOOSHROOM), LLAMA("Lhama", EntityType.LLAMA),
        PANDA("Panda", EntityType.PANDA), DONKEY("Burro", EntityType.DONKEY),
        MULE("Mula", EntityType.MULE), HORSE("Cavalo", EntityType.HORSE),
        ARMADILLO("Tatu", EntityType.ARMADILLO), GOAT("Cabra", EntityType.GOAT),
        SNIFFER("Farejador", EntityType.SNIFFER), TURTLE("Tartaruga", EntityType.TURTLE),
        STRIDER("Lavagante", EntityType.STRIDER), POLAR_BEAR("Urso polar", EntityType.POLAR_BEAR),
        CAT("Gato", EntityType.CAT), PARROT("Papagaio", EntityType.PARROT);

        public final String label;
        public final EntityType<? extends Animal> type;

        Species(String label, EntityType<? extends Animal> type) {
            this.label = label;
            this.type = type;
        }
    }

    private static final List<Species> BUTCHER = List.of(Species.COW, Species.PIG, Species.CHICKEN,
            Species.SHEEP, Species.RABBIT, Species.MOOSHROOM, Species.LLAMA, Species.PANDA,
            Species.DONKEY, Species.MULE, Species.HORSE, Species.TURTLE, Species.STRIDER,
            Species.POLAR_BEAR, Species.CAT, Species.PARROT);
    private static final List<Species> BREEDER = List.of(Species.COW, Species.CHICKEN,
            Species.SHEEP, Species.MOOSHROOM, Species.ARMADILLO, Species.GOAT, Species.SNIFFER, Species.TURTLE, Species.PANDA);
    private static final java.util.Map<EntityType<?>, Species> BY_TYPE = java.util.Arrays.stream(Species.values())
            .collect(java.util.stream.Collectors.toUnmodifiableMap(kind -> kind.type, kind -> kind));

    private HerdQuotas() {}

    public static List<Species> species(Profession profession) {
        if (profession == Profession.BUTCHER) return BUTCHER;
        if (profession == Profession.BREEDER) return BREEDER;
        return List.of();
    }

    public static boolean applies(Profession profession) {
        return profession == Profession.BUTCHER || profession == Profession.BREEDER;
    }

    public static int configured(long packed, Species species) {
        return (int) (packed >>> (species.ordinal() * 3) & 7L);
    }

    public static long packed(EmploymentData.Station station) {
        return station.industry.getLongOr(KEY, station.industry.getIntOr(KEY, 0));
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
        station.industry.putLong(KEY, (packed(station) & ~(7L << shift)) | (long) count << shift);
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
        return BY_TYPE.get(animal.getType());
    }

    static void adoptLegacy(EmploymentData.Station station, Species species, int capacity) {
        if (station.industry.getBooleanOr("herd_configured", false) || !species(station.profession).contains(species)
                || total(station) >= capacity) return;
        set(station, species, configured(station, species) + 1);
    }
}

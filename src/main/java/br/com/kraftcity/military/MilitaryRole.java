package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import net.minecraft.core.UUIDUtil;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ItemAbilities;

/** The specialty is stored alongside the military assignment and keeps the original profession history. */
public enum MilitaryRole {
    WARRIOR("warrior", "Guerreiro", 15), ARCHER("archer", "Arqueiro", 15), KNIGHT("knight", "Cavaleiro", 25);

    public final String label;
    public final int price;

    private final net.minecraft.resources.Identifier historyKey;

    MilitaryRole(String path, String label, int price) {
        this.label = label;
        this.price = price;
        historyKey = net.minecraft.resources.Identifier.fromNamespaceAndPath("kraftcity", path);
    }

    public net.minecraft.resources.Identifier historyKey() { return historyKey; }

    public static boolean isHistoryKey(net.minecraft.resources.Identifier key) {
        return java.util.Arrays.stream(values()).anyMatch(role -> role.historyKey().equals(key));
    }

    public int selection() {
        return -10 - ordinal();
    }

    public static MilitaryRole fromSelection(int selection) {
        return switch (selection) {
            case -10 -> WARRIOR;
            case -11 -> ARCHER;
            case -12 -> KNIGHT;
            default -> null;
        };
    }

    public boolean acceptsWeapon(ItemStack stack) {
        return switch (this) {
            case WARRIOR -> stack.is(ItemTags.SWORDS) || stack.canPerformAction(ItemAbilities.SWORD_SWEEP);
            case ARCHER -> stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem;
            case KNIGHT -> stack.is(ItemTags.SPEARS);
        };
    }

    public static MilitaryRole stored(EmploymentData.Station station) {
        return switch (station.military.getStringOr("role", "")) {
            case "WARRIOR" -> WARRIOR;
            case "ARCHER" -> ARCHER;
            case "KNIGHT" -> KNIGHT;
            default -> null;
        };
    }

    public static MilitaryRole of(EmploymentData.Station station) {
        var stored = stored(station);
        if (stored != null) return stored;
        var weapon = station.equipment.getItem(0);
        if (ARCHER.acceptsWeapon(weapon) || weapon.isEmpty() && station.worker != null
                && station.military.read("bowWorker", UUIDUtil.CODEC).filter(station.worker::equals).isPresent()) return ARCHER;
        return WARRIOR;
    }

    public static void assign(EmploymentData.Station station, MilitaryRole role) {
        station.military.putString("role", role.name());
        station.setChanged();
    }

    public static void migrate(EmploymentData.Station station) {
        if (Military.military(station) && station.worker != null && stored(station) == null)
            station.military.putString("role", of(station).name());
    }
}

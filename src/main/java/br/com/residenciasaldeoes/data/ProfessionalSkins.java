package br.com.residenciasaldeoes.data;

import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.military.MilitaryRole;
import java.util.Locale;

public final class ProfessionalSkins {
    private static final String PREFIX = "professional_";

    private ProfessionalSkins() {}

    public static String key(Profession profession, MilitaryRole role) {
        return PREFIX + (profession == Profession.SOLDIER
                ? role.name().toLowerCase(Locale.ROOT) : profession.path);
    }

    public static String automaticKey(Profession profession, MilitaryRole role) {
        return "A-" + (role == null ? profession.label : role.label);
    }

    public static String label(String key) {
        if (key.startsWith(PREFIX)) {
            for (var profession : Profession.values()) {
                if (profession != Profession.SOLDIER && key.equals(key(profession, null))) return profession.label;
            }
            for (var role : MilitaryRole.values()) {
                if (key.equals(key(Profession.SOLDIER, role))) return role.label;
            }
        }
        return key.replace('_', ' ');
    }
}

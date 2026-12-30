package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.military.MilitaryRole;
import br.com.residenciasaldeoes.data.ProfessionalSkins;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.data.SkinDirectory;
import br.com.residenciasaldeoes.network.ModNetwork;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.text.Normalizer;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;

public final class ProfessionAppearance {
    private record Outfit(String key, byte[] content) {}
    private record Applied(ResidenceData.ResidentSkin skin, Outfit outfit) {}
    private record Cached(long nextCheck, BasicFileAttributes attributes, Outfit outfit) {}
    private static final long RECHECK = TimeUnit.SECONDS.toNanos(15);
    private static final Map<Path, Cached> GALLERY = new HashMap<>();
    private static final Map<Villager, Applied> APPLIED = new java.util.WeakHashMap<>();

    private ProfessionAppearance() {}

    public static void update(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var data = ResidenceData.get(level);
        var origin = data.skinOrigin(worker.getUUID());
        if (origin == ResidenceData.SkinOrigin.MANUAL
                || station == null && origin != ResidenceData.SkinOrigin.AUTOMATIC) return;
        update(level, station, worker, SkinDirectory.prepare());
    }

    static void update(ServerLevel level, EmploymentData.Station station, Villager worker, Path gallery) {
        update(level, station, worker, gallery, System.nanoTime());
    }

    static void update(ServerLevel level, EmploymentData.Station station, Villager worker, Path gallery, long now) {
        var data = ResidenceData.get(level);
        var id = worker.getUUID();
        if (data.skinOrigin(id) == ResidenceData.SkinOrigin.MANUAL) return;
        var current = data.residentSkin(id);
        Profession profession = station == null ? null : station.profession;
        if (profession != null) {
            var role = profession == Profession.SOLDIER ? MilitaryRole.of(station) : null;
            String key = ProfessionalSkins.automaticKey(profession, role);
            var outfit = outfit(gallery, key, now);
            if (outfit != null) {
                var last = APPLIED.get(worker);
                if (last != null && last.skin() == current && last.outfit() == outfit) return;
                if (current == null || !outfit.key().equals(current.key())
                        || !Arrays.equals(outfit.content(), current.png())) {
                    data.setAutomaticSkin(id, outfit.key(), outfit.content());
                    current = data.residentSkin(id);
                    ModNetwork.broadcastSkin(id, current);
                }
                APPLIED.put(worker, new Applied(current, outfit));
                return;
            }
        }
        APPLIED.remove(worker);
        if (data.skinOrigin(id) == ResidenceData.SkinOrigin.AUTOMATIC) {
            data.setAutomaticSkin(id, "", new byte[0]);
            ModNetwork.clearSkin(id);
        }
    }

    private static Outfit outfit(Path gallery, String key, long now) {
        var png = read(gallery.resolve(key + ".png"), key, now);
        if (png != null) return png;
        String decomposed = Normalizer.normalize(key, Normalizer.Form.NFD);
        return key.equals(decomposed) ? null : read(gallery.resolve(decomposed + ".png"), key, now);
    }

    private static Outfit read(Path path, String key, long now) {
        var remembered = GALLERY.get(path);
        if (remembered != null && now - remembered.nextCheck() < 0) return remembered.outfit();
        BasicFileAttributes attributes = null;
        Outfit result = null;
        try {
            attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isRegularFile() && attributes.size() <= ModNetwork.MAX_SKIN_BYTES) {
                var previous = remembered == null ? null : remembered.attributes();
                if (previous != null && previous.lastModifiedTime().equals(attributes.lastModifiedTime())
                        && previous.size() == attributes.size()
                        && java.util.Objects.equals(previous.fileKey(), attributes.fileKey())) result = remembered.outfit();
                else try (var stream = Files.newInputStream(path)) {
                    byte[] content = stream.readNBytes(ModNetwork.MAX_SKIN_BYTES + 1);
                    if (ModNetwork.validSkinPng(content)) result = new Outfit(key, content);
                }
            }
        } catch (IOException unavailable) {
            // Missing or temporarily unavailable skins keep the normal appearance.
        }
        GALLERY.put(path, new Cached(now + RECHECK, attributes, result));
        return result;
    }
}

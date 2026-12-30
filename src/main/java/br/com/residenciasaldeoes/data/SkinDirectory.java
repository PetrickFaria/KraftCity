package br.com.residenciasaldeoes.data;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import net.neoforged.fml.loading.FMLPaths;

public final class SkinDirectory {
    private static final Pattern KEY = Pattern.compile("[\\p{L}\\p{N}\\p{M}._-]{1,64}");
    private static final Set<Path> MIGRATED = new HashSet<>();

    private SkinDirectory() {}

    public static boolean validKey(String key) {
        return KEY.matcher(key).matches() && !key.equals(".") && !key.equals("..");
    }

    public static Path directory() {
        return FMLPaths.CONFIGDIR.get().resolve("kraftcity").resolve("skins");
    }

    public static synchronized Path prepare() {
        Path config = FMLPaths.CONFIGDIR.get();
        Path directory = directory();
        if (MIGRATED.add(directory)) {
            try {
                migrate(config);
            } catch (IOException error) {
                LogUtils.getLogger().warn("Não foi possível copiar todas as skins antigas do KraftCity.", error);
            }
        }
        return directory;
    }

    static void migrate(Path config) throws IOException {
        Path previous = config.resolve("residenciasaldeoes").resolve("skins");
        Path current = config.resolve("kraftcity").resolve("skins");
        Files.createDirectories(current);
        Path completed = current.resolve(".legacy-gallery-migrated");
        if (!Files.isDirectory(previous) || Files.exists(completed, LinkOption.NOFOLLOW_LINKS)) return;
        try (var files = Files.newDirectoryStream(previous)) {
            for (Path source : files) {
                String name = source.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                if ((!lower.endsWith(".png") && !lower.endsWith(".zip"))
                        || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)
                        || Files.size(source) > WardrobePackage.MAX_ARCHIVE_BYTES) continue;
                Path destination = current.resolve(name);
                if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) continue;
                Path temporary = Files.createTempFile(current, ".migration-", ".tmp");
                try {
                    Files.copy(source, temporary, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Files.move(temporary, destination);
                } catch (FileAlreadyExistsException concurrentCopy) {
                    // A file saved directly in the new directory takes precedence.
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
        }
        try {
            Files.createFile(completed);
        } catch (FileAlreadyExistsException alreadyMigrated) {
            // An integrated client or a previous session already completed the migration.
        }
    }
}

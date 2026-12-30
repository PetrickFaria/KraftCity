package br.com.residenciasaldeoes.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class SkinDirectoryGameTests {
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/professional_skin_directory")
    public static void legacy_skin_migration_preserves_both_folders_and_destination_conflicts(GameTestHelper test)
            throws IOException {
        var directory = Files.createTempDirectory("kraftcity-skin-migration-");
        try {
            Path oldFolder = Files.createDirectories(directory.resolve("residenciasaldeoes/skins"));
            Path newFolder = Files.createDirectories(directory.resolve("kraftcity/skins"));
            Files.writeString(oldFolder.resolve("A-Açougueiro.png"), "original image bytes");
            Files.writeString(oldFolder.resolve("A-Lenhador.png"), "older image bytes");
            Files.writeString(newFolder.resolve("A-Lenhador.png"), "new image bytes");
            Files.writeString(oldFolder.resolve("outer-layers.zip"), "original ZIP bytes");
            SkinDirectory.migrate(directory);
            SkinDirectory.migrate(directory);
            if (!SkinDirectory.validKey("A-Açougueiro") || SkinDirectory.validKey("../escape")
                    || !Files.readString(newFolder.resolve("A-Açougueiro.png")).equals("original image bytes")
                    || !Files.readString(newFolder.resolve("outer-layers.zip")).equals("original ZIP bytes")
                    || !Files.readString(newFolder.resolve("A-Lenhador.png")).equals("new image bytes")
                    || !Files.readString(oldFolder.resolve("A-Lenhador.png")).equals("older image bytes"))
                test.fail("Migration changed a filename or discarded a conflicting file");
            Files.delete(newFolder.resolve("A-Açougueiro.png"));
            SkinDirectory.migrate(directory);
            if (Files.exists(newFolder.resolve("A-Açougueiro.png")))
                test.fail("Opening the gallery again restored a deleted automatic outfit");
            test.succeed();
        } finally {
            try (var files = Files.walk(directory)) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }
}

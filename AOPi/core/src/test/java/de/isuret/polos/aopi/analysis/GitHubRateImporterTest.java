package de.isuret.polos.aopi.analysis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class GitHubRateImporterTest {

    @TempDir
    Path directory;

    @Test
    void importsNestedListsAndSkipsReadme() throws IOException {
        Path rates = directory.resolve("rates");
        RateRepository repository = new RateRepository(rates);
        repository.ensureStarter("Starter");
        assertFalse(repository.hasImportedLists("Starter"));
        var result = GitHubRateImporter.install(archive("repo/group/list.txt"), rates);
        assertEquals(1, result.imported().size());
        assertEquals("Café", repository.read(result.imported().getFirst().id()).getFirst().name());
        assertFalse(Files.exists(rates.resolve("radionics-rates/README.md")));
        assertTrue(new RateRepository(rates).hasImportedLists("Starter"));
    }

    @Test
    void rejectsPathsOutsideTheArchiveBeforePublishing() throws IOException {
        Path rates = directory.resolve("rates");
        Path archive = archive("repo/../outside.txt");
        assertThrows(IOException.class, () -> GitHubRateImporter.install(archive, rates));
        assertFalse(Files.exists(directory.resolve("outside.txt")));
        assertTrue(new RateRepository(rates).list().isEmpty());
    }

    private Path archive(String path) throws IOException {
        Path archive = directory.resolve("rates.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("repo/README.md"));
            zip.write(1);
            zip.putNextEntry(new ZipEntry(path));
            zip.write(new byte[]{'C', 'a', 'f', (byte) 0xe9});
        }
        return archive;
    }
}

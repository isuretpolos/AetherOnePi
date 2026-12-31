package de.isuret.polos.aopi.analysis;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipFile;

final class GitHubRateImporter {

    private static final URI ARCHIVE = URI.create("https://codeload.github.com/isuretpolos/radionics-rates/zip/HEAD");
    private static final int MB = 1024 * 1024;
    private static final String FOLDER = "radionics-rates";

    static RateRepository.ImportResult download(Path directory) throws IOException {
        var connection = ARCHIVE.toURL().openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000);
        Path archive = Files.createTempFile("radionics-rates-", ".zip");
        try {
            try (var input = connection.getInputStream()) {
                byte[] bytes = input.readNBytes(16 * MB + 1);
                if (bytes.length > 16 * MB) {
                    throw new IOException("GitHub download exceeds 16 MB.");
                }
                Files.write(archive, bytes);
            }
            return install(archive, directory);
        } finally {
            Files.deleteIfExists(archive);
        }
    }

    static RateRepository.ImportResult install(Path archive, Path directory) throws IOException {
        Path destination = directory.toAbsolutePath().normalize().resolve(FOLDER);
        Files.createDirectories(destination.getParent());
        // Stage outside the rates folder so an interrupted download never counts as an import.
        Path staging = Files.createTempDirectory(destination.getParent().getParent(), "rates-import-");
        try {
            extract(archive, staging);
            RateRepository staged = new RateRepository(staging);
            var lists = staged.list();
            if (lists.isEmpty()) {
                throw new IOException("No rate lists found in the GitHub archive.");
            }
            for (var list : lists) {
                checkCancelled();
                try {
                    staged.read(list.id());
                } catch (MalformedInputException exception) {
                    // Some older lists in this repository use Windows Western European encoding.
                    Path file = staging.resolve(list.id());
                    Files.writeString(file, new String(Files.readAllBytes(file), Charset.forName("windows-1252")));
                    staged.read(list.id());
                }
            }
            var imported = lists.stream().map(info -> new RateRepository.ListInfo(
                    Path.of(FOLDER, info.id()).toString(), FOLDER + "/" + info.name())).toList();
            checkCancelled();
            Files.move(staging, destination);
            return new RateRepository.ImportResult(imported, List.of());
        } finally {
            if (Files.exists(staging)) {
                try (var files = Files.walk(staging)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(file);
                    }
                }
            }
        }
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("GitHub import cancelled.");
        }
    }

    private static void extract(Path archive, Path staging) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            if (zip.size() > 2000) {
                throw new IOException("Too many files in the GitHub archive.");
            }
            int remaining = 64 * MB;
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                checkCancelled();
                var entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                String relative = name.substring(name.indexOf('/') + 1);
                Path file = staging.resolve(relative).normalize();
                if (!file.startsWith(staging) || relative.contains(":") || relative.contains("\\")) {
                    throw new IOException("Invalid GitHub archive path.");
                }
                if (file.getFileName().toString().equalsIgnoreCase("README.md")) {
                    continue;
                }
                try (var input = zip.getInputStream(entry)) {
                    byte[] data = input.readNBytes(Math.min(remaining, 10 * MB) + 1);
                    remaining -= data.length;
                    if (remaining < 0 || data.length > 10 * MB) {
                        throw new IOException("GitHub archive exceeds the import size limit.");
                    }
                    Files.createDirectories(file.getParent());
                    Files.write(file, data);
                }
            }
        }
    }
}

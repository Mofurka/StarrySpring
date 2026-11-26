package irden.space.proxy.plugin.launcher.services;

import irden.space.proxy.plugin.launcher.LauncherConfig;
import irden.space.proxy.plugin.launcher.exceptions.InvalidModRequestException;
import irden.space.proxy.plugin.launcher.exceptions.ModNotFoundException;
import irden.space.proxy.plugin.launcher.exceptions.ModsUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


@Component
@RequiredArgsConstructor
@Slf4j
public class ModsIndexService {

    public static final String MOD_FILE_SUFFIX = ".pak";

    private static final int HASH_BUFFER_SIZE = 1024 * 1024;

    private final LauncherConfig config;

    private final Map<ModChannel, Snapshot> snapshots = new ConcurrentHashMap<>();
    private final Map<ModChannel, Object> locks = new ConcurrentHashMap<>();

    public List<ModFileInfo> listMods(ModChannel channel) {
        return snapshot(channel).files();
    }


    public ModFile resolveMod(ModChannel channel, String fileName) {
        String safeName = validateFileName(fileName);
        Path directory = directory(channel);
        Path file = directory.resolve(safeName).normalize();

        if (!file.startsWith(directory)) {
            throw new InvalidModRequestException("Mod file name escapes the mods directory: " + fileName);
        }
        if (!Files.isRegularFile(file)) {
            throw new ModNotFoundException("Mod not found: " + safeName);
        }

        Snapshot snapshot = snapshots.get(channel);
        ModFileInfo cached = snapshot == null ? null : snapshot.byName().get(safeName);
        try {
            return new ModFile(file, describe(file, safeName, cached));
        } catch (IOException e) {
            throw new ModsUnavailableException("Failed to read mod " + safeName + ": " + e.getMessage(), e);
        }
    }

    public Path directory(ModChannel channel) {
        LauncherConfig.Mods mods = config.mods();
        String configured = switch (channel) {
            case RELEASE -> mods.path();
            case BETA -> mods.betaPath();
        };
        if (configured == null || configured.isBlank()) {
            throw new ModsUnavailableException(
                    "Mods directory for channel '" + channel.slug() + "' is not configured");
        }
        return Path.of(configured).toAbsolutePath().normalize();
    }

    private Snapshot snapshot(ModChannel channel) {
        long ttlMillis = Math.max(0, config.mods().indexTtl().toMillis());
        Snapshot current = snapshots.get(channel);
        if (current != null && System.currentTimeMillis() - current.builtAt() < ttlMillis) {
            return current;
        }

        synchronized (locks.computeIfAbsent(channel, key -> new Object())) {
            Snapshot latest = snapshots.get(channel);
            if (latest != null && System.currentTimeMillis() - latest.builtAt() < ttlMillis) {
                return latest;
            }
            Snapshot rebuilt = rebuild(channel, latest);
            snapshots.put(channel, rebuilt);
            return rebuilt;
        }
    }

    private Snapshot rebuild(ModChannel channel, Snapshot previous) {
        Path directory = directory(channel);
        if (!Files.isDirectory(directory)) {
            throw new ModsUnavailableException(
                    "Mods directory for channel '" + channel.slug() + "' is not available: " + directory);
        }

        long startedAt = System.nanoTime();
        List<ModFileInfo> files = new ArrayList<>();

        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (!name.endsWith(MOD_FILE_SUFFIX) || !Files.isRegularFile(entry)) {
                    continue;
                }
                ModFileInfo cached = previous == null ? null : previous.byName().get(name);
                files.add(describe(entry, name, cached));
            }
        } catch (IOException e) {
            throw new ModsUnavailableException(
                    "Failed to read mods directory " + directory + ": " + e.getMessage(), e);
        }

        files.sort(Comparator.comparing(ModFileInfo::name));

        Map<String, ModFileInfo> byName = new LinkedHashMap<>(Math.max(8, files.size() * 2));
        for (ModFileInfo file : files) {
            byName.put(file.name(), file);
        }

        long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;
        if (previous == null || previous.files().size() != files.size()) {
            log.info("Mods index for channel '{}': {} file(s) in {} ({} ms)",
                    channel.slug(), files.size(), directory, elapsedMillis);
        } else {
            log.debug("Mods index for channel '{}' refreshed: {} file(s) ({} ms)",
                    channel.slug(), files.size(), elapsedMillis);
        }

        return new Snapshot(List.copyOf(files), Map.copyOf(byName), System.currentTimeMillis());
    }


    private ModFileInfo describe(Path file, String name, ModFileInfo cached) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
        long size = attributes.size();
        long modifiedAt = attributes.lastModifiedTime().toMillis();

        if (cached != null && cached.size() == size && cached.modifiedAt() == modifiedAt) {
            return cached;
        }
        return new ModFileInfo(name, md5(file), size, modifiedAt);
    }

    private String md5(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 is not available", e);
        }

        byte[] buffer = new byte[HASH_BUFFER_SIZE];
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private String validateFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new InvalidModRequestException("Mod file name is empty");
        }

        String name = fileName.trim();
        if (!name.endsWith(MOD_FILE_SUFFIX)) {
            throw new InvalidModRequestException("Only " + MOD_FILE_SUFFIX + " files are served");
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0 || name.contains("..")) {
            throw new InvalidModRequestException("Illegal mod file name: " + fileName);
        }

        try {
            Path asPath = Path.of(name);
            if (asPath.isAbsolute() || asPath.getNameCount() != 1) {
                throw new InvalidModRequestException("Illegal mod file name: " + fileName);
            }
        } catch (InvalidPathException e) {
            throw new InvalidModRequestException("Illegal mod file name: " + fileName);
        }

        return name;
    }

    private record Snapshot(
            List<ModFileInfo> files,
            Map<String, ModFileInfo> byName,
            long builtAt
    ) {
    }
}

// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Process-wide, bounded definition snapshot with administrator-owned per-file overrides. */
public final class GribDefinitions {
    public static final String DIRECTORY_PROPERTY = "ecmwf.grib.definitions";
    private static final String ROOT = "/ecmwf/common/grib/";
    private static final int MAX_FILE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_TOTAL_BYTES = 16 * 1024 * 1024;
    private static final List<String> NAMES = List.of("ecmwf-tables.properties", "eccodes-2.50.2/grib1/shortName.def",
            "eccodes-2.50.2/grib2/shortName.lte33.def", "eccodes-2.50.2/grib2/shortName.legacy.def",
            "eccodes-2.50.2/grib2/localConcepts/ecmf/shortName.lte33.def",
            "eccodes-2.50.2/grib2/localConcepts/ecmf/shortName.legacy.def");
    private static volatile Snapshot snapshot;

    public record Resource(String origin, String sha256) {
    }

    private record Snapshot(Map<String, byte[]> bytes, Map<String, Resource> resources, Map<String, String> labels,
            String sha256) {
    }

    private GribDefinitions() {
    }

    public static InputStream open(String name) throws IOException {
        byte[] bytes = snapshot().bytes().get(name);
        if (bytes == null)
            throw new IOException("Unknown GRIB definition resource: " + name);
        return new ByteArrayInputStream(bytes);
    }

    public static Map<String, Resource> resources() throws IOException {
        return snapshot().resources();
    }

    public static String sha256() throws IOException {
        return snapshot().sha256();
    }

    public static String label(String name, long code) throws IOException {
        String value = snapshot().labels().get(name + "." + code);
        if (value == null)
            throw new GribException(GribException.Kind.UNSUPPORTED, "Unknown ECMWF " + name + " code");
        return value;
    }

    private static Snapshot snapshot() throws IOException {
        Snapshot result = snapshot;
        if (result == null) {
            synchronized (GribDefinitions.class) {
                result = snapshot;
                if (result == null) {
                    result = load();
                    snapshot = result;
                    var logger = System.getLogger(GribDefinitions.class.getName());
                    result.resources().forEach((name, resource) -> logger.log(System.Logger.Level.INFO,
                            "GRIB definition {0}: {1}, SHA-256 {2}", name, resource.origin(), resource.sha256()));
                }
            }
        }
        return result;
    }

    private static Snapshot load() throws IOException {
        String configured = System.getProperty(DIRECTORY_PROPERTY);
        Path directory;
        if (configured != null) {
            if (configured.isBlank())
                throw new IOException("Empty GRIB definitions directory");
            directory = Path.of(configured).toAbsolutePath().normalize();
        } else {
            String configuration = System.getProperty("ecmwf.properties");
            directory = configuration == null ? Path.of("conf/grib").toAbsolutePath().normalize()
                    : Path.of(configuration).toAbsolutePath().normalize().getParent().resolve("grib");
        }
        try {
            Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!Files.readAttributes(directory, BasicFileAttributes.class).isDirectory())
                throw new IOException("GRIB definitions path is not a directory: " + directory);
            directory = directory.toRealPath();
        } catch (NoSuchFileException missing) {
            if (configured != null || Files.isSymbolicLink(directory))
                throw new IOException("Configured GRIB definitions directory is missing: " + directory, missing);
            directory = null;
        }
        var bytes = new LinkedHashMap<String, byte[]>();
        var resources = new LinkedHashMap<String, Resource>();
        var digest = digest();
        int total = 0;
        for (String name : NAMES) {
            Path override = directory == null ? null : override(directory, name);
            String origin = override == null ? "classpath:" + ROOT + name : override.toString();
            byte[] content;
            try (InputStream input = override == null ? GribDefinitions.class.getResourceAsStream(ROOT + name)
                    : Files.newInputStream(override)) {
                if (input == null)
                    throw new IOException("Missing packaged GRIB definition: " + name);
                content = input.readNBytes(MAX_FILE_BYTES + 1);
            }
            total += content.length;
            if (content.length == 0 || content.length > MAX_FILE_BYTES || total > MAX_TOTAL_BYTES)
                throw new IOException("GRIB definition snapshot exceeds bounds or contains an empty file: " + name);
            validate(name, content);
            bytes.put(name, content);
            resources.put(name, new Resource(origin, HexFormat.of().formatHex(digest().digest(content))));
            digest.update(name.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(content);
        }
        var labels = new LinkedHashMap<String, String>();
        for (String line : new String(bytes.get("ecmwf-tables.properties"), StandardCharsets.UTF_8).split("\\R")) {
            line = line.strip();
            if (!line.isEmpty() && !line.startsWith("#")) {
                int separator = line.indexOf('=');
                labels.put(line.substring(0, separator).strip(), line.substring(separator + 1).strip());
            }
        }
        return new Snapshot(Map.copyOf(bytes), Map.copyOf(resources), Map.copyOf(labels),
                HexFormat.of().formatHex(digest.digest()));
    }

    private static Path override(Path root, String name) throws IOException {
        Path current = root;
        for (Path component : Path.of(name)) {
            current = current.resolve(component);
            try {
                Files.readAttributes(current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException missing) {
                return null;
            }
            Path real = current.toRealPath();
            if (!real.startsWith(root))
                throw new IOException("GRIB definition override escapes its directory: " + current);
        }
        if (!Files.isRegularFile(current) || !Files.isReadable(current))
            throw new IOException("Unreadable GRIB definition override: " + current);
        return current;
    }

    private static void validate(String name, byte[] content) throws IOException {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(content));
        } catch (java.nio.charset.CharacterCodingException invalid) {
            throw new IOException("Invalid UTF-8 GRIB definition: " + name, invalid);
        }
        if (name.endsWith(".def")) {
            GribShortNameConcept.validate(content);
        } else {
            var keys = new java.util.HashSet<String>();
            for (String line : new String(content, StandardCharsets.UTF_8).split("\\R")) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#"))
                    continue;
                if (!line.matches("[A-Za-z][A-Za-z0-9_]*\\.[0-9]+\\s*=\\s*[A-Za-z0-9_.-]+")
                        || !keys.add(line.substring(0, line.indexOf('=')).strip()))
                    throw new IOException("Invalid or duplicate ECMWF label definition");
            }
            if (keys.isEmpty())
                throw new IOException("Empty ECMWF label definitions");
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}

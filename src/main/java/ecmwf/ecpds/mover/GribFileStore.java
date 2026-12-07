// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import ecmwf.common.database.GribSnapshotStore.Artifact;
import ecmwf.common.grib.GribDefinitions;
import ecmwf.common.grib.GribIndexWriter;

/** Mover-owned immutable artifacts; only their identities leave the data plane. */
final class GribFileStore implements AutoCloseable {
    static final String DIRECTORY = ".grib-index";
    private static final long ORPHAN_LIFETIME = TimeUnit.DAYS.toMillis(1);
    private static final System.Logger LOG = System.getLogger(GribFileStore.class.getName());
    private static final java.util.concurrent.ConcurrentHashMap<Long, FileLock> FILE_LOCKS = new java.util.concurrent.ConcurrentHashMap<>();
    private final Path repository;
    private final Path configuredRepository;
    private final Path registry;
    private final ScheduledExecutorService cleanup;
    private final java.util.Set<Path> pending = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final class FileLock {
        final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();
        int users;
    }

    static final class FileLease implements AutoCloseable {
        private final long file;
        private final FileLock entry;
        private boolean closed;

        private FileLease(long file, FileLock entry) {
            this.file = file;
            this.entry = entry;
        }

        @Override
        public void close() {
            if (!closed) {
                entry.lock.unlock();
                closed = true;
                FILE_LOCKS.compute(file, (_, current) -> --current.users == 0 ? null : current);
            }
        }
    }

    static FileLease lockFile(long file) {
        FileLock entry = FILE_LOCKS.compute(file, (_, current) -> {
            if (current == null)
                current = new FileLock();
            current.users++;
            return current;
        });
        entry.lock.lock();
        return new FileLease(file, entry);
    }

    static long volumeSize(ecmwf.common.technical.GenericFile volume) throws IOException {
        Path root = volume.getFile().toPath().toRealPath();
        Path artifacts = root.resolve(DIRECTORY);
        if (!Files.isDirectory(artifacts, LinkOption.NOFOLLOW_LINKS))
            return volume.listSize();
        long[] size = { 0 };
        double[] remainder = { 0 };
        Files.walkFileTree(root, new java.nio.file.SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                    throws IOException {
                boolean symbolic = attributes.isSymbolicLink();
                if (attributes.isSymbolicLink()) {
                    if (!Files.isRegularFile(file))
                        return java.nio.file.FileVisitResult.CONTINUE;
                    attributes = Files.readAttributes(file, BasicFileAttributes.class);
                }
                if (attributes.isRegularFile()) {
                    try {
                        long links = symbolic ? 1
                                : Math.max(1,
                                        ((Number) Files.getAttribute(file, "unix:nlink", LinkOption.NOFOLLOW_LINKS))
                                                .longValue());
                        // Apportion hard-linked bytes without retaining a catalogue-sized inode set.
                        size[0] += attributes.size() / links;
                        remainder[0] += (double) (attributes.size() % links) / links;
                    } catch (java.nio.file.NoSuchFileException removed) {
                        // Usage is a sample; cleanup may unlink a file during the walk.
                    }
                }
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFileFailed(Path file, IOException failure) throws IOException {
                if (!(failure instanceof java.nio.file.NoSuchFileException))
                    throw failure;
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
        return size[0] + Math.round(remainder[0]);
    }

    GribFileStore(Path repository, boolean scheduleCleanup) throws IOException {
        configuredRepository = repository.toAbsolutePath().normalize();
        this.repository = repository.toRealPath();
        registry = directory(this.repository.resolve(DIRECTORY));
        directory(registry.resolve("pending"));
        directory(registry.resolve("owners"));
        cleanup = scheduleCleanup ? java.util.concurrent.Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("grib-artifact-cleanup").factory()) : null;
        if (cleanup != null)
            cleanup.scheduleWithFixedDelay(() -> {
                try {
                    cleanup(System.currentTimeMillis());
                } catch (IOException failure) {
                    LOG.log(System.Logger.Level.WARNING, "GRIB artifact cleanup failed", failure);
                }
            }, 1, 60, TimeUnit.MINUTES);
    }

    private static Path directory(Path path) throws IOException {
        try {
            Files.createDirectory(path,
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        } catch (java.nio.file.FileAlreadyExistsException exists) {
            if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Invalid GRIB artifact directory");
        }
        return path;
    }

    Receipt receive(InputStream input) throws IOException {
        long budget = GribStreamingIndex.waitBudgetMillis();
        if (budget <= 0)
            throw new IOException("Inline GRIB indexing disabled by wait budget");
        Path index = Files.createTempFile(registry.resolve("pending"), "index-", ".tmp");
        pending.add(index);
        try {
            return new Receipt(index, new GribStreamingIndex(input,
                    new java.io.BufferedOutputStream(Files.newOutputStream(index), 64 * 1024), budget));
        } catch (IOException | RuntimeException failure) {
            Files.deleteIfExists(index);
            pending.remove(index);
            throw failure;
        }
    }

    final class Receipt implements AutoCloseable {
        private final Path index;
        private final GribStreamingIndex stream;

        private Receipt(Path index, GribStreamingIndex stream) {
            this.index = index;
            this.stream = stream;
        }

        InputStream stream() {
            return stream;
        }

        Artifact complete(Path source, long file, int instance, long size, String sha256) throws IOException {
            stream.finish();
            return install(source, index, file, instance, size, sha256, System.currentTimeMillis() + ORPHAN_LIFETIME);
        }

        @Override
        public void close() throws IOException {
            try {
                stream.close();
            } finally {
                Files.deleteIfExists(index);
                pending.remove(index);
            }
        }
    }

    Artifact prepare(Path source, long file, int instance, long expectedSize, String sha256, long expiry)
            throws IOException {
        try (var lock = lockFile(file)) {
            return prepareLocked(source, file, instance, expectedSize, sha256, expiry);
        }
    }

    private Artifact prepareLocked(Path source, long file, int instance, long expectedSize, String sha256, long expiry)
            throws IOException {
        validateDigest(sha256);
        if (expiry <= System.currentTimeMillis())
            throw new IOException("Expired GRIB artifact request");
        String definitions = GribDefinitions.sha256();
        Path owner = owner(file, instance, sha256, definitions);
        if (Files.exists(owner, LinkOption.NOFOLLOW_LINKS)) {
            Properties reference = load(owner);
            String id = reference.getProperty("id");
            try {
                synchronized (this) {
                    Properties metadata = metadata(id);
                    if (!sha256.equals(metadata.getProperty("sha256"))
                            || !definitions.equals(metadata.getProperty("definitions"))
                            || expectedSize != number(metadata, "sourceSize"))
                        throw new IOException("GRIB artifact identity changed");
                    validateSource(sourcePath(metadata), metadata);
                    metadata.setProperty("expiry", Long.toString(Math.max(expiry, number(metadata, "expiry"))));
                    save(registry.resolve(id + ".properties"), metadata);
                    return artifact(id, metadata);
                }
            } catch (java.nio.file.NoSuchFileException absent) {
                Files.deleteIfExists(owner);
            }
        }
        Path index = Files.createTempFile(registry.resolve("pending"), "recovery-", ".tmp");
        pending.add(index);
        try {
            BasicFileAttributes before = attributes(source);
            if (before.size() != expectedSize)
                throw new IOException("GRIB recovery source size changed");
            MessageDigest digest = digest();
            try (var input = new DigestInputStream(Files.newInputStream(source), digest);
                    var output = new java.io.BufferedOutputStream(Files.newOutputStream(index), 64 * 1024)) {
                GribIndexWriter.write(input, output);
            }
            if (!HexFormat.of().formatHex(digest.digest()).equals(sha256) || !same(before, attributes(source)))
                throw new IOException("GRIB recovery source changed");
            return install(source, index, file, instance, expectedSize, sha256, expiry);
        } finally {
            Files.deleteIfExists(index);
            pending.remove(index);
        }
    }

    private synchronized Artifact install(Path source, Path index, long file, int instance, long size, String sha256,
            long expiry) throws IOException {
        validateDigest(sha256);
        source = source.toAbsolutePath().normalize();
        if (source.startsWith(configuredRepository))
            source = repository.resolve(configuredRepository.relativize(source));
        if (!source.startsWith(repository) || source.getParent() == null
                || !repository.relativize(source).getName(0).toString().matches("volume[0-9]+"))
            throw new IOException("GRIB source is outside the Mover repository");
        Path volume = repository.resolve(repository.relativize(source).getName(0));
        if (!source.toRealPath().startsWith(volume.toRealPath()))
            throw new IOException("GRIB source escapes its storage volume");
        BasicFileAttributes before = attributes(source);
        if (before.size() != size)
            throw new IOException("GRIB source size changed");
        Path artifacts = directory(volume.resolve(DIRECTORY));
        String id = UUID.randomUUID().toString().replace("-", "");
        Path destination = directory(artifacts.resolve(id));
        boolean installed = false;
        try {
            Path retained = destination.resolve("source");
            // Same-volume links retain the received bytes without another payload write.
            Files.createLink(retained, source);
            var permissions = Files.getPosixFilePermissions(retained);
            permissions.removeAll(java.util.Set.of(java.nio.file.attribute.PosixFilePermission.OWNER_WRITE,
                    java.nio.file.attribute.PosixFilePermission.GROUP_WRITE,
                    java.nio.file.attribute.PosixFilePermission.OTHERS_WRITE));
            Files.setPosixFilePermissions(retained, permissions);
            if (!same(before, attributes(retained)) || !same(before, attributes(source)))
                throw new IOException("GRIB source changed during retention");
            Files.move(index, destination.resolve("index"));
            Files.setPosixFilePermissions(destination.resolve("index"), PosixFilePermissions.fromString("r--------"));
            Properties metadata = new Properties();
            metadata.setProperty("directory", repository.relativize(destination).toString());
            metadata.setProperty("sourceSize", Long.toString(size));
            metadata.setProperty("indexSize", Long.toString(Files.size(destination.resolve("index"))));
            metadata.setProperty("sha256", sha256);
            metadata.setProperty("definitions", GribDefinitions.sha256());
            metadata.setProperty("expiry", Long.toString(expiry));
            metadata.setProperty("fileKey", String.valueOf(before.fileKey()));
            metadata.setProperty("modified", before.lastModifiedTime().toString());
            Properties reference = new Properties();
            reference.setProperty("id", id);
            Path owner = owner(file, instance, sha256, metadata.getProperty("definitions"));
            metadata.setProperty("owner", owner.getFileName().toString());
            save(registry.resolve(id + ".properties"), metadata);
            save(owner, reference);
            installed = true;
            return artifact(id, metadata);
        } finally {
            if (!installed) {
                Files.deleteIfExists(registry.resolve(id + ".properties"));
                deleteArtifact(destination);
            }
        }
    }

    synchronized InputStream open(String id, boolean index, long offset, long length) throws IOException {
        Properties metadata = metadata(id);
        if (number(metadata, "expiry") <= System.currentTimeMillis())
            throw new IOException("GRIB artifact expired");
        long size = number(metadata, index ? "indexSize" : "sourceSize");
        if (offset < 0 || length < 0 || offset > size || length > size - offset)
            throw new IOException("Invalid GRIB artifact range");
        Path source = sourcePath(metadata);
        validateSource(source, metadata);
        Path path = index ? source.resolveSibling("index") : source;
        FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        try {
            if (channel.size() != size)
                throw new IOException("GRIB artifact size changed");
            channel.position(offset);
            return new FilterInputStream(Channels.newInputStream(channel)) {
                private long remaining = length;

                @Override
                public int read(byte[] bytes, int start, int count) throws IOException {
                    if (count == 0)
                        return 0;
                    if (remaining == 0)
                        return -1;
                    int read = super.read(bytes, start, (int) Math.min(count, remaining));
                    if (read < 0)
                        throw new java.io.EOFException("Truncated GRIB artifact");
                    remaining -= read;
                    return read;
                }

                @Override
                public int read() throws IOException {
                    byte[] one = new byte[1];
                    return read(one, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(one[0]);
                }
            };
        } catch (IOException failure) {
            channel.close();
            throw failure;
        }
    }

    void cleanup(long now) throws IOException {
        try (var entries = Files.newDirectoryStream(registry, "*.properties")) {
            for (Path entry : entries) {
                try {
                    cleanupEntry(entry, now);
                } catch (IOException failure) {
                    LOG.log(System.Logger.Level.WARNING, "Cannot clean GRIB artifact " + entry.getFileName(), failure);
                }
            }
        }
        try (var entries = Files.newDirectoryStream(registry.resolve("pending"))) {
            for (Path entry : entries)
                if (!pending.contains(entry) && Files.getLastModifiedTime(entry, LinkOption.NOFOLLOW_LINKS)
                        .toMillis() < now - ORPHAN_LIFETIME)
                    Files.deleteIfExists(entry);
        }
        try (var volumes = Files.newDirectoryStream(repository, "volume*")) {
            for (Path volume : volumes) {
                Path artifacts = volume.resolve(DIRECTORY);
                if (!Files.isDirectory(artifacts, LinkOption.NOFOLLOW_LINKS))
                    continue;
                try (var entries = Files.newDirectoryStream(artifacts)) {
                    for (Path entry : entries) {
                        String id = entry.getFileName().toString();
                        if (id.matches("[0-9a-f]{32}") && !Files.exists(registry.resolve(id + ".properties"))
                                && Files.getLastModifiedTime(entry, LinkOption.NOFOLLOW_LINKS).toMillis() < now
                                        - ORPHAN_LIFETIME)
                            deleteArtifact(entry);
                    }
                }

            }
        }
    }

    private synchronized void cleanupEntry(Path entry, long now) throws IOException {
        Properties metadata = load(entry);
        if (number(metadata, "expiry") > now)
            return;
        try {
            Path source = sourcePath(metadata);
            deleteArtifact(source.getParent());
        } catch (java.nio.file.NoSuchFileException absent) {
            // Metadata can outlive a removed storage volume; do not retain its stale owner.
        }
        String owner = metadata.getProperty("owner");
        if (owner != null && owner.matches("[0-9a-f-]+\\.properties")) {
            Path reference = registry.resolve("owners").resolve(owner);
            if (Files.exists(reference)
                    && entry.getFileName().toString().equals(load(reference).getProperty("id") + ".properties"))
                Files.deleteIfExists(reference);
        }
        Files.deleteIfExists(entry);
    }

    private Properties metadata(String id) throws IOException {
        if (id == null || !id.matches("[0-9a-f]{32}"))
            throw new IOException("Invalid GRIB artifact identifier");
        return load(registry.resolve(id + ".properties"));
    }

    private Path sourcePath(Properties metadata) throws IOException {
        Path relative = Path.of(metadata.getProperty("directory")).normalize();
        Path path = repository.resolve(relative).normalize();
        if (relative.isAbsolute() || relative.getNameCount() != 3
                || !relative.getName(0).toString().matches("volume[0-9]+") || !path.startsWith(repository)
                || !path.getFileName().toString().matches("[0-9a-f]{32}")
                || !DIRECTORY.equals(path.getParent().getFileName().toString()) || !path.toRealPath().equals(repository
                        .resolve(relative.getName(0)).toRealPath().resolve(DIRECTORY).resolve(path.getFileName())))
            throw new IOException("Invalid GRIB artifact location");
        return path.resolve("source");
    }

    private static void validateSource(Path path, Properties metadata) throws IOException {
        BasicFileAttributes attrs = attributes(path);
        if (attrs.size() != number(metadata, "sourceSize")
                || !String.valueOf(attrs.fileKey()).equals(metadata.getProperty("fileKey"))
                || !attrs.lastModifiedTime().toString().equals(metadata.getProperty("modified")))
            throw new IOException("GRIB artifact source changed");
    }

    private Path owner(long file, int instance, String sha256, String definitions) throws IOException {
        String key = file + ":" + instance + ":" + sha256 + ":" + definitions;
        return registry.resolve("owners").resolve(
                HexFormat.of().formatHex(digest().digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                        + ".properties");
    }

    private static Artifact artifact(String id, Properties metadata) throws IOException {
        return new Artifact(id, number(metadata, "sourceSize"), number(metadata, "indexSize"),
                metadata.getProperty("sha256"), metadata.getProperty("definitions"));
    }

    private static void validateDigest(String value) throws IOException {
        if (value == null || !value.matches("[0-9a-f]{64}"))
            throw new IOException("Missing acquired GRIB SHA256");
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.fileKey() == null)
            throw new IOException("GRIB artifacts require local regular files");
        return attributes;
    }

    private static boolean same(BasicFileAttributes first, BasicFileAttributes second) {
        return first.size() == second.size() && first.lastModifiedTime().equals(second.lastModifiedTime())
                && first.fileKey().equals(second.fileKey());
    }

    private static long number(Properties metadata, String name) throws IOException {
        try {
            return Long.parseLong(metadata.getProperty(name));
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid GRIB artifact metadata", invalid);
        }
    }

    private static Properties load(Path path) throws IOException {
        if (Files.isSymbolicLink(path) || Files.size(path) > 8192)
            throw new IOException("Invalid GRIB artifact metadata file");
        Properties properties = new Properties();
        try (var input = Files.newInputStream(path)) {
            properties.load(input);
        }
        return properties;
    }

    private static void save(Path path, Properties properties) throws IOException {
        Path temporary = Files.createTempFile(path.getParent(), "metadata-", ".tmp");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                properties.store(output, null);
            }
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static void deleteArtifact(Path directory) throws IOException {
        Files.deleteIfExists(directory.resolve("source"));
        Files.deleteIfExists(directory.resolve("index"));
        Files.deleteIfExists(directory);
    }

    @Override
    public void close() {
        if (cleanup != null)
            cleanup.shutdownNow();
    }
}

package com.luma.documents;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;

record FileStorage(Path root) implements DocumentStorage {
    private Path file(UUID key) throws IOException {
        if (Files.isSymbolicLink(root)) throw new IOException("Invalid storage directory");
        return root.resolve(key.toString());
    }

    public void put(UUID key, byte[] bytes) throws IOException {
        if (root.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createDirectories(root, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
        } else {
            Files.createDirectories(root);
        }
        Files.write(file(key), bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    public byte[] read(UUID key, int size) throws IOException {
        try (var input = Files.newInputStream(file(key), LinkOption.NOFOLLOW_LINKS)) {
            return input.readNBytes(size + 1);
        }
    }

    public void delete(UUID key) throws IOException {
        Files.deleteIfExists(file(key));
    }
}

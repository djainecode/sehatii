package com.sehatii.shared.internal;

import com.sehatii.shared.FileStore;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * IF-18 on local disk (log 15.7; S5-11 e; deployment 1.1: "File volume: the FileStore's local disk"). Every file is
 * one file under the root folder, {@code sehatii.files.root}: {@code backend/local/files} in dev (git ignores
 * {@code local/}), a temporary folder in the tests, and a named Docker volume in the demo (compose.yaml).
 *
 * <p>A key is 24 random bytes in base64url (32 characters), so it can't be guessed and says nothing about the file
 * (security summary 1.2, section 5). The file goes to a temporary name first and is moved into place once complete,
 * so a reader never sees half a file; its size and SHA-256 are counted while it's written. A key that doesn't have
 * the key's shape is refused, so no key can name a path outside the root.
 */
@Component
class LocalDiskFileStore implements FileStore {

    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{32}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Path root;

    LocalDiskFileStore(@Value("${sehatii.files.root}") String root) throws IOException {
        this.root = Path.of(root).toAbsolutePath().normalize();
        Files.createDirectories(this.root);
    }

    @Override
    public StoredFile put(InputStream in, String contentType) throws IOException {
        byte[] random = new byte[24];
        RANDOM.nextBytes(random);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        Path target = path(key);
        Path partial = target.resolveSibling(key + ".part");
        MessageDigest sha256 = sha256();
        long size;
        try (OutputStream out = new DigestOutputStream(Files.newOutputStream(partial), sha256)) {
            size = in.transferTo(out);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(partial);
            throw e;
        }
        Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        return new StoredFile(key, size, sha256.digest());
    }

    @Override
    public Optional<InputStream> get(String key) throws IOException {
        Path file = path(key);
        return Files.isRegularFile(file) ? Optional.of(Files.newInputStream(file)) : Optional.empty();
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(path(key));
    }

    private Path path(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("not a file store key");
        }
        return root.resolve(key);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}

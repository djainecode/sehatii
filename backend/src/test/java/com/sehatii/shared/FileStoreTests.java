package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.WebTestBase;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/**
 * T-2108, IF-18 {@code FileStore} on local disk (slice 3, D1; log 15.7; FR-FIL-01): a file put under a random key
 * comes back byte for byte with its size and SHA-256, the key says nothing about the file and names no path outside
 * the root, no half-written file is left, and a deleted or unknown key is simply gone (JB-04: "a key that's already
 * gone counts as deleted"). The type checked by content and the size limit are EP-050's ({@code DocumentTypesTests},
 * {@code ApplicationApiTests}), and so is the file record.
 */
class FileStoreTests extends WebTestBase {

    @Autowired
    FileStore files;

    @Value("${sehatii.files.root}")
    String root;

    @Test
    void t2108_putGetDelete_theBytesTheirSizeAndSha256_underARandomKey() throws Exception {
        byte[] bytes = "%PDF-1.7 a small test document".getBytes();
        FileStore.StoredFile stored = files.put(new ByteArrayInputStream(bytes), "application/pdf");
        try {
            assertThat(stored.key()).matches("^[A-Za-z0-9_-]{32}$");
            assertThat(stored.size()).isEqualTo(bytes.length);
            assertThat(stored.sha256()).isEqualTo(MessageDigest.getInstance("SHA-256").digest(bytes));
            try (InputStream in = files.get(stored.key()).orElseThrow()) {
                assertThat(in.readAllBytes()).isEqualTo(bytes);
            }
            assertThat(Files.isRegularFile(Path.of(root).resolve(stored.key()))).isTrue();
            try (var list = Files.list(Path.of(root))) {
                assertThat(list.map(p -> p.getFileName().toString())).noneMatch(n -> n.endsWith(".part"));
            }
        } finally {
            files.delete(stored.key());
        }
        assertThat(files.get(stored.key())).isEmpty();
        files.delete(stored.key());
    }

    @Test
    void t2108_keysAreNeverReused_andAKeyThatIsNotAKeyIsRefused() throws Exception {
        Set<String> keys = new HashSet<>();
        try {
            for (int i = 0; i < 20; i++) {
                keys.add(files.put(new ByteArrayInputStream(new byte[] { (byte) i }), "image/png").key());
            }
            assertThat(keys).hasSize(20);
        } finally {
            for (String key : keys) {
                files.delete(key);
            }
        }
        for (String bad : new String[] { "../application.yml", "/etc/passwd", "short", "", null }) {
            assertThatThrownBy(() -> files.get(bad)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> files.delete(bad)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(files.get("A".repeat(32))).as("a key with the right shape that nobody stored").isEmpty();
    }
}

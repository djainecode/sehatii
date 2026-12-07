package com.sehatii.shared;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * IF-18, the stored files (module map 1.2, section 3; class diagrams 1.2, section 9; log 15.7; FR-FIL-01): put, get
 * and delete a file by key. Practitioner's application documents use it from slice 3 (EP-050, EP-053, JB-04), the
 * doctor photo later.
 *
 * <p>In v1 the implementation is a folder on local disk, in the shared kernel's infrastructure (S5-11 e), on a Docker
 * volume in the demo (deployment 1.1); MinIO replaces it at extraction, behind the same interface. The key is random
 * and says nothing about the file (security summary 1.2, section 5): the original name is the caller's to keep, for
 * display only. Nothing here checks a file's type or size; the caller does that before {@link #put}.
 */
public interface FileStore {

    /** A stored file: its key, its size in bytes and its SHA-256 (V004's {@code file_record}). */
    record StoredFile(String key, long size, byte[] sha256) {
    }

    /**
     * Stores the stream's bytes under a new random key. The file is complete when this returns, never half written.
     *
     * @param contentType the type the caller checked; kept by the caller's record, not by the store
     */
    StoredFile put(InputStream in, String contentType) throws IOException;

    /** The file's bytes, or empty if no file has this key (it was deleted, or never existed). */
    Optional<InputStream> get(String key) throws IOException;

    /** Deletes the file. A key that's already gone counts as deleted (job catalog 1.2, JB-04). */
    void delete(String key) throws IOException;
}

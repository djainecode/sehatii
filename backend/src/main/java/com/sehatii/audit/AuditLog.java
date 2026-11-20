package com.sehatii.audit;

/**
 * IF-16 {@code AuditLog} (module map 1.2; class diagrams 1.2; log 11.3; FR-AUD-01, FR-AUD-02): records one entry
 * of the append-only audit log, {@code audit.audit_entry}.
 *
 * <p>It is a call inside the caller's transaction (sequences 1.1, section 1), so an action and its entry commit
 * together and a rolled-back action leaves no entry (T-2110). Called with no transaction open, it commits the entry
 * on its own: a failed login has no action to commit with, only its entry (S5-18).
 *
 * <p>The action is one of {@link AuditCodes}' codes (S5-18), the entity one of its entity types. The summary is
 * English, carries no contact data and no token (S5-11 f), and is cut to 500 characters. The IP is the caller's
 * remote address (the forwarded one behind the demo's proxy), cut to 45 characters.
 */
public interface AuditLog {

    void record(Actor actor, String action, String entityType, String entityId, String summary, String ip);
}

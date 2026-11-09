package com.sehatii.identity.internal.security;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The permission codes of each role, as data (DL-10, FR-ACC-08, S5-27 A): the 22 rows of
 * {@code identity.role_permission} (V011). Read once, on first use, not at construction, so the read always comes
 * after Flyway has migrated a fresh database. A service entry point checks a code with
 * {@code @PreAuthorize("hasAuthority('AGENDA_VIEW')")}, never a role name, so the ST1 assistant can later hold part
 * of a doctor's codes (T-5009).
 */
@Component
class PermissionCatalog {

    private final JdbcTemplate jdbc;
    private volatile Map<String, Set<String>> byRole;

    PermissionCatalog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The codes of a role; empty for a role with none. */
    Set<String> codesOf(String role) {
        Map<String, Set<String>> map = byRole;
        if (map == null) {
            synchronized (this) {
                map = byRole;
                if (map == null) {
                    map = load();
                    byRole = map;
                }
            }
        }
        return map.getOrDefault(role, Set.of());
    }

    private Map<String, Set<String>> load() {
        Map<String, Set<String>> map = new HashMap<>();
        jdbc.query("select role, permission from identity.role_permission", rs -> {
            map.computeIfAbsent(rs.getString("role"), r -> new TreeSet<>()).add(rs.getString("permission"));
        });
        Map<String, Set<String>> frozen = new HashMap<>();
        map.forEach((role, codes) -> frozen.put(role, Set.copyOf(codes)));
        return Map.copyOf(frozen);
    }
}

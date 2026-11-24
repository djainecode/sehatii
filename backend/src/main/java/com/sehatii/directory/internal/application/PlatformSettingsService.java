package com.sehatii.directory.internal.application;

import com.sehatii.directory.PlatformSettings;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IF-12 {@link PlatformSettings} on {@code directory.platform_setting} (V010), read at each call. */
@Service
class PlatformSettingsService implements PlatformSettings {

    private final JdbcTemplate jdbc;

    PlatformSettingsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public int leadTimeMinutes() {
        // value is jsonb; an INTEGER setting holds a JSON number such as 60
        Integer minutes = jdbc.queryForObject("select (value #>> '{}')::integer from directory.platform_setting"
                + " where key = 'LEAD_TIME_MINUTES'", Integer.class);
        if (minutes == null) {
            throw new IllegalStateException("LEAD_TIME_MINUTES has no value (V010)");
        }
        return minutes;
    }
}

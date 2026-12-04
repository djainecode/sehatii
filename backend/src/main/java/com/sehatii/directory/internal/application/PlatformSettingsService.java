package com.sehatii.directory.internal.application;

import com.sehatii.directory.PlatformSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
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

    @Override
    @Transactional(readOnly = true)
    public PolicyDefaults defaults() {
        Map<String, String> v = column("value");
        return new PolicyDefaults(text(v, "BOOKING_MODE"), text(v, "MINIMUM_PATIENT_LEVEL"),
                text(v, "MODIFICATION_POLICY"), Integer.parseInt(v.get("CANCELLATION_WINDOW_HOURS")),
                Integer.parseInt(v.get("BOOKING_HORIZON_WEEKS")), Integer.parseInt(v.get("DEFAULT_SLOT_LENGTH_MINUTES")),
                text(v, "PRICE_VISIBILITY"), text(v, "PROFILE_EXPOSURE"), texts(v.get("ALLOWED_CHANNELS")));
    }

    @Override
    @Transactional(readOnly = true)
    public AllowedValues allowed() {
        Map<String, String> a = column("allowed_values");
        return new AllowedValues(texts(a.get("BOOKING_MODE")), texts(a.get("MINIMUM_PATIENT_LEVEL")),
                texts(a.get("MODIFICATION_POLICY")), numbers(a.get("CANCELLATION_WINDOW_HOURS")),
                numbers(a.get("BOOKING_HORIZON_WEEKS")), numbers(a.get("DEFAULT_SLOT_LENGTH_MINUTES")),
                texts(a.get("PRICE_VISIBILITY")), texts(a.get("PROFILE_EXPOSURE")), texts(a.get("ALLOWED_CHANNELS")));
    }

    /**
     * One jsonb column of every setting, as PostgreSQL writes it as text: a string setting's value is a JSON string,
     * a choice list a JSON array (V010). An array's elements come back one per row, in order, through
     * {@code jsonb_array_elements_text}, so no JSON parser is needed here.
     */
    private Map<String, String> column(String name) {
        Map<String, String> out = new HashMap<>();
        jdbc.query("select key, " + name + "::text from directory.platform_setting where " + name + " is not null",
                (RowCallbackHandler) rs -> out.put(rs.getString(1), rs.getString(2)));
        return out;
    }

    /** A JSON string's text ({@code "FREE"} gives FREE). */
    private static String text(Map<String, String> values, String key) {
        String raw = values.get(key);
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '"') {
            throw new IllegalStateException(key + " has no text value (V010)");
        }
        return raw.substring(1, raw.length() - 1);
    }

    /** A JSON array of strings, in order ({@code ["IN_APP","EMAIL"]}). V010's values hold no comma or quote. */
    private static List<String> texts(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        String inner = raw.trim();
        inner = inner.substring(1, inner.length() - 1).trim();
        if (inner.isEmpty()) {
            return out;
        }
        for (String part : inner.split(",")) {
            String s = part.trim();
            out.add(s.startsWith("\"") ? s.substring(1, s.length() - 1) : s);
        }
        return out;
    }

    /** A JSON array of integers, in order. */
    private static List<Integer> numbers(String raw) {
        return texts(raw).stream().map(Integer::valueOf).toList();
    }
}

// Reads/writes DB-stored runtime toggles (auto-generation, reminders) with a short cache; defaults to enabled if the DB is unreachable.
package com.arabicquest.service;

import com.arabicquest.model.RuntimeSetting;
import com.arabicquest.repository.RuntimeSettingRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RuntimeSettingsService {

    public static final String AUTO_GENERATION = "auto_generation_enabled";
    public static final String REMINDERS = "reminders_enabled";
    private static final long CACHE_TTL_MS = 10_000L;

    private record Cached(boolean value, long loadedAtMs) {}

    private final RuntimeSettingRepository repository;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public RuntimeSettingsService(RuntimeSettingRepository repository) {
        this.repository = repository;
    }

    public boolean isAutoGenerationEnabled() {
        return readBoolean(AUTO_GENERATION, true);
    }

    public boolean isRemindersEnabled() {
        return readBoolean(REMINDERS, true);
    }

    public Map<String, Boolean> getToggles() {
        Map<String, Boolean> out = new LinkedHashMap<>();
        out.put("autoGenerationEnabled", isAutoGenerationEnabled());
        out.put("remindersEnabled", isRemindersEnabled());
        return out;
    }

    public Map<String, Boolean> updateToggles(Boolean autoGeneration, Boolean reminders) {
        if (autoGeneration != null) write(AUTO_GENERATION, autoGeneration);
        if (reminders != null) write(REMINDERS, reminders);
        return getToggles();
    }

    private boolean readBoolean(String key, boolean defaultValue) {
        long now = System.currentTimeMillis();
        Cached hit = cache.get(key);
        if (hit != null && now - hit.loadedAtMs() < CACHE_TTL_MS) {
            return hit.value();
        }
        try {
            boolean v = repository.findById(key).map(s -> Boolean.parseBoolean(s.getValue())).orElse(defaultValue);
            cache.put(key, new Cached(v, now));
            return v;
        } catch (Exception ex) {
            return hit != null ? hit.value() : defaultValue;
        }
    }

    private void write(String key, boolean value) {
        RuntimeSetting row = repository.findById(key).orElseGet(() -> new RuntimeSetting(key, "true"));
        row.setValue(Boolean.toString(value));
        row.setUpdatedAt(Instant.now());
        repository.save(row);
        cache.put(key, new Cached(value, System.currentTimeMillis()));
    }
}

package com.campuscore.settings;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.NotFoundException;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {
    private final SystemSettingRepository repository;

    public SettingsService(SystemSettingRepository repository) {
        this.repository = repository;
    }

    public int getInt(SettingKey key) {
        return Integer.parseInt(raw(key));
    }

    public BigDecimal getDecimal(SettingKey key) {
        return new BigDecimal(raw(key));
    }

    public boolean getBoolean(SettingKey key) {
        return Boolean.parseBoolean(raw(key));
    }

    @Transactional(readOnly = true)
    public List<SystemSetting> all() {
        return repository.findAll(Sort.by("key"));
    }

    @Transactional
    public SystemSetting update(String key, String value) {
        SystemSetting setting = repository.findById(key).orElseThrow(() -> new NotFoundException("Setting", key));
        String v = value == null ? "" : value.trim();
        try {
            switch (setting.getValueType()) {
                case "INT" -> { if (Integer.parseInt(v) < 0) throw new NumberFormatException(); }
                case "DECIMAL" -> { if (new BigDecimal(v).signum() < 0) throw new NumberFormatException(); }
                case "BOOLEAN" -> { if (!v.equals("true") && !v.equals("false")) throw new NumberFormatException(); }
                default -> { if (v.isEmpty()) throw new NumberFormatException(); }
            }
        } catch (NumberFormatException e) {
            throw new BusinessRuleException("CFG-01",
                    "Value '" + v + "' is not a valid non-negative " + setting.getValueType() + " for " + key);
        }
        setting.setValue(v);
        return setting;
    }

    private String raw(SettingKey key) {
        return repository.findById(key.name())
                .map(SystemSetting::getValue)
                .orElseThrow(() -> new IllegalStateException("Missing system setting " + key));
    }
}

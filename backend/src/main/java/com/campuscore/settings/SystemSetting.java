package com.campuscore.settings;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "system_setting")
public class SystemSetting {
    @Id
    @Column(name = "setting_key")
    private String key;

    @Column(name = "setting_value", nullable = false)
    private String value;

    @Column(name = "value_type", nullable = false)
    private String valueType;

    private String description;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SystemSetting() {}

    public SystemSetting(String key, String value, String valueType, String description) {
        this.key = key;
        this.value = value;
        this.valueType = valueType;
        this.description = description;
        this.updatedAt = Instant.now();
    }

    public String getKey() { return key; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; this.updatedAt = Instant.now(); }
    public String getValueType() { return valueType; }
    public String getDescription() { return description; }
    public Instant getUpdatedAt() { return updatedAt; }
}

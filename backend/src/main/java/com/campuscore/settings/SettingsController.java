package com.campuscore.settings;

import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings")
public class SettingsController {
    private final SettingsService settings;

    public SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    public record UpdateSetting(String value) {}

    @GetMapping
    public List<SystemSetting> all() {
        return settings.all();
    }

    @PutMapping("/{key}")
    public SystemSetting update(@PathVariable String key, @RequestBody UpdateSetting body) {
        return settings.update(key, body.value());
    }
}

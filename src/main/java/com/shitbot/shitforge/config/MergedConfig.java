package com.shitbot.shitforge.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class MergedConfig {
    private final YamlConfiguration base;
    private final YamlConfiguration override;

    public MergedConfig(YamlConfiguration base, YamlConfiguration override) {
        this.base = base;
        this.override = override;
    }

    public boolean contains(String path) {
        return override.contains(path) || base.contains(path);
    }

    public String getString(String path, String def) {
        return override.contains(path) ? override.getString(path, def) : base.getString(path, def);
    }

    public int getInt(String path, int def) {
        return override.contains(path) ? override.getInt(path, def) : base.getInt(path, def);
    }

    public boolean getBoolean(String path, boolean def) {
        return override.contains(path) ? override.getBoolean(path, def) : base.getBoolean(path, def);
    }

    public List<String> getStringList(String path) {
        return override.contains(path) ? override.getStringList(path) : base.getStringList(path);
    }

    public Set<String> getKeys(String path) {
        Set<String> out = new LinkedHashSet<>();
        ConfigurationSection b = base.getConfigurationSection(path);
        if (b != null) out.addAll(b.getKeys(false));
        ConfigurationSection o = override.getConfigurationSection(path);
        if (o != null) out.addAll(o.getKeys(false));
        return out;
    }
}

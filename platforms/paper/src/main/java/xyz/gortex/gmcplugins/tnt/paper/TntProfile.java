// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.tnt.paper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import xyz.gortex.gmcplugins.tnt.common.ExplosionBudget;

final class TntProfile {
    final Set<String> worlds;
    final Set<Material> materials;
    final ExplosionBudget budget;
    final int fuseTicks;
    final float radius;
    final boolean damage;
    private final String id;
    private final String name;
    private final List<String> lore;

    private TntProfile(String id, ConfigurationSection config) {
        this.id = id;
        this.worlds = TntPlugin.strings(config, "worlds");
        if (worlds.isEmpty()) {
            throw new IllegalArgumentException("Для профиля " + id + " укажите разрешённые миры.");
        }
        name = config.getString("name", id);
        lore = new ArrayList<>();
        Object rawLore = config.get("lore", Collections.emptyList());
        if (name.length() > 96 || !(rawLore instanceof List<?>) || ((List<?>) rawLore).size() > 8) {
            throw new IllegalArgumentException("Некорректное оформление профиля " + id + ".");
        }
        for (Object line : (List<?>) rawLore) {
            if (!(line instanceof String) || ((String) line).length() > 160) {
                throw new IllegalArgumentException("Некорректное описание профиля " + id + ".");
            }
            lore.add((String) line);
        }
        fuseTicks = TntPlugin.integer(config, "fuse-ticks", 80, 1, 200);
        radius = TntPlugin.integer(config, "radius", 4, 1, 8);
        budget = new ExplosionBudget(TntPlugin.integer(config, "max-blocks", 0, 0, 4096));
        materials = TntPlugin.materials(config, "allowed-blocks");
        Object attack = config.get("damage-entities", false);
        if (!(attack instanceof Boolean)) {
            throw new IllegalArgumentException("damage-entities должен быть логическим значением.");
        }
        damage = (Boolean) attack;
    }

    static Map<String, TntProfile> read(ConfigurationSection root) {
        ConfigurationSection section = root.getConfigurationSection("profiles");
        if (section == null) {
            if (root.contains("profiles")) {
                throw new IllegalArgumentException("profiles должен быть разделом.");
            }
            return Collections.emptyMap();
        }
        Set<String> ids = section.getKeys(false);
        if (ids.size() > 32) {
            throw new IllegalArgumentException("Разрешено не больше 32 профилей.");
        }
        Map<String, TntProfile> profiles = new LinkedHashMap<>();
        for (String id : ids) {
            ConfigurationSection config = section.getConfigurationSection(id);
            if (config == null || !id.matches("[a-z0-9_-]{1,32}")) {
                throw new IllegalArgumentException("Некорректный ID профиля: " + id);
            }
            profiles.put(id, new TntProfile(id, config));
        }
        return Collections.unmodifiableMap(profiles);
    }

    ItemStack item(NamespacedKey key, int amount) {
        ItemStack item = new ItemStack(Material.TNT, amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }
}

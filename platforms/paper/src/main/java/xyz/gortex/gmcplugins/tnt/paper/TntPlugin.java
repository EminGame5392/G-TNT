// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.tnt.paper;

import java.util.EnumSet;
import java.util.Iterator;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.plugin.java.JavaPlugin;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.tnt.common.ExplosionBudget;

public final class TntPlugin extends JavaPlugin implements Listener {
    private final Set<String> worlds = new HashSet<>();
    private final Set<Material> materials = EnumSet.noneOf(Material.class);
    private ExplosionBudget budget;

    @Override
    public void onEnable() {
        if (getServer().getServicesManager().load(GCoreApi.class) == null) {
            getLogger().severe("Сервис G-Core недоступен.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        try {
            if (!getConfig().isInt("max-blocks") || !getConfig().isList("worlds")
                    || !getConfig().isList("allowed-blocks")) {
                throw new IllegalArgumentException("Проверьте max-blocks, worlds и allowed-blocks.");
            }
            budget = new ExplosionBudget(getConfig().getInt("max-blocks"));
            worlds.addAll(getConfig().getStringList("worlds"));
            for (String name : getConfig().getStringList("allowed-blocks")) {
                Material material = Material.matchMaterial(name);
                if (material == null || !material.isBlock() || material.isAir()) {
                    throw new IllegalArgumentException("Недопустимый блок: " + name);
                }
                materials.add(material);
            }
        } catch (IllegalArgumentException failed) {
            getLogger().severe(failed.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void restrict(EntityExplodeEvent event) {
        if (!(event.getEntity() instanceof TNTPrimed) || !worlds.contains(event.getLocation().getWorld().getName())) {
            return;
        }
        Iterator<Block> blocks = event.blockList().iterator();
        int accepted = 0;
        while (blocks.hasNext()) {
            if (materials.contains(blocks.next().getType()) && budget.permitsNext(accepted)) {
                accepted++;
            } else {
                blocks.remove();
            }
        }
    }
}

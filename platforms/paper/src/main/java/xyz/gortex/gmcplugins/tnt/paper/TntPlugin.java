// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.tnt.paper;

import com.destroystokyo.paper.event.block.TNTPrimeEvent;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.HashSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.plugin.java.JavaPlugin;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.tnt.common.ExplosionBudget;

public final class TntPlugin extends JavaPlugin implements Listener {
    private static final int MAX_CONFIG_BYTES = 64 * 1024;
    private static final long RELOAD_NANOS = TimeUnit.SECONDS.toNanos(5);
    private final Map<Location, PrimeTicket> priming = new HashMap<>();
    private NamespacedKey profileTag;
    private Rules rules;
    private boolean reloading;

    @Override
    public void onEnable() {
        if (getServer().getServicesManager().load(GCoreApi.class) == null) {
            getLogger().severe("Сервис G-Core недоступен.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        profileTag = new NamespacedKey(this, "profile");
        try {
            rules = new Rules(getConfig());
        } catch (IllegalArgumentException failed) {
            getLogger().severe(failed.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && "types".equalsIgnoreCase(args[0])) {
            if (permitted(sender, "gtnt.types")) {
                reply(sender, "types", "Профили TNT: {types}.", "{types}",
                        rules.profiles.isEmpty() ? "—" : String.join(", ", rules.profiles.keySet()));
            }
            return true;
        }
        if (args.length >= 3 && args.length <= 4 && "give".equalsIgnoreCase(args[0])) {
            if (permitted(sender, "gtnt.give")) {
                give(sender, args);
            }
            return true;
        }
        if (args.length != 1 || !"reload".equalsIgnoreCase(args[0])) {
            return false;
        }
        if (!permitted(sender, "gtnt.reload")) {
            return true;
        }
        if (reloading) {
            sender.sendMessage(rules.busy);
            return true;
        }
        reloading = true;
        long start = System.nanoTime();
        Path file = getDataFolder().toPath().resolve("config.yml");
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            Rules candidate = null;
            try {
                candidate = load(file);
            } catch (IOException | InvalidConfigurationException | RuntimeException badConfig) {
                getLogger().warning("Конфигурация G-TNT не прочитана: " + badConfig.getClass().getSimpleName());
            }
            Rules loaded = candidate;
            if (isEnabled()) {
                getServer().getScheduler().runTask(this, () -> {
                    reloading = false;
                    if (loaded == null || System.nanoTime() - start >= RELOAD_NANOS) {
                        sender.sendMessage(rules.failed);
                        return;
                    }
                    rules = loaded;
                    sender.sendMessage(rules.reloaded);
                });
            }
        });
        return true;
    }

    private boolean permitted(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        reply(sender, "denied", "Недостаточно прав.", "", "");
        return false;
    }

    private void give(CommandSender sender, String[] args) {
        Player player = getServer().getPlayerExact(args[1]);
        TntProfile profile = rules.profiles.get(args[2]);
        int amount;
        try {
            amount = args.length == 4 ? Integer.parseInt(args[3]) : 1;
        } catch (NumberFormatException invalid) {
            amount = 0;
        }
        if (player == null || profile == null || amount < 1 || amount > 64) {
            reply(sender, "give-invalid", "Укажите онлайн-игрока, ID профиля и число от 1 до 64.", "", "");
            return;
        }
        ItemStack item = profile.item(profileTag, amount);
        Map<Integer, ItemStack> remainder = player.getInventory().addItem(item);
        int given = amount - remainder.values().stream().mapToInt(ItemStack::getAmount).sum();
        reply(sender, "given", "Выдано TNT: {amount}.", "{amount}", Integer.toString(given));
    }

    private void reply(CommandSender sender, String key, String fallback, String pattern, String value) {
        String message = rules.messages.getOrDefault(key, fallback);
        sender.sendMessage(pattern.isEmpty() ? message : message.replace(pattern, value));
    }

    private static Rules load(Path file) throws IOException, InvalidConfigurationException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("Ожидается файл config.yml.");
        }
        byte[] bytes = new byte[MAX_CONFIG_BYTES + 1];
        int length = 0;
        try (InputStream input = Files.newInputStream(file)) {
            while (length < bytes.length) {
                int read = input.read(bytes, length, bytes.length - length);
                if (read < 0) {
                    break;
                }
                length += read;
            }
        }
        if (length > MAX_CONFIG_BYTES) {
            throw new IOException("config.yml превышает 64 КиБ.");
        }
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(new String(bytes, 0, length, StandardCharsets.UTF_8));
        if (!config.contains("worlds") || !config.contains("allowed-blocks") || !config.contains("max-blocks")) {
            throw new IllegalArgumentException("Для применения укажите worlds, allowed-blocks и max-blocks.");
        }
        return new Rules(config);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void restrict(EntityExplodeEvent event) {
        if (!(event.getEntity() instanceof TNTPrimed)) {
            return;
        }
        TNTPrimed tnt = (TNTPrimed) event.getEntity();
        String id = profileOf(tnt);
        if (id != null) {
            TntProfile profile = profileInWorld(id, tnt.getWorld());
            if (profile == null) {
                event.setCancelled(true);
            } else {
                restrict(event, profile.materials, profile.budget);
            }
        } else if (rules.worlds.contains(event.getLocation().getWorld().getName())) {
            restrict(event, rules.materials, rules.budget);
        }
    }

    private static void restrict(EntityExplodeEvent event, Set<Material> materials, ExplosionBudget budget) {
        Iterator<Block> blocks = event.blockList().iterator();
        int accepted = 0;
        while (blocks.hasNext()) {
            Block block = blocks.next();
            if (budget.permitsNext(accepted) && materials.contains(block.getType())) {
                accepted++;
            } else {
                blocks.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void allowPlacement(BlockPlaceEvent event) {
        String id = profileOf(event.getItemInHand());
        if (id != null && (profileInWorld(id, event.getBlock().getWorld()) == null
                || !event.getPlayer().hasPermission("gtnt.use." + id))) {
            event.setCancelled(true);
            reply(event.getPlayer(), "place-denied", "Этот профиль TNT недоступен здесь.", "", "");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void preventUntrackedDispense(BlockDispenseEvent event) {
        if (profileOf(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void trackPlacement(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (!event.canBuild() || block.getType() != Material.TNT) {
            return;
        }
        String id = profileOf(event.getItemInHand());
        if (id == null) {
            clearPlacement(block);
        } else {
            block.getChunk().getPersistentDataContainer().set(placedKey(block), PersistentDataType.STRING, id);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void forgetBroken(BlockBreakEvent event) {
        if (event.getBlock().getType() == Material.TNT) {
            clearPlacement(event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void preventPistonMove(BlockPistonExtendEvent event) {
        if (event.getBlocks().stream().anyMatch(this::marked)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void preventPistonMove(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(this::marked)) {
            event.setCancelled(true);
        }
    }

    private boolean marked(Block block) {
        return block.getType() == Material.TNT && placedProfile(block) != null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void allowPriming(TNTPrimeEvent event) {
        String id = placedProfile(event.getBlock());
        if (id == null) {
            return;
        }
        Player player = initiatingPlayer(event.getPrimerEntity());
        if (profileInWorld(id, event.getBlock().getWorld()) == null || priming.size() >= 256
                || priming.containsKey(event.getBlock().getLocation())
                || (player != null && !player.hasPermission("gtnt.use." + id))) {
            event.setCancelled(true);
        }
    }

    private static Player initiatingPlayer(Entity primer) {
        if (primer instanceof Player) {
            return (Player) primer;
        }
        if (primer instanceof Projectile) {
            ProjectileSource shooter = ((Projectile) primer).getShooter();
            return shooter instanceof Player ? (Player) shooter : null;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void trackPriming(TNTPrimeEvent event) {
        Block block = event.getBlock();
        String id = placedProfile(block);
        if (id != null) {
            Location position = block.getLocation();
            PrimeTicket ticket = new PrimeTicket(id);
            priming.put(position, ticket);
            getServer().getScheduler().runTask(this, () -> {
                if (priming.remove(position, ticket)
                        && block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                        && block.getType() != Material.TNT) {
                    clearPlacement(block);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void transferProfile(EntitySpawnEvent event) {
        if (!(event.getEntity() instanceof TNTPrimed)) {
            return;
        }
        Location point = event.getLocation();
        Location position = new Location(point.getWorld(), point.getBlockX(), point.getBlockY(), point.getBlockZ());
        PrimeTicket ticket = priming.remove(position);
        if (ticket != null) {
            String id = ticket.profile;
            TNTPrimed tnt = (TNTPrimed) event.getEntity();
            tnt.getPersistentDataContainer().set(profileTag, PersistentDataType.STRING, id);
            TntProfile profile = profileInWorld(id, tnt.getWorld());
            if (profile != null) {
                tnt.setFuseTicks(profile.fuseTicks);
            }
            clearPlacement(position.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void primeExplosion(ExplosionPrimeEvent event) {
        if (!(event.getEntity() instanceof TNTPrimed)) {
            return;
        }
        TNTPrimed tnt = (TNTPrimed) event.getEntity();
        String id = profileOf(tnt);
        if (id != null) {
            TntProfile profile = profileInWorld(id, tnt.getWorld());
            if (profile == null || !loadedArea(tnt.getLocation(), (int) (profile.radius * 2) + 1)) {
                event.setCancelled(true);
            } else {
                event.setRadius(profile.radius);
                event.setFire(false);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void allowDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof TNTPrimed) {
            TNTPrimed tnt = (TNTPrimed) event.getDamager();
            String id = profileOf(tnt);
            if (id != null) {
                TntProfile profile = profileInWorld(id, tnt.getWorld());
                if (profile == null || !profile.damage) {
                    event.setCancelled(true);
                }
            }
        }
    }

    private static boolean loadedArea(Location point, int reach) {
        World world = point.getWorld();
        for (int x = (point.getBlockX() - reach) >> 4; x <= (point.getBlockX() + reach) >> 4; x++) {
            for (int z = (point.getBlockZ() - reach) >> 4; z <= (point.getBlockZ() + reach) >> 4; z++) {
                if (!world.isChunkLoaded(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public void onDisable() {
        priming.clear();
    }

    private static final class PrimeTicket {
        private final String profile;

        private PrimeTicket(String profile) {
            this.profile = profile;
        }
    }

    private TntProfile profileInWorld(String id, World world) {
        TntProfile profile = rules.profiles.get(id);
        return profile != null && profile.worlds.contains(world.getName()) ? profile : null;
    }

    private String profileOf(TNTPrimed tnt) {
        return tnt.getPersistentDataContainer().get(profileTag, PersistentDataType.STRING);
    }

    private String profileOf(ItemStack item) {
        ItemMeta meta = item.getType() == Material.TNT && item.hasItemMeta() ? item.getItemMeta() : null;
        return meta == null ? null : meta.getPersistentDataContainer().get(profileTag, PersistentDataType.STRING);
    }

    private NamespacedKey placedKey(Block block) {
        return new NamespacedKey(this, "placed_" + block.getX() + "_" + block.getY() + "_" + block.getZ());
    }

    private String placedProfile(Block block) {
        return block.getChunk().getPersistentDataContainer().get(placedKey(block), PersistentDataType.STRING);
    }

    private void clearPlacement(Block block) {
        block.getChunk().getPersistentDataContainer().remove(placedKey(block));
    }

    static int integer(ConfigurationSection config, String path, int fallback, int minimum, int maximum) {
        Object raw = config.get(path, fallback);
        if (!(raw instanceof Integer) || (Integer) raw < minimum || (Integer) raw > maximum) {
            throw new IllegalArgumentException(path + ": нужно целое число от " + minimum + " до " + maximum + ".");
        }
        return (Integer) raw;
    }

    static Set<Material> materials(ConfigurationSection config, String path) {
        Set<Material> materials = EnumSet.noneOf(Material.class);
        for (String name : strings(config, path)) {
            Material material = Material.matchMaterial(name);
            if (material == null || !material.isBlock() || material.isAir()) {
                throw new IllegalArgumentException("Недопустимый блок: " + name);
            }
            materials.add(material);
        }
        return materials;
    }

    static Set<String> strings(ConfigurationSection config, String path) {
        Object raw = config.get(path, Collections.emptyList());
        if (!(raw instanceof List<?>)) {
            throw new IllegalArgumentException(path + ": ожидается список строк.");
        }
        Set<String> values = new HashSet<>();
        for (Object value : (List<?>) raw) {
            if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
                throw new IllegalArgumentException(path + ": ожидается непустая строка.");
            }
            values.add((String) value);
        }
        return values;
    }

    private static final class Rules {
        private final Set<String> worlds;
        private final Set<Material> materials;
        private final Map<String, TntProfile> profiles;
        private final Map<String, String> messages = new HashMap<>();
        private final ExplosionBudget budget;
        private final String busy;
        private final String failed;
        private final String reloaded;

        private Rules(ConfigurationSection config) {
            budget = new ExplosionBudget(integer(config, "max-blocks", 0, 0, 4096));
            worlds = strings(config, "worlds");
            materials = materials(config, "allowed-blocks");
            profiles = TntProfile.read(config);
            ConfigurationSection configured = config.getConfigurationSection("messages");
            if (configured != null) {
                for (String name : configured.getKeys(false)) {
                    if (configured.isString(name)) {
                        messages.put(name, configured.getString(name));
                    }
                }
            }
            busy = config.getString("messages.busy", "G-TNT: конфигурация уже читается.");
            failed = config.getString("messages.failed", "G-TNT: сохранены прежние правила.");
            reloaded = config.getString("messages.reloaded", "G-TNT: правила обновлены.");
        }

    }
}

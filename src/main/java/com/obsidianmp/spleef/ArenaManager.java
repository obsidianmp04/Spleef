package com.obsidianmp.spleef;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gere l'ensemble des arenes, leur persistance et la selection de positions.
 */
public class ArenaManager {

    private final SpleefPlugin plugin;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    private Location globalLobby;

    // Selections temporaires des admins (pos1 / pos2)
    private final Map<UUID, Location> pos1 = new HashMap<>();
    private final Map<UUID, Location> pos2 = new HashMap<>();

    private File file;
    private FileConfiguration config;

    public ArenaManager(SpleefPlugin plugin) {
        this.plugin = plugin;
    }

    // ----------------------------------------------------------------
    // Acces aux arenes
    // ----------------------------------------------------------------

    public Arena getArena(String name) {
        if (name == null) {
            return null;
        }
        return arenas.get(name.toLowerCase());
    }

    public Collection<Arena> getArenas() {
        return arenas.values();
    }

    public boolean exists(String name) {
        return name != null && arenas.containsKey(name.toLowerCase());
    }

    public Arena createArena(String name) {
        Arena arena = new Arena(plugin, name);
        arenas.put(name.toLowerCase(), arena);
        return arena;
    }

    public void removeArena(String name) {
        if (name != null) {
            arenas.remove(name.toLowerCase());
        }
    }

    /** Trouve l'arene a laquelle participe un joueur, ou null. */
    public Arena getPlayerArena(UUID uuid) {
        for (Arena arena : arenas.values()) {
            if (arena.contains(uuid)) {
                return arena;
            }
        }
        return null;
    }

    /** Premiere arene disponible pour un join automatique. */
    public Arena findAvailableArena() {
        Arena best = null;
        for (Arena arena : arenas.values()) {
            if (arena.isComplete() && arena.canJoin()) {
                if (best == null || arena.getPlayerCount() > best.getPlayerCount()) {
                    best = arena;
                }
            }
        }
        return best;
    }

    public Location getGlobalLobby() {
        return globalLobby;
    }

    public void setGlobalLobby(Location location) {
        this.globalLobby = location;
    }

    // ----------------------------------------------------------------
    // Selection de positions
    // ----------------------------------------------------------------

    public void setPos1(Player player, Location location) {
        pos1.put(player.getUniqueId(), location);
    }

    public void setPos2(Player player, Location location) {
        pos2.put(player.getUniqueId(), location);
    }

    public Location getPos1(Player player) {
        return pos1.get(player.getUniqueId());
    }

    public Location getPos2(Player player) {
        return pos2.get(player.getUniqueId());
    }

    public boolean hasSelection(Player player) {
        Location a = getPos1(player);
        Location b = getPos2(player);
        return a != null && b != null && a.getWorld() != null
                && a.getWorld().equals(b.getWorld());
    }

    // ----------------------------------------------------------------
    // Persistance
    // ----------------------------------------------------------------

    public void load() {
        arenas.clear();
        globalLobby = null;

        file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) {
            plugin.getDataFolder().mkdirs();
            try {
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().warning("Impossible de creer arenas.yml: " + e.getMessage());
            }
        }
        config = YamlConfiguration.loadConfiguration(file);

        if (config.isConfigurationSection("global-lobby")) {
            globalLobby = readLocation(config.getConfigurationSection("global-lobby"));
        }

        ConfigurationSection arenasSection = config.getConfigurationSection("arenas");
        if (arenasSection != null) {
            for (String key : arenasSection.getKeys(false)) {
                ConfigurationSection sec = arenasSection.getConfigurationSection(key);
                if (sec == null) {
                    continue;
                }
                Arena arena = new Arena(plugin, key);
                arena.setMinPlayers(sec.getInt("min-players", plugin.getConfig().getInt("default-min-players", 2)));
                arena.setMaxPlayers(sec.getInt("max-players", plugin.getConfig().getInt("default-max-players", 12)));
                arena.setKillY(sec.getDouble("kill-y", plugin.getConfig().getDouble("default-kill-y", 0)));

                if (sec.isConfigurationSection("lobby-spawn")) {
                    arena.setLobbySpawn(readLocation(sec.getConfigurationSection("lobby-spawn")));
                }

                List<?> spawnList = sec.getList("game-spawns");
                if (spawnList != null) {
                    for (Object obj : spawnList) {
                        if (obj instanceof Map) {
                            Location loc = readLocationMap((Map<?, ?>) obj);
                            if (loc != null) {
                                arena.addGameSpawn(loc);
                            }
                        }
                    }
                }

                Location min = sec.isConfigurationSection("region.min")
                        ? readLocation(sec.getConfigurationSection("region.min")) : null;
                Location max = sec.isConfigurationSection("region.max")
                        ? readLocation(sec.getConfigurationSection("region.max")) : null;
                if (min != null && max != null) {
                    arena.setRegion(min, max);
                }

                arenas.put(key.toLowerCase(), arena);
            }
        }
        plugin.getLogger().info("Chargement de " + arenas.size() + " arene(s).");
    }

    public void save() {
        if (config == null) {
            config = new YamlConfiguration();
        }
        // Reset complet
        config.set("global-lobby", null);
        config.set("arenas", null);

        if (globalLobby != null) {
            writeLocation(config.createSection("global-lobby"), globalLobby);
        }

        for (Arena arena : arenas.values()) {
            String base = "arenas." + arena.getName();
            config.set(base + ".min-players", arena.getMinPlayers());
            config.set(base + ".max-players", arena.getMaxPlayers());
            config.set(base + ".kill-y", arena.getKillY());

            if (arena.getLobbySpawn() != null) {
                writeLocation(config.createSection(base + ".lobby-spawn"), arena.getLobbySpawn());
            }

            List<Map<String, Object>> spawns = new ArrayList<>();
            for (Location loc : arena.getGameSpawns()) {
                spawns.add(locationToMap(loc));
            }
            config.set(base + ".game-spawns", spawns);

            if (arena.getRegionMin() != null && arena.getRegionMax() != null) {
                writeLocation(config.createSection(base + ".region.min"), arena.getRegionMin());
                writeLocation(config.createSection(base + ".region.max"), arena.getRegionMax());
            }
        }

        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible de sauvegarder arenas.yml: " + e.getMessage());
        }
    }

    // ----------------------------------------------------------------
    // (De)serialisation des Location
    // ----------------------------------------------------------------

    private void writeLocation(ConfigurationSection section, Location loc) {
        section.set("world", loc.getWorld() != null ? loc.getWorld().getName() : null);
        section.set("x", loc.getX());
        section.set("y", loc.getY());
        section.set("z", loc.getZ());
        section.set("yaw", loc.getYaw());
        section.set("pitch", loc.getPitch());
    }

    private Location readLocation(ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        String worldName = section.getString("world");
        if (worldName == null) {
            return null;
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            plugin.getLogger().warning("Monde introuvable pour une location: " + worldName);
            return null;
        }
        double x = section.getDouble("x");
        double y = section.getDouble("y");
        double z = section.getDouble("z");
        float yaw = (float) section.getDouble("yaw");
        float pitch = (float) section.getDouble("pitch");
        return new Location(world, x, y, z, yaw, pitch);
    }

    private Map<String, Object> locationToMap(Location loc) {
        Map<String, Object> map = new HashMap<>();
        map.put("world", loc.getWorld() != null ? loc.getWorld().getName() : null);
        map.put("x", loc.getX());
        map.put("y", loc.getY());
        map.put("z", loc.getZ());
        map.put("yaw", (double) loc.getYaw());
        map.put("pitch", (double) loc.getPitch());
        return map;
    }

    private Location readLocationMap(Map<?, ?> map) {
        Object worldObj = map.get("world");
        if (worldObj == null) {
            return null;
        }
        World world = Bukkit.getWorld(String.valueOf(worldObj));
        if (world == null) {
            plugin.getLogger().warning("Monde introuvable pour un spawn: " + worldObj);
            return null;
        }
        double x = toDouble(map.get("x"));
        double y = toDouble(map.get("y"));
        double z = toDouble(map.get("z"));
        float yaw = (float) toDouble(map.get("yaw"));
        float pitch = (float) toDouble(map.get("pitch"));
        return new Location(world, x, y, z, yaw, pitch);
    }

    private double toDouble(Object obj) {
        if (obj instanceof Number) {
            return ((Number) obj).doubleValue();
        }
        return 0.0;
    }
}

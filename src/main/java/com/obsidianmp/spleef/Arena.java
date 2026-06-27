package com.obsidianmp.spleef;

import com.obsidianmp.spleef.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Represente une arene Spleef ainsi que la logique de partie associee.
 */
public class Arena {

    private final SpleefPlugin plugin;
    private final String name;

    // Configuration persistee
    private Location lobbySpawn;                 // lobby d'attente de l'arene
    private final List<Location> gameSpawns = new ArrayList<>();
    private Location regionMin;                   // coin min de la region de sol
    private Location regionMax;                   // coin max de la region de sol
    private int minPlayers;
    private int maxPlayers;
    private double killY;

    // Etat runtime
    private GameState state = GameState.WAITING;
    private final Set<UUID> players = new HashSet<>();        // joueurs en vie
    private final Set<UUID> spectators = new HashSet<>();     // joueurs elimines
    private final Map<UUID, GameMode> previousGameModes = new HashMap<>();
    private final Map<UUID, Location> previousLocations = new HashMap<>();
    private final Map<UUID, ItemStack[]> previousInventories = new HashMap<>();

    private final Map<Location, BlockData> snapshot = new LinkedHashMap<>();
    private BukkitTask countdownTask;
    private BossBar bossBar;

    public Arena(SpleefPlugin plugin, String name) {
        this.plugin = plugin;
        this.name = name;
        this.minPlayers = plugin.getConfig().getInt("default-min-players", 2);
        this.maxPlayers = plugin.getConfig().getInt("default-max-players", 12);
        this.killY = plugin.getConfig().getDouble("default-kill-y", 0);
    }

    // ----------------------------------------------------------------
    // Accesseurs de configuration
    // ----------------------------------------------------------------

    public String getName() {
        return name;
    }

    public Location getLobbySpawn() {
        return lobbySpawn;
    }

    public void setLobbySpawn(Location lobbySpawn) {
        this.lobbySpawn = lobbySpawn;
    }

    public List<Location> getGameSpawns() {
        return gameSpawns;
    }

    public void addGameSpawn(Location location) {
        this.gameSpawns.add(location);
    }

    public void clearGameSpawns() {
        this.gameSpawns.clear();
    }

    public Location getRegionMin() {
        return regionMin;
    }

    public Location getRegionMax() {
        return regionMax;
    }

    public void setRegion(Location a, Location b) {
        World world = a.getWorld();
        int minX = Math.min(a.getBlockX(), b.getBlockX());
        int minY = Math.min(a.getBlockY(), b.getBlockY());
        int minZ = Math.min(a.getBlockZ(), b.getBlockZ());
        int maxX = Math.max(a.getBlockX(), b.getBlockX());
        int maxY = Math.max(a.getBlockY(), b.getBlockY());
        int maxZ = Math.max(a.getBlockZ(), b.getBlockZ());
        this.regionMin = new Location(world, minX, minY, minZ);
        this.regionMax = new Location(world, maxX, maxY, maxZ);
    }

    public int countRegionBlocks() {
        if (regionMin == null || regionMax == null) {
            return 0;
        }
        int dx = regionMax.getBlockX() - regionMin.getBlockX() + 1;
        int dy = regionMax.getBlockY() - regionMin.getBlockY() + 1;
        int dz = regionMax.getBlockZ() - regionMin.getBlockZ() + 1;
        return dx * dy * dz;
    }

    public int getMinPlayers() {
        return minPlayers;
    }

    public void setMinPlayers(int minPlayers) {
        this.minPlayers = minPlayers;
    }

    public int getMaxPlayers() {
        return maxPlayers;
    }

    public void setMaxPlayers(int maxPlayers) {
        this.maxPlayers = maxPlayers;
    }

    public double getKillY() {
        return killY;
    }

    public void setKillY(double killY) {
        this.killY = killY;
    }

    public GameState getState() {
        return state;
    }

    public Set<UUID> getPlayers() {
        return players;
    }

    public Set<UUID> getSpectators() {
        return spectators;
    }

    public int getPlayerCount() {
        return players.size() + spectators.size();
    }

    /** L'arene est-elle entierement configuree et donc jouable ? */
    public boolean isComplete() {
        return lobbySpawn != null
                && !gameSpawns.isEmpty()
                && regionMin != null
                && regionMax != null;
    }

    /** Un joueur (en vie ou spectateur) participe-t-il a cette arene ? */
    public boolean contains(UUID uuid) {
        return players.contains(uuid) || spectators.contains(uuid);
    }

    /** Verifie qu'un bloc appartient a la region de sol de l'arene. */
    public boolean isInRegion(Block block) {
        if (regionMin == null || regionMax == null) {
            return false;
        }
        if (block.getWorld() == null || regionMin.getWorld() == null) {
            return false;
        }
        if (!block.getWorld().equals(regionMin.getWorld())) {
            return false;
        }
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        return x >= regionMin.getBlockX() && x <= regionMax.getBlockX()
                && y >= regionMin.getBlockY() && y <= regionMax.getBlockY()
                && z >= regionMin.getBlockZ() && z <= regionMax.getBlockZ();
    }

    // ----------------------------------------------------------------
    // Gestion des joueurs
    // ----------------------------------------------------------------

    public boolean canJoin() {
        return (state == GameState.WAITING || state == GameState.COUNTDOWN)
                && getPlayerCount() < maxPlayers;
    }

    public void addPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        players.add(uuid);
        previousGameModes.put(uuid, player.getGameMode());
        previousLocations.put(uuid, player.getLocation().clone());
        previousInventories.put(uuid, player.getInventory().getContents());

        player.getInventory().clear();
        player.setGameMode(GameMode.ADVENTURE);
        player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
        player.setFoodLevel(20);
        teleport(player, lobbySpawn);

        broadcast("player-joined", Messages.of(
                "player", player.getName(),
                "players", String.valueOf(getPlayerCount()),
                "max", String.valueOf(maxPlayers)));

        tryStartCountdown();
    }

    /**
     * Retire un joueur de l'arene (volontaire ou deconnexion).
     */
    public void removePlayer(Player player, boolean restore) {
        UUID uuid = player.getUniqueId();
        boolean wasAlive = players.contains(uuid);
        players.remove(uuid);
        spectators.remove(uuid);

        if (bossBar != null) {
            bossBar.removePlayer(player);
        }

        if (restore && player.isOnline()) {
            restorePlayer(player);
        }
        previousGameModes.remove(uuid);
        previousLocations.remove(uuid);
        previousInventories.remove(uuid);

        if (state == GameState.WAITING || state == GameState.COUNTDOWN) {
            broadcast("player-left", Messages.of(
                    "player", player.getName(),
                    "players", String.valueOf(getPlayerCount()),
                    "max", String.valueOf(maxPlayers)));
            // Annulation du compte a rebours si plus assez de joueurs
            if (state == GameState.COUNTDOWN && getPlayerCount() < minPlayers) {
                cancelCountdown();
            }
        } else if (state == GameState.PLAYING && wasAlive) {
            // Un joueur en vie quitte la partie: verifier la condition de victoire
            checkWin();
        }
    }

    private void restorePlayer(Player player) {
        UUID uuid = player.getUniqueId();
        player.setGameMode(previousGameModes.getOrDefault(uuid, GameMode.SURVIVAL));
        player.getInventory().clear();
        ItemStack[] inv = previousInventories.get(uuid);
        if (inv != null) {
            player.getInventory().setContents(inv);
        }
        Location lobby = plugin.getArenaManager().getGlobalLobby();
        if (lobby != null) {
            teleport(player, lobby);
        } else if (lobbySpawn != null) {
            teleport(player, lobbySpawn);
        } else {
            Location prev = previousLocations.get(uuid);
            if (prev != null) {
                teleport(player, prev);
            }
        }
    }

    // ----------------------------------------------------------------
    // Compte a rebours
    // ----------------------------------------------------------------

    private void tryStartCountdown() {
        if (state != GameState.WAITING) {
            return;
        }
        if (getPlayerCount() >= minPlayers) {
            startCountdown();
        }
    }

    public void startCountdown() {
        if (state != GameState.WAITING) {
            return;
        }
        state = GameState.COUNTDOWN;
        final int duration = Math.max(1, plugin.getConfig().getInt("countdown-duration", 10));
        createBossBar();

        countdownTask = new BukkitRunnable() {
            int remaining = duration;

            @Override
            public void run() {
                if (getPlayerCount() < minPlayers) {
                    cancelCountdown();
                    return;
                }
                if (remaining <= 0) {
                    cancel();
                    startGame();
                    return;
                }
                String title = Messages.color("&aDemarrage dans &e" + remaining + "&as");
                if (bossBar != null) {
                    bossBar.setTitle(title);
                    bossBar.setProgress(Math.max(0.0, Math.min(1.0, (double) remaining / duration)));
                }
                if (remaining <= 5 || remaining % 5 == 0) {
                    for (Player p : onlinePlayers()) {
                        p.sendTitle(Messages.color("&e" + remaining), "", 0, 25, 5);
                    }
                    broadcast("countdown-started", Messages.of("seconds", String.valueOf(remaining)));
                }
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    public void cancelCountdown() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (state == GameState.COUNTDOWN) {
            state = GameState.WAITING;
            broadcast("countdown-cancelled", null);
        }
        removeBossBar();
    }

    // ----------------------------------------------------------------
    // Deroulement de la partie
    // ----------------------------------------------------------------

    public void startGame() {
        if (state != GameState.COUNTDOWN && state != GameState.WAITING) {
            return;
        }
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (!isComplete() || players.isEmpty()) {
            state = GameState.WAITING;
            removeBossBar();
            return;
        }

        state = GameState.PLAYING;
        takeSnapshot();
        removeBossBar();

        boolean giveShovel = plugin.getConfig().getBoolean("give-shovel", true);
        List<UUID> alive = new ArrayList<>(players);
        int index = 0;
        for (UUID uuid : alive) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) {
                continue;
            }
            Location spawn = gameSpawns.get(index % gameSpawns.size());
            index++;
            teleport(p, spawn);
            p.setGameMode(GameMode.SURVIVAL);
            p.getInventory().clear();
            p.setHealth(p.getMaxHealth());
            p.setFoodLevel(20);
            p.setFallDistance(0f);
            if (giveShovel) {
                p.getInventory().addItem(createShovel());
            }
            p.sendTitle(Messages.color("&aGO!"), "", 0, 30, 10);
        }
        broadcast("game-starting", null);
    }

    /** Elimine un joueur et le passe en spectateur. */
    public void eliminate(Player player) {
        UUID uuid = player.getUniqueId();
        if (!players.contains(uuid)) {
            return;
        }
        players.remove(uuid);
        spectators.add(uuid);

        player.setGameMode(GameMode.SPECTATOR);
        player.getInventory().clear();
        player.setFallDistance(0f);
        if (lobbySpawn != null) {
            teleport(player, lobbySpawn);
        }

        plugin.getMessages().send(player, "you-eliminated");
        broadcast("player-eliminated", Messages.of(
                "player", player.getName(),
                "remaining", String.valueOf(players.size())));

        checkWin();
    }

    private void checkWin() {
        if (state != GameState.PLAYING) {
            return;
        }
        if (players.size() <= 1) {
            endGame();
        }
    }

    public void endGame() {
        if (state == GameState.ENDING || state == GameState.WAITING) {
            return;
        }
        state = GameState.ENDING;
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        removeBossBar();

        // Determination du gagnant
        Player winner = null;
        if (players.size() == 1) {
            winner = Bukkit.getPlayer(players.iterator().next());
        }

        if (winner != null) {
            broadcast("game-winner", Messages.of("player", winner.getName()));
            winner.sendTitle(Messages.color("&6Victoire!"), "", 0, 60, 20);
        } else {
            broadcast("game-no-winner", null);
        }

        // Restauration des joueurs
        Set<UUID> all = new HashSet<>();
        all.addAll(players);
        all.addAll(spectators);
        for (UUID uuid : all) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                restorePlayer(p);
            }
        }
        players.clear();
        spectators.clear();
        previousGameModes.clear();
        previousLocations.clear();
        previousInventories.clear();

        // Restauration de l'arene apres un court delai
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            restoreSnapshot();
            state = GameState.WAITING;
        }, 60L);
    }

    /** Arret force (commande admin / desactivation du plugin). */
    public void forceStop(boolean announce) {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        removeBossBar();

        Set<UUID> all = new HashSet<>();
        all.addAll(players);
        all.addAll(spectators);
        for (UUID uuid : all) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                restorePlayer(p);
                if (announce) {
                    plugin.getMessages().send(p, "game-stopped", Messages.of("arena", name));
                }
            }
        }
        players.clear();
        spectators.clear();
        previousGameModes.clear();
        previousLocations.clear();
        previousInventories.clear();

        if (state == GameState.PLAYING || state == GameState.ENDING) {
            restoreSnapshot();
        }
        state = GameState.WAITING;
    }

    // ----------------------------------------------------------------
    // Snapshot / restauration des blocs
    // ----------------------------------------------------------------

    private void takeSnapshot() {
        snapshot.clear();
        if (regionMin == null || regionMax == null) {
            return;
        }
        World world = regionMin.getWorld();
        if (world == null) {
            return;
        }
        for (int x = regionMin.getBlockX(); x <= regionMax.getBlockX(); x++) {
            for (int y = regionMin.getBlockY(); y <= regionMax.getBlockY(); y++) {
                for (int z = regionMin.getBlockZ(); z <= regionMax.getBlockZ(); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    snapshot.put(block.getLocation(), block.getBlockData().clone());
                }
            }
        }
    }

    private void restoreSnapshot() {
        for (Map.Entry<Location, BlockData> entry : snapshot.entrySet()) {
            Block block = entry.getKey().getBlock();
            block.setBlockData(entry.getValue(), false);
        }
        snapshot.clear();
    }

    // ----------------------------------------------------------------
    // Utilitaires
    // ----------------------------------------------------------------

    private ItemStack createShovel() {
        ItemStack shovel = new ItemStack(Material.DIAMOND_SHOVEL);
        ItemMeta meta = shovel.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(Messages.color("&bPelle de Spleef"));
            meta.addEnchant(Enchantment.DIG_SPEED, 5, true);
            meta.setUnbreakable(true);
            shovel.setItemMeta(meta);
        }
        return shovel;
    }

    private void createBossBar() {
        if (bossBar == null) {
            bossBar = Bukkit.createBossBar(Messages.color("&aSpleef"), BarColor.GREEN, BarStyle.SOLID);
        }
        bossBar.removeAll();
        for (Player p : onlinePlayers()) {
            bossBar.addPlayer(p);
        }
        bossBar.setVisible(true);
    }

    private void removeBossBar() {
        if (bossBar != null) {
            bossBar.removeAll();
            bossBar.setVisible(false);
        }
    }

    public void broadcast(String key, Map<String, String> placeholders) {
        for (Player p : onlinePlayers()) {
            plugin.getMessages().send(p, key, placeholders);
        }
    }

    /** Liste les joueurs en ligne (en vie + spectateurs). */
    public List<Player> onlinePlayers() {
        List<Player> result = new ArrayList<>();
        Set<UUID> all = new HashSet<>();
        all.addAll(players);
        all.addAll(spectators);
        for (UUID uuid : all) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                result.add(p);
            }
        }
        return result;
    }

    private void teleport(Player player, Location location) {
        if (location != null && location.getWorld() != null) {
            player.teleport(location);
        }
    }
}

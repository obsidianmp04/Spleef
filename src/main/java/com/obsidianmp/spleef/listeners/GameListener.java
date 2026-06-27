package com.obsidianmp.spleef.listeners;

import com.obsidianmp.spleef.Arena;
import com.obsidianmp.spleef.GameState;
import com.obsidianmp.spleef.SpleefPlugin;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

/**
 * Ecoute les evenements de jeu (casse de blocs, chute, deconnexion, etc.).
 */
public class GameListener implements Listener {

    private final SpleefPlugin plugin;

    public GameListener(SpleefPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Arena arena = plugin.getArenaManager().getPlayerArena(player.getUniqueId());
        if (arena == null) {
            return;
        }
        // Seuls les joueurs en vie pendant la partie peuvent casser
        if (arena.getState() != GameState.PLAYING || !arena.getPlayers().contains(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        Block block = event.getBlock();
        if (!arena.isInRegion(block)) {
            event.setCancelled(true);
            return;
        }
        // Le bloc disparait sans drop et ne se regenere pas
        event.setDropItems(false);
        event.setExpToDrop(0);
        event.setCancelled(true);
        block.setType(Material.AIR, false);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Arena arena = plugin.getArenaManager().getPlayerArena(player.getUniqueId());
        if (arena != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        Arena arena = plugin.getArenaManager().getPlayerArena(event.getPlayer().getUniqueId());
        if (arena != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onFoodChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Arena arena = plugin.getArenaManager().getPlayerArena(player.getUniqueId());
        if (arena != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Arena arena = plugin.getArenaManager().getPlayerArena(player.getUniqueId());
        if (arena == null) {
            return;
        }
        // On gere l'elimination via la hauteur Y / vide, pas via les degats
        switch (event.getCause()) {
            case FALL:
            case FIRE:
            case FIRE_TICK:
            case LAVA:
            case CONTACT:
            case DROWNING:
            case SUFFOCATION:
                event.setCancelled(true);
                break;
            case VOID:
                // Le vide elimine immediatement
                event.setCancelled(true);
                if (arena.getState() == GameState.PLAYING
                        && arena.getPlayers().contains(player.getUniqueId())) {
                    arena.eliminate(player);
                }
                break;
            default:
                event.setCancelled(true);
                break;
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        // Optimisation: ne reagir que si le joueur change de bloc Y
        if (event.getTo() == null || event.getFrom().getBlockY() == event.getTo().getBlockY()) {
            return;
        }
        Player player = event.getPlayer();
        Arena arena = plugin.getArenaManager().getPlayerArena(player.getUniqueId());
        if (arena == null || arena.getState() != GameState.PLAYING) {
            return;
        }
        if (!arena.getPlayers().contains(player.getUniqueId())) {
            return;
        }
        Location to = event.getTo();
        Material below = to.clone().subtract(0, 1, 0).getBlock().getType();
        boolean inLiquid = to.getBlock().getType() == Material.WATER
                || to.getBlock().getType() == Material.LAVA;
        boolean onKillBlock = below == Material.LAVA || below == Material.WATER;

        if (to.getY() <= arena.getKillY() || inLiquid || onKillBlock) {
            arena.eliminate(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Arena arena = plugin.getArenaManager().getPlayerArena(uuid);
        if (arena != null) {
            // Restauration partielle: le joueur etant deconnecte, on remet juste l'inventaire/mode
            // au cas ou il revient (sera de toute facon hors de l'arene).
            player.setGameMode(GameMode.SURVIVAL);
            arena.removePlayer(player, false);
        }
    }
}

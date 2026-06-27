package com.obsidianmp.spleef.commands;

import com.obsidianmp.spleef.Arena;
import com.obsidianmp.spleef.ArenaManager;
import com.obsidianmp.spleef.GameState;
import com.obsidianmp.spleef.SpleefPlugin;
import com.obsidianmp.spleef.util.Messages;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Gere toutes les sous-commandes de /spleef.
 */
public class SpleefCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = Arrays.asList(
            "join", "leave", "list", "create", "setlobby", "addspawn",
            "setregion", "setlobbyspawn", "pos1", "pos2", "start", "stop", "reload");

    private static final List<String> ADMIN_SUBS = Arrays.asList(
            "create", "setlobby", "addspawn", "setregion", "setlobbyspawn",
            "pos1", "pos2", "start", "stop", "reload");

    private final SpleefPlugin plugin;
    private final Messages messages;

    public SpleefCommand(SpleefPlugin plugin) {
        this.plugin = plugin;
        this.messages = plugin.getMessages();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        // Verification de permission pour les commandes admin
        if (ADMIN_SUBS.contains(sub) && !sender.hasPermission("spleef.admin")) {
            messages.send(sender, "no-permission");
            return true;
        }
        if (!ADMIN_SUBS.contains(sub) && !sender.hasPermission("spleef.play")) {
            messages.send(sender, "no-permission");
            return true;
        }

        switch (sub) {
            case "join":
                handleJoin(sender, args);
                break;
            case "leave":
                handleLeave(sender);
                break;
            case "list":
                handleList(sender);
                break;
            case "create":
                handleCreate(sender, args);
                break;
            case "setlobby":
                handleSetGlobalLobby(sender, args);
                break;
            case "setlobbyspawn":
                handleSetLobbySpawn(sender, args);
                break;
            case "addspawn":
                handleAddSpawn(sender, args);
                break;
            case "pos1":
                handlePos(sender, 1);
                break;
            case "pos2":
                handlePos(sender, 2);
                break;
            case "setregion":
                handleSetRegion(sender, args);
                break;
            case "start":
                handleStart(sender, args);
                break;
            case "stop":
                handleStop(sender, args);
                break;
            case "reload":
                handleReload(sender);
                break;
            default:
                sendUsage(sender);
                break;
        }
        return true;
    }

    // ----------------------------------------------------------------
    // Sous-commandes joueur
    // ----------------------------------------------------------------

    private void handleJoin(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        ArenaManager manager = plugin.getArenaManager();
        if (manager.getPlayerArena(player.getUniqueId()) != null) {
            messages.send(player, "join-already");
            return;
        }

        Arena arena;
        if (args.length >= 2) {
            arena = manager.getArena(args[1]);
            if (arena == null) {
                messages.send(player, "arena-not-found", Messages.of("arena", args[1]));
                return;
            }
        } else {
            arena = manager.findAvailableArena();
            if (arena == null) {
                messages.send(player, "arena-list-empty");
                return;
            }
        }

        if (!arena.isComplete()) {
            messages.send(player, "arena-incomplete", Messages.of("arena", arena.getName()));
            return;
        }
        if (arena.getState() == GameState.PLAYING || arena.getState() == GameState.ENDING) {
            messages.send(player, "join-in-progress");
            return;
        }
        if (arena.getPlayerCount() >= arena.getMaxPlayers()) {
            messages.send(player, "join-full");
            return;
        }

        arena.addPlayer(player);
        messages.send(player, "join-success", Messages.of(
                "arena", arena.getName(),
                "players", String.valueOf(arena.getPlayerCount()),
                "max", String.valueOf(arena.getMaxPlayers())));
    }

    private void handleLeave(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        Arena arena = plugin.getArenaManager().getPlayerArena(player.getUniqueId());
        if (arena == null) {
            messages.send(player, "leave-not-in-game");
            return;
        }
        arena.removePlayer(player, true);
        messages.send(player, "leave-success");
    }

    private void handleList(CommandSender sender) {
        ArenaManager manager = plugin.getArenaManager();
        if (manager.getArenas().isEmpty()) {
            messages.send(sender, "arena-list-empty");
            return;
        }
        messages.send(sender, "arena-list-header");
        for (Arena arena : manager.getArenas()) {
            sender.sendMessage(messages.raw("arena-list-entry", Messages.of(
                    "arena", arena.getName(),
                    "state", arena.getState().name(),
                    "players", String.valueOf(arena.getPlayerCount()),
                    "max", String.valueOf(arena.getMaxPlayers()))));
        }
    }

    // ----------------------------------------------------------------
    // Sous-commandes admin
    // ----------------------------------------------------------------

    private void handleCreate(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getPrefix() + Messages.color("&7Usage: /spleef create <nom>"));
            return;
        }
        String name = args[1];
        ArenaManager manager = plugin.getArenaManager();
        if (manager.exists(name)) {
            messages.send(sender, "arena-already-exists", Messages.of("arena", name));
            return;
        }
        manager.createArena(name);
        manager.save();
        messages.send(sender, "arena-created", Messages.of("arena", name));
    }

    private void handleSetGlobalLobby(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        // /spleef setlobby [nom] : sans nom = lobby global ; avec nom = lobby d'attente de l'arene
        if (args.length >= 2) {
            Arena arena = plugin.getArenaManager().getArena(args[1]);
            if (arena == null) {
                messages.send(sender, "arena-not-found", Messages.of("arena", args[1]));
                return;
            }
            arena.setLobbySpawn(player.getLocation());
            plugin.getArenaManager().save();
            messages.send(sender, "lobby-spawn-set", Messages.of("arena", arena.getName()));
        } else {
            plugin.getArenaManager().setGlobalLobby(player.getLocation());
            plugin.getArenaManager().save();
            sender.sendMessage(messages.getPrefix() + Messages.color("&aLobby global defini."));
        }
    }

    private void handleSetLobbySpawn(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        Arena arena = requireArena(sender, args, "/spleef setlobbyspawn <nom>");
        if (arena == null) {
            return;
        }
        arena.setLobbySpawn(player.getLocation());
        plugin.getArenaManager().save();
        messages.send(sender, "lobby-spawn-set", Messages.of("arena", arena.getName()));
    }

    private void handleAddSpawn(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        Arena arena = requireArena(sender, args, "/spleef addspawn <nom>");
        if (arena == null) {
            return;
        }
        arena.addGameSpawn(player.getLocation());
        plugin.getArenaManager().save();
        messages.send(sender, "spawn-added", Messages.of(
                "arena", arena.getName(),
                "count", String.valueOf(arena.getGameSpawns().size())));
    }

    private void handlePos(CommandSender sender, int index) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        Location loc = player.getLocation().getBlock().getLocation();
        if (index == 1) {
            plugin.getArenaManager().setPos1(player, loc);
            messages.send(sender, "pos1-set", Messages.of(
                    "x", String.valueOf(loc.getBlockX()),
                    "y", String.valueOf(loc.getBlockY()),
                    "z", String.valueOf(loc.getBlockZ())));
        } else {
            plugin.getArenaManager().setPos2(player, loc);
            messages.send(sender, "pos2-set", Messages.of(
                    "x", String.valueOf(loc.getBlockX()),
                    "y", String.valueOf(loc.getBlockY()),
                    "z", String.valueOf(loc.getBlockZ())));
        }
    }

    private void handleSetRegion(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }
        Arena arena = requireArena(sender, args, "/spleef setregion <nom>");
        if (arena == null) {
            return;
        }
        ArenaManager manager = plugin.getArenaManager();
        if (!manager.hasSelection(player)) {
            messages.send(sender, "region-need-selection");
            return;
        }
        arena.setRegion(manager.getPos1(player), manager.getPos2(player));
        manager.save();
        messages.send(sender, "region-set", Messages.of(
                "arena", arena.getName(),
                "count", String.valueOf(arena.countRegionBlocks())));
    }

    private void handleStart(CommandSender sender, String[] args) {
        Arena arena = requireArena(sender, args, "/spleef start <nom>");
        if (arena == null) {
            return;
        }
        if (!arena.isComplete()) {
            messages.send(sender, "arena-incomplete", Messages.of("arena", arena.getName()));
            return;
        }
        if (arena.getPlayers().isEmpty()) {
            messages.send(sender, "not-enough-players", Messages.of("min", String.valueOf(arena.getMinPlayers())));
            return;
        }
        arena.startGame();
        messages.send(sender, "game-force-start", Messages.of("arena", arena.getName()));
    }

    private void handleStop(CommandSender sender, String[] args) {
        Arena arena = requireArena(sender, args, "/spleef stop <nom>");
        if (arena == null) {
            return;
        }
        arena.forceStop(true);
        messages.send(sender, "game-stopped", Messages.of("arena", arena.getName()));
    }

    private void handleReload(CommandSender sender) {
        plugin.reloadAll();
        messages.send(sender, "config-reloaded");
    }

    // ----------------------------------------------------------------
    // Utilitaires
    // ----------------------------------------------------------------

    private Player requirePlayer(CommandSender sender) {
        if (!(sender instanceof Player)) {
            messages.send(sender, "player-only");
            return null;
        }
        return (Player) sender;
    }

    private Arena requireArena(CommandSender sender, String[] args, String usage) {
        if (args.length < 2) {
            sender.sendMessage(messages.getPrefix() + Messages.color("&7Usage: " + usage));
            return null;
        }
        Arena arena = plugin.getArenaManager().getArena(args[1]);
        if (arena == null) {
            messages.send(sender, "arena-not-found", Messages.of("arena", args[1]));
            return null;
        }
        return arena;
    }

    private void sendUsage(CommandSender sender) {
        messages.send(sender, "usage-header");
        sender.sendMessage(Messages.color("&7/spleef join [arene] &8- &frejoindre une partie"));
        sender.sendMessage(Messages.color("&7/spleef leave &8- &fquitter la partie"));
        sender.sendMessage(Messages.color("&7/spleef list &8- &flister les arenes"));
        if (sender.hasPermission("spleef.admin")) {
            sender.sendMessage(Messages.color("&7/spleef create <nom> &8- &fcreer une arene"));
            sender.sendMessage(Messages.color("&7/spleef setlobby [nom] &8- &flobby global / d'arene"));
            sender.sendMessage(Messages.color("&7/spleef setlobbyspawn <nom> &8- &flobby d'attente"));
            sender.sendMessage(Messages.color("&7/spleef addspawn <nom> &8- &fajouter un spawn de jeu"));
            sender.sendMessage(Messages.color("&7/spleef pos1 / pos2 &8- &fselection de region"));
            sender.sendMessage(Messages.color("&7/spleef setregion <nom> &8- &fdefinir la region de sol"));
            sender.sendMessage(Messages.color("&7/spleef start <nom> &8- &fforcer le demarrage"));
            sender.sendMessage(Messages.color("&7/spleef stop <nom> &8- &farreter la partie"));
            sender.sendMessage(Messages.color("&7/spleef reload &8- &frecharger la config"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String partial = args[0].toLowerCase();
            return SUBS.stream()
                    .filter(s -> s.startsWith(partial))
                    .filter(s -> ADMIN_SUBS.contains(s) ? sender.hasPermission("spleef.admin")
                            : sender.hasPermission("spleef.play"))
                    .collect(Collectors.toList());
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            List<String> needArena = Arrays.asList(
                    "join", "setlobby", "setlobbyspawn", "addspawn", "setregion", "start", "stop");
            if (needArena.contains(sub)) {
                String partial = args[1].toLowerCase();
                List<String> names = new ArrayList<>();
                for (Arena arena : plugin.getArenaManager().getArenas()) {
                    if (arena.getName().toLowerCase().startsWith(partial)) {
                        names.add(arena.getName());
                    }
                }
                return names;
            }
        }
        return new ArrayList<>();
    }
}

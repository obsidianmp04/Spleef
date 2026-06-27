package com.obsidianmp.spleef;

import com.obsidianmp.spleef.commands.SpleefCommand;
import com.obsidianmp.spleef.listeners.GameListener;
import com.obsidianmp.spleef.util.Messages;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Point d'entree du plugin Spleef.
 * Auteur: obsidianmp
 */
public class SpleefPlugin extends JavaPlugin {

    private ArenaManager arenaManager;
    private Messages messages;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.messages = new Messages(this);
        this.arenaManager = new ArenaManager(this);
        this.arenaManager.load();

        SpleefCommand command = new SpleefCommand(this);
        PluginCommand pluginCommand = getCommand("spleef");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        } else {
            getLogger().severe("Commande /spleef introuvable dans plugin.yml !");
        }

        getServer().getPluginManager().registerEvents(new GameListener(this), this);

        getLogger().info("Spleef active.");
    }

    @Override
    public void onDisable() {
        if (arenaManager != null) {
            // Arret propre de toutes les parties en cours et restauration des arenes
            for (Arena arena : arenaManager.getArenas()) {
                arena.forceStop(false);
            }
            arenaManager.save();
        }
        getLogger().info("Spleef desactive.");
    }

    /** Recharge config.yml + arenas.yml. */
    public void reloadAll() {
        // Arret des parties pour eviter les etats incoherents
        for (Arena arena : arenaManager.getArenas()) {
            arena.forceStop(true);
        }
        arenaManager.save();
        reloadConfig();
        messages.reload();
        arenaManager.load();
    }

    public ArenaManager getArenaManager() {
        return arenaManager;
    }

    public Messages getMessages() {
        return messages;
    }
}

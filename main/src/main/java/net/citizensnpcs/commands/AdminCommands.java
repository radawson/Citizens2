package net.citizensnpcs.commands;

import java.util.Map;
import java.util.WeakHashMap;

import org.bukkit.command.CommandSender;

import net.citizensnpcs.Citizens;
import net.citizensnpcs.Settings.Setting;
import net.citizensnpcs.storage.SqlStorage;
import net.citizensnpcs.api.command.Command;
import net.citizensnpcs.api.command.CommandContext;
import net.citizensnpcs.api.command.Requirements;
import net.citizensnpcs.api.command.exception.CommandException;
import net.citizensnpcs.api.exception.NPCLoadException;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.util.Messaging;
import net.citizensnpcs.util.Messages;
import net.citizensnpcs.util.StringHelper;

@Requirements
public class AdminCommands {
    private final Citizens plugin;
    private final Map<CommandSender, Long> reloadTimeouts = new WeakHashMap<>();

    public AdminCommands(Citizens plugin) {
        this.plugin = plugin;
    }

    @Command(aliases = { "citizens" }, desc = "", max = 0, permission = "citizens.admin")
    public void citizens(CommandContext args, CommandSender sender, NPC npc) throws CommandException {
        Messaging.send(sender, StringHelper.wrapHeader("<green>Citizens v" + plugin.getDescription().getVersion()));
        Messaging.send(sender, "     <yellow>-- <green>Author: fullwall");
        Messaging.send(sender, "     <yellow>-- <green><click:open_url:" + plugin.getDescription().getWebsite()
                + "><hover:show_text:Citizens website including wiki><u>Website</hover></click> <click:open_url:https://discord.gg/Q6pZGSR><hover:show_text:Citizens Support Discord><u>Support</hover></click>");

    }

    @Command(
            aliases = { "citizens" },
            usage = "reload",
            desc = "",
            modifiers = { "reload", "load" },
            min = 1,
            max = 1,
            permission = "citizens.admin")
    public void reload(CommandContext args, CommandSender sender, NPC npc) throws CommandException {
        if (Setting.WARN_ON_RELOAD.asBoolean()) {
            Long timeout = reloadTimeouts.get(sender);
            if (timeout == null || System.currentTimeMillis() > timeout) {
                Messaging.sendErrorTr(sender, Messages.CITIZENS_RELOAD_WARNING);
                reloadTimeouts.put(sender, System.currentTimeMillis() + 5000);
                return;
            }
        }
        Messaging.sendTr(sender, Messages.CITIZENS_RELOADING);
        try {
            plugin.reload();
            Messaging.sendTr(sender, Messages.CITIZENS_RELOADED);
        } catch (NPCLoadException ex) {
            ex.printStackTrace();
            throw new CommandException(Messages.CITIZENS_RELOAD_ERROR);
        }
    }

    @Command(
            aliases = { "citizens" },
            usage = "save",
            desc = "",
            modifiers = { "save" },
            min = 1,
            max = 1,
            permission = "citizens.admin")
    public void save(CommandContext args, CommandSender sender, NPC npc) {
        Messaging.sendTr(sender, Messages.CITIZENS_SAVING);
        plugin.storeNPCsNow();
        Messaging.sendTr(sender, Messages.CITIZENS_SAVED);
    }

    @Command(
            aliases = { "citizens" },
            usage = "storage migrate",
            desc = "",
            modifiers = { "storage" },
            min = 1,
            permission = "citizens.admin")
    public void storage(CommandContext args, CommandSender sender, NPC npc) {
        if (args.argsLength() < 2 || !args.getString(1).equalsIgnoreCase("migrate")) {
            Messaging.send(sender, "Usage: /citizens storage migrate");
            return;
        }
        if (plugin.getSqlStorage() == null) {
            Messaging.send(sender, "SQL storage is not enabled.");
            return;
        }
        boolean force = args.hasFlag('f');
        SqlStorage.MigrationResult result;
        try {
            result = plugin.getSqlStorage().migrateFromYaml(force);
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            Messaging.send(sender, "Migration failed: " + ex.getMessage());
            return;
        }
        if (!result.imported) {
            Messaging.send(sender, "Migration skipped: " + result.message);
            return;
        }
        try {
            plugin.reload();
        } catch (NPCLoadException ex) {
            ex.printStackTrace();
            Messaging.send(sender, "Migrated " + result.npcs + " NPCs, but Citizens could not reload the imported data.");
            return;
        }
        Messaging.send(sender, "Migrated " + result.npcs + " NPCs, " + result.traits + " traits, and " + result.locations
                + " locations from saves.yml. The original file was kept.");
    }
}
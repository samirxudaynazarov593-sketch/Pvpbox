package uz.supercraft.events;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class SuperCraftEvents extends JavaPlugin implements Listener {

    private final Map<String, EventData> events = new HashMap<>();
    private final Map<UUID, String> editing = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadEvents();

        Bukkit.getPluginManager().registerEvents(this, this);

        getCommand("pvpbox").setExecutor(new EventCommand("pvpbox"));
        getCommand("mayoq").setExecutor(new EventCommand("mayoq"));

        Bukkit.getScheduler().runTaskTimer(
            this, this::scan, 20L, 20L
        );

        if (Bukkit.getPluginManager()
                .getPlugin("PlaceholderAPI") != null) {
            new EventExpansion("pvpbox").register();
            new EventExpansion("mayoq").register();
        }

        getLogger().info("SuperCraftEvents enabled!");
    }

    private void loadEvents() {
        for (String id : List.of("pvpbox", "mayoq")) {
            EventData d = new EventData(id);

            String path = "events." + id + ".";

            d.required = getConfig().getInt(
                path + "required-players",
                id.equals("pvpbox") ? 15 : 5
            );

            d.radius = getConfig().getDouble(
                path + "radius", 20
            );

            d.center = readLocation(
                getConfig().getString(path + "center")
            );

            d.chest = readLocation(
                getConfig().getString(path + "chest")
            );

            d.cooldown = getConfig().getLong(
                path + "cooldown-until"
            );

            d.duration = getConfig().getInt(
                path + "duration-seconds", 600
            );

            d.kills = getConfig().getInt(
                path + "kills", 0
            );

            ConfigurationSection loot =
                getConfig().getConfigurationSection("loot." + id);

            if (loot != null) {
                for (String key : loot.getKeys(false)) {
                    try {
                        int slot = Integer.parseInt(key);
                        if (slot >= 0 && slot < 54)
                            d.loot[slot] = loot.getItemStack(key);
                    } catch (NumberFormatException ignored) {}
                }
            }

            events.put(id, d);
        }
    }

    private Location readLocation(String value) {
        if (value == null || value.isEmpty()) return null;

        String[] a = value.split(",");
        if (a.length != 4) return null;

        World world = Bukkit.getWorld(a[0]);
        if (world == null) return null;

        try {
            return new Location(
                world,
                Double.parseDouble(a[1]),
                Double.parseDouble(a[2]),
                Double.parseDouble(a[3])
            );
        } catch (Exception e) {
            return null;
        }
    }

    private String saveLocation(Location l) {
        if (l == null) return "";
        return l.getWorld().getName() + ","
            + l.getBlockX() + ","
            + l.getBlockY() + ","
            + l.getBlockZ();
    }

    private void saveAll() {
        for (EventData d : events.values()) {
            String p = "events." + d.id + ".";

            getConfig().set(p + "center", saveLocation(d.center));
            getConfig().set(p + "chest", saveLocation(d.chest));
            getConfig().set(p + "cooldown-until", d.cooldown);
            getConfig().set(p + "kills", d.kills);

            getConfig().set("loot." + d.id, null);

            for (int i = 0; i < 54; i++) {
                if (d.loot[i] != null)
                    getConfig().set(
                        "loot." + d.id + "." + i,
                        d.loot[i]
                    );
            }
        }

        saveConfig();
    }

    private int countPlayers(EventData d) {
        if (d.center == null) return 0;

        int count = 0;

        for (Player p : d.center.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(d.center)
                    <= d.radius * d.radius) {
                count++;
            }
        }

        return count;
    }

    private void scan() {
        long now = System.currentTimeMillis();

        for (EventData d : events.values()) {
            if (d.center == null || d.running) continue;

            if (d.countdown == 0
                    && countPlayers(d) >= d.required
                    && now >= d.cooldown) {

                d.countdown = now + 60000;

                broadcast(d, "&eEvent 60 soniyadan keyin boshlanadi!");
            }

            if (d.countdown > 0 && now >= d.countdown) {
                startEvent(d);
            }
        }
    }

    private void startEvent(EventData d) {
        if (d.chest == null) {
            broadcast(d, "&cLoot konteyneri belgilanmagan!");
            d.countdown = 0;
            return;
        }

        Block block = d.chest.getBlock();

        if (!(block.getState() instanceof Container container)) {
            broadcast(d, "&cLoot konteyneri topilmadi!");
            d.countdown = 0;
            return;
        }

        Inventory inv = container.getInventory();
        inv.clear();

        for (int i = 0; i < 54; i++) {
            if (d.loot[i] != null && i < inv.getSize())
                inv.setItem(i, d.loot[i].clone());
        }

        d.running = true;
        d.countdown = 0;
        d.kills = 0;

        d.cooldown = System.currentTimeMillis()
            + 48L * 60 * 60 * 1000;

        broadcast(d, "&aEVENT BOSHLANDI!");

        d.task = Bukkit.getScheduler().runTaskLater(
            this,
            () -> finishEvent(d),
            d.duration * 20L
        );

        saveAll();
    }

    private void finishEvent(EventData d) {
        if (!d.running) return;

        d.running = false;

        if (d.chest != null
                && d.chest.getBlock().getState()
                    instanceof Container c) {
            c.getInventory().clear();
        }

        broadcast(d, "&cEvent tugadi!");
        saveAll();
    }

    private void broadcast(EventData d, String message) {
        Bukkit.broadcastMessage(
            ChatColor.translateAlternateColorCodes(
                '&',
                "&8[&c" + d.id.toUpperCase() + "&8] " + message
            )
        );
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player killer = e.getEntity().getKiller();

        if (killer == null) return;

        for (EventData d : events.values()) {
            if (!d.running || d.center == null) continue;

            if (killer.getWorld().equals(d.center.getWorld())
                    && e.getEntity().getWorld().equals(d.center.getWorld())
                    && killer.getLocation().distanceSquared(d.center)
                        <= d.radius * d.radius
                    && e.getEntity().getLocation().distanceSquared(d.center)
                        <= d.radius * d.radius) {

                d.kills++;
                saveAll();
                break;
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        String id = editing.remove(e.getPlayer().getUniqueId());

        if (id == null) return;

        EventData d = events.get(id);

        d.loot = new ItemStack[54];

        ItemStack[] items = e.getInventory().getContents();

        for (int i = 0; i < Math.min(54, items.length); i++) {
            if (items[i] != null)
                d.loot[i] = items[i].clone();
        }

        saveAll();
        e.getPlayer().sendMessage("§aLoot saqlandi!");
    }

    private class EventCommand implements CommandExecutor {
        private final String id;

        EventCommand(String id) {
            this.id = id;
        }

        @Override
        public boolean onCommand(
                CommandSender sender,
                Command command,
                String label,
                String[] args) {

            if (!(sender instanceof Player p)
                    || !p.hasPermission("supercraftevents.admin")) {
                sender.sendMessage("§cRuxsat yo'q!");
                return true;
            }

            EventData d = events.get(id);

            if (args.length == 0) return true;

            switch (args[0].toLowerCase()) {

                case "set" -> {
                    d.center = p.getLocation().getBlock().getLocation();
                    saveAll();
                    p.sendMessage("§aMarkaz belgilandi!");
                }

                case "setchest" -> {
                    Block b = p.getTargetBlockExact(6);

                    if (b == null || !(b.getState() instanceof Container)) {
                        p.sendMessage("§cChest yoki Shulker Boxga qarang!");
                        return true;
                    }

                    d.chest = b.getLocation();
                    saveAll();
                    p.sendMessage("§aLoot konteyneri belgilandi!");
                }

                case "loot" -> {
                    Inventory gui = Bukkit.createInventory(
                        null, 54, "§8" + id + " Loot"
                    );

                    for (int i = 0; i < 54; i++)
                        if (d.loot[i] != null)
                            gui.setItem(i, d.loot[i].clone());

                    editing.put(p.getUniqueId(), id);
                    p.openInventory(gui);
                }

                case "start" -> startEvent(d);

                case "stop" -> finishEvent(d);

                case "status" ->
                    p.sendMessage("§eHolat: " + d.running);

                case "reload" -> {
                    reloadConfig();
                    loadEvents();
                    p.sendMessage("§aConfig yuklandi!");
                }
            }

            return true;
        }
    }

    private class EventExpansion extends PlaceholderExpansion {
        private final String id;

        EventExpansion(String id) {
            this.id = id;
        }

        @Override public String getIdentifier() {
            return id;
        }

        @Override public String getAuthor() {
            return "SuperCraft";
        }

        @Override public String getVersion() {
            return "1.0.0";
        }

        @Override public boolean persist() {
            return true;
        }

        @Override
        public String onRequest(
                org.bukkit.OfflinePlayer player,
                String params) {

            EventData d = events.get(id);

            return switch (params.toLowerCase()) {
                case "player" -> "" + countPlayers(d);
                case "kill" -> "" + d.kills;
                case "status" -> d.running
                    ? "BOSHLANDI"
                    : d.countdown > 0
                        ? "COUNTDOWN"
                        : System.currentTimeMillis() < d.cooldown
                            ? "COOLDOWN"
                            : "KUTILMOQDA";
                case "next" -> {
                    long target = d.running
                        ? d.endTime
                        : d.countdown > 0
                            ? d.countdown
                            : d.cooldown;

                    long sec = Math.max(
                        0, (target - System.currentTimeMillis()) / 1000
                    );

                    yield String.format(
                        "%02d:%02d:%02d",
                        sec / 3600,
                        (sec / 60) % 60,
                        sec % 60
                    );
                }
                default -> null;
            };
        }
    }

    private static class EventData {
        String id;
        Location center, chest;

        int required = 5;
        int duration = 600;
        int kills = 0;

        double radius = 20;

        long countdown = 0;
        long cooldown = 0;
        long endTime = 0;

        boolean running = false;

        ItemStack[] loot = new ItemStack[54];

        BukkitTask task;

        EventData(String id) {
            this.id = id;
        }
    }
}

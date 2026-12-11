package dev.icearcade;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

public final class AirHockeyPlugin extends JavaPlugin implements Listener {
    private final Map<String, Table> tables = new LinkedHashMap<>();
    private final Map<UUID, Table> players = new HashMap<>();
    private final Map<UUID, Table> targets = new HashMap<>();
    private final Map<Chunk, Integer> tickets = new HashMap<>();
    private int ticks;

    @Override
    public void onEnable() {
        loadTables();
        Objects.requireNonNull(getCommand("airhockey")).setTabCompleter((sender, _, _, args) -> {
            if (args.length == 2 && args[0].equalsIgnoreCase("eliminar") && sender.hasPermission("airhockey.admin")) {
                return tables.keySet().stream().filter(id -> id.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            }
            if (args.length != 1) return List.of();
            List<String> commands = sender.hasPermission("airhockey.admin")
                    ? List.of("crear", "eliminar", "lista", "salir", "ayuda") : List.of("salir", "ayuda");
            return commands.stream().filter(word -> word.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        });
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 1L, 1L);
    }

    @Override
    public void onDisable() {
        tables.values().forEach(Table::hide);
        tables.clear();
    }

    private void tick() {
        boolean refresh = ++ticks % 20 == 0;
        for (Table table : tables.values()) {
            if (!table.occupied() && !refresh) continue;
            try {
                if (refresh) table.refresh();
                if (table.occupied()) table.tick(refresh);
            } catch (RuntimeException failure) {
                table.hide();
                table.disableUntilReload();
                getLogger().log(Level.SEVERE, "Se desactivó la mesa " + table.id(), failure);
            }
        }
    }

    private void loadTables() {
        ConfigurationSection saved = getConfig().getConfigurationSection("mesas");
        if (saved == null) return;
        for (String id : saved.getKeys(false)) {
            ConfigurationSection section = saved.getConfigurationSection(id);
            if (section == null) continue;
            try {
                Table table = Table.load(this, id, section);
                if (tables.values().stream().anyMatch(table::overlaps)) {
                    throw new IllegalArgumentException("se superpone con otra mesa");
                }
                tables.put(id, table);
            } catch (IllegalArgumentException failure) {
                getLogger().warning("Mesa " + id + " omitida: " + failure.getMessage());
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "ayuda" : args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("airhockey.admin");
        if (List.of("crear", "eliminar", "lista").contains(action) && !admin) {
            tell(sender, "Solo el personal puede administrar mesas.");
            return true;
        }
        if (action.equals("lista")) {
            tell(sender, tables.isEmpty() ? "No hay mesas." : "Mesas: " + String.join(", ", tables.keySet()));
        } else if (action.equals("eliminar") && args.length == 2) {
            String id = args[1].toLowerCase(Locale.ROOT);
            Table removed = tables.remove(id);
            if (removed == null) tell(sender, "Esa mesa no existe.");
            else {
                removed.announce("El personal retiró esta mesa.");
                removed.hide();
                getConfig().set("mesas." + id, null);
                saveConfig();
                tell(sender, "Mesa eliminada: " + id);
            }
        } else if (action.equals("crear") && args.length == 2 && sender instanceof Player player) {
            try {
                String id = args[1].toLowerCase(Locale.ROOT);
                if (!Table.validId(id)) throw new IllegalArgumentException("Usa un nombre de 1 a 24 letras, números, _ o -.");
                if (tables.containsKey(id)) throw new IllegalArgumentException("Ya existe una mesa con ese nombre.");
                Table table = Table.place(this, id, player);
                if (tables.values().stream().anyMatch(table::overlaps)) {
                    throw new IllegalArgumentException("Deja más espacio entre mesas.");
                }
                table.refresh();
                tables.put(id, table);
                table.save(getConfig().createSection("mesas." + id));
                saveConfig();
                tell(sender, "Mesa " + id + " creada. Clic derecho en las porterías para jugar.");
            } catch (IllegalArgumentException failure) {
                tell(sender, failure.getMessage());
            } catch (RuntimeException failure) {
                getLogger().log(Level.SEVERE, "No se pudo crear la mesa", failure);
                tell(sender, "No se pudo crear la mesa. Revisa el registro del servidor.");
            }
        } else if (action.equals("salir") && sender instanceof Player player) {
            Table table = players.get(player.getUniqueId());
            if (table == null) tell(sender, "No estás en una mesa.");
            else table.depart(player);
        } else {
            tell(sender, "Clic derecho en una portería desde su marca de color. Con los dos puestos ocupados, la partida inicia sola.");
            tell(sender, "Para salir, aléjate de tu marca o usa /airhockey salir.");
            if (admin) tell(sender, "/airhockey crear <nombre> | eliminar <nombre> | lista");
        }
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(PlayerInteractAtEntityEvent event) {
        Table table = targets.get(event.getRightClicked().getUniqueId());
        if (table == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        try {
            table.click(event.getPlayer(), event.getRightClicked().getUniqueId());
        } catch (RuntimeException failure) {
            table.hide();
            table.disableUntilReload();
            getLogger().log(Level.SEVERE, "Se desactivó la mesa " + table.id(), failure);
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { depart(event.getPlayer()); }
    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { depart(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { depart(event.getEntity()); }

    @EventHandler(ignoreCancelled = true)
    public void onChunkUnload(ChunkUnloadEvent event) {
        if (tables.isEmpty()) return;
        for (Table table : tables.values()) {
            if (table.uses(event.getChunk())) table.hide();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) {
        World world = event.getWorld();
        for (Table table : tables.values()) if (table.in(world)) table.hide();
    }

    private void depart(Player player) {
        Table table = players.get(player.getUniqueId());
        if (table != null) table.depart(player);
    }

    boolean registerPlayer(UUID id, Table table) { return players.putIfAbsent(id, table) == null; }
    void unregisterPlayer(UUID id, Table table) { players.remove(id, table); }
    void registerTarget(UUID id, Table table) { targets.put(id, table); }
    void unregisterTarget(UUID id) { targets.remove(id); }

    void hold(Chunk chunk) {
        Integer references = tickets.get(chunk);
        if (references == null) {
            chunk.addPluginChunkTicket(this);
            tickets.put(chunk, 1);
        } else tickets.put(chunk, references + 1);
    }

    void release(Chunk chunk) {
        Integer references = tickets.get(chunk);
        if (references == null) return;
        if (references == 1) {
            chunk.removePluginChunkTicket(this);
            tickets.remove(chunk);
        } else {
            tickets.put(chunk, references - 1);
        }
    }

    static void tell(CommandSender recipient, String text) { recipient.sendMessage(Component.text(text)); }
}

package dev.icearcade;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;

import static dev.icearcade.AirHockeyPlugin.tell;
import static dev.icearcade.Hockey.*;

final class Table {
    private static final double STATION = 4.55;
    private static final double SURFACE = 0.83;
    private static final double BOARD_THICKNESS = 0.21;
    private static final String[] SIDES = {"Rojo", "Azul"};

    private enum Phase { LOBBY, COUNTDOWN, PLAYING, GOAL }
    private final AirHockeyPlugin plugin;
    private final String id;
    private final UUID worldId;
    private final Location origin;
    private final int forwardX, forwardZ;
    private final int minChunkX, maxChunkX, minChunkZ, maxChunkZ;
    private final UUID[] participants = new UUID[2];
    private final List<BlockDisplay> displays = new ArrayList<>();
    private final Set<Chunk> tickets = new HashSet<>();
    private final BlockDisplay[] paddles = new BlockDisplay[2];
    private final Point[] shown = new Point[2];
    private final Interaction[] entrances = new Interaction[2];
    private Hockey game = new Hockey();
    private BlockDisplay disk;
    private Phase phase = Phase.LOBBY;
    private int remaining;
    private int elapsed, lastImpact = -10;
    private int serveSide = 1;
    private boolean disabled;

    static boolean validId(String id) { return id.matches("[a-z0-9_-]{1,24}"); }

    static Table place(AirHockeyPlugin plugin, String id, Player player) {
        Location feet = player.getLocation();
        Vector look = feet.getDirection();
        int x = Math.abs(look.getX()) > Math.abs(look.getZ()) ? (look.getX() > 0 ? 1 : -1) : 0;
        int z = x == 0 ? (look.getZ() >= 0 ? 1 : -1) : 0;
        Table table = new Table(plugin, id, player.getWorld().getUID(),
                feet.add(x * STATION, 0, z * STATION), x, z);
        table.checkSpace();
        return table;
    }

    static Table load(AirHockeyPlugin plugin, String id, ConfigurationSection data) {
        int dx = data.getInt("dx"), dz = data.getInt("dz");
        if (!validId(id) || Math.abs((long) dx) + Math.abs((long) dz) != 1) {
            throw new IllegalArgumentException("identificador o dirección inválidos");
        }
        Location center = new Location(null, data.getDouble("x"), data.getDouble("y"), data.getDouble("z"));
        center.checkFinite();
        return new Table(plugin, id, UUID.fromString(data.getString("world", "")), center, dx, dz);
    }

    void save(ConfigurationSection data) {
        data.set("world", worldId.toString());
        data.set("x", origin.getX());
        data.set("y", origin.getY());
        data.set("z", origin.getZ());
        data.set("dx", forwardX);
        data.set("dz", forwardZ);
    }

    private Table(AirHockeyPlugin plugin, String id, UUID worldId, Location origin, int forwardX, int forwardZ) {
        this.plugin = plugin;
        this.id = id;
        this.worldId = worldId;
        this.origin = origin;
        this.origin.setWorld(null);
        this.forwardX = forwardX;
        this.forwardZ = forwardZ;
        minChunkX = Location.locToBlock(origin.getX() - halfX()) >> 4;
        maxChunkX = Location.locToBlock(origin.getX() + halfX()) >> 4;
        minChunkZ = Location.locToBlock(origin.getZ() - halfZ()) >> 4;
        maxChunkZ = Location.locToBlock(origin.getZ() + halfZ()) >> 4;
    }

    String id() { return id; }
    boolean in(World world) { return worldId.equals(world.getUID()); }
    boolean occupied() { return participants[0] != null || participants[1] != null; }
    void disableUntilReload() { disabled = true; }

    boolean overlaps(Table other) {
        return worldId.equals(other.worldId) && Math.abs(origin.getY() - other.origin.getY()) < 2
                && Math.abs(origin.getX() - other.origin.getX()) < halfX() + other.halfX() + 0.5
                && Math.abs(origin.getZ() - other.origin.getZ()) < halfZ() + other.halfZ() + 0.5;
    }

    private double halfX() { return forwardX == 0 ? 2.5 : 5.2; }
    private double halfZ() { return forwardZ == 0 ? 2.5 : 5.2; }

    boolean uses(Chunk chunk) {
        return disk != null && in(chunk.getWorld()) && chunk.getX() >= minChunkX && chunk.getX() <= maxChunkX
                && chunk.getZ() >= minChunkZ && chunk.getZ() <= maxChunkZ;
    }

    private Location world(double x, double y, double z) {
        return new Location(Bukkit.getWorld(worldId), origin.getX() + x * forwardZ + z * forwardX,
                origin.getY() + y, origin.getZ() - x * forwardX + z * forwardZ);
    }

    private Point board(Location location) {
        double x = location.getX() - origin.getX();
        double z = location.getZ() - origin.getZ();
        return new Point(x * forwardZ - z * forwardX, x * forwardX + z * forwardZ);
    }

    private void checkSpace() {
        Location a = world(-2.5, 0, -5.2);
        Location b = world(2.5, 1.9, 5.2);
        World level = Bukkit.getWorld(worldId);
        if (a.getBlockY() <= level.getMinHeight() || b.getBlockY() >= level.getMaxHeight()) {
            throw new IllegalArgumentException("La mesa necesita espacio dentro de los límites del mundo.");
        }
        for (int x = Math.min(a.getBlockX(), b.getBlockX()); x <= Math.max(a.getBlockX(), b.getBlockX()); x++) {
            for (int z = Math.min(a.getBlockZ(), b.getBlockZ()); z <= Math.max(a.getBlockZ(), b.getBlockZ()); z++) {
                if (!level.isChunkLoaded(x >> 4, z >> 4)) {
                    throw new IllegalArgumentException("Espera a que cargue la zona de juego.");
                }
                for (int y = a.getBlockY(); y <= b.getBlockY(); y++) {
                    var block = level.getBlockAt(x, y, z);
                    if (!block.isPassable() || block.isLiquid()) {
                        throw new IllegalArgumentException("Busca suelo plano y espacio libre de 11 × 6 bloques delante de ti.");
                    }
                }
            }
        }
        for (double station : new double[]{-STATION, STATION}) {
            if (!world(0, -0.08, station).getBlock().getType().isSolid()) {
                throw new IllegalArgumentException("Los dos puestos necesitan suelo firme al mismo nivel.");
            }
        }
    }

    private void holdChunks() {
        World level = Bukkit.getWorld(worldId);
        for (int x = minChunkX; x <= maxChunkX; x++) {
            for (int z = minChunkZ; z <= maxChunkZ; z++) {
                Chunk chunk = level.getChunkAt(x, z);
                if (tickets.add(chunk)) plugin.hold(chunk);
            }
        }
    }

    void refresh() {
        if (disabled) return;
        if (disk != null) {
            if (disk.isValid() && entrances[0].isValid() && entrances[1].isValid()
                    && paddles[0].isValid() && paddles[1].isValid()) return;
            hide();
        }
        World level = Bukkit.getWorld(worldId);
        if (level == null) return;
        for (int x = minChunkX; x <= maxChunkX; x++) {
            for (int z = minChunkZ; z <= maxChunkZ; z++) {
                if (!level.isChunkLoaded(x, z)) return;
            }
        }
        try {
            build();
        } catch (RuntimeException failure) {
            hide();
            throw failure;
        }
    }

    private void build() {
        box(Material.SMOOTH_QUARTZ, 0, SURFACE - BOARD_THICKNESS, 0, 4.4, BOARD_THICKNESS, 7.2);
        box(Material.LIGHT_BLUE_CONCRETE, 0, SURFACE, 0, 4.4, 0.015, 0.035);
        for (int sign : new int[]{-1, 1}) {
            box(Material.DARK_PRISMARINE, sign * (HALF_WIDTH + 0.06), SURFACE, 0, 0.12, 0.20, 7.44);
            for (int side : new int[]{-1, 1}) {
                double span = HALF_WIDTH - GOAL;
                box(Material.DARK_PRISMARINE, side * (GOAL + span / 2), SURFACE,
                        sign * (HALF_LENGTH + 0.06), span, 0.20, 0.12);
                box(Material.POLISHED_ANDESITE, side * 1.72, 0, sign * 2.8, 0.30, SURFACE - BOARD_THICKNESS, 0.30);
            }
            Material color = sign < 0 ? Material.RED_CONCRETE : Material.BLUE_CONCRETE;
            for (int edge : new int[]{-1, 1}) {
                box(Material.SEA_LANTERN, edge * (HALF_WIDTH - .04), SURFACE + .16,
                        sign * 2.48, .16, .065, .62);
            }
            box(color, 0, SURFACE - 0.08, sign * (HALF_LENGTH + 0.15), 2 * GOAL, 0.072, 0.32);
            box(color, 0, 0.015, sign * STATION, 0.75, 0.035, 0.52);
            int slot = sign < 0 ? 0 : 1;
            Location button = world(0, SURFACE - 0.12, sign * (HALF_LENGTH + 0.22));
            Interaction entrance = button.getWorld().spawn(button, Interaction.class, entity -> {
                entity.setPersistent(false);
                entity.setInteractionWidth(1.6f);
                entity.setInteractionHeight(0.48f);
            });
            entrances[slot] = entrance;
            plugin.registerTarget(entrance.getUniqueId(), this);
        }
        paddles[0] = piece(Material.RED_CONCRETE, game.mallet(0), MALLET_RADIUS, 0.15);
        paddles[1] = piece(Material.BLUE_CONCRETE, game.mallet(1), MALLET_RADIUS, 0.15);
        disk = piece(Material.BLACK_CONCRETE, game.puck(), PUCK_RADIUS, 0.075);
        shown[0] = game.mallet(0);
        shown[1] = game.mallet(1);
    }

    private BlockDisplay piece(Material material, Point point, double radius, double height) {
        BlockDisplay display = box(material, point.x(), SURFACE + 0.021, point.z(), 2 * radius, height, 2 * radius);
        display.setTeleportDuration(1);
        return display;
    }

    private BlockDisplay box(Material material, double x, double y, double z, double width, double height, double length) {
        Location anchor = world(x, y, z);
        BlockDisplay display = anchor.getWorld().spawn(anchor, BlockDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setBlock(material.createBlockData());
            entity.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
            float worldWidth = (float) (forwardX == 0 ? width : length);
            float worldLength = (float) (forwardX == 0 ? length : width);
            Transformation transform = entity.getTransformation();
            transform.getScale().set(worldWidth, (float) height, worldLength);
            transform.getTranslation().set(-worldWidth / 2, 0, -worldLength / 2);
            entity.setTransformation(transform);
        });
        displays.add(display);
        return display;
    }

    void click(Player player, UUID target) {
        int side = entrances[0].getUniqueId().equals(target) ? 0 : 1;
        UUID uuid = player.getUniqueId();
        if (uuid.equals(participants[0]) || uuid.equals(participants[1])) {
            tell(player, "Ya estás en esta mesa. Para salir, aléjate de tu marca.");
        } else if (phase != Phase.LOBBY || participants[side] != null) {
            tell(player, "Ese puesto está ocupado.");
        } else if (!atStation(player, side)) {
            tell(player, "Párate sobre la marca " + (side == 0 ? "roja" : "azul") + " y haz clic derecho en su portería.");
        } else if (!plugin.registerPlayer(uuid, this)) {
            tell(player, "Ya estás en otra mesa de air hockey.");
        } else {
            participants[side] = uuid;
            if (participants[1 - side] != null) {
                holdChunks();
                phase = Phase.COUNTDOWN;
                remaining = 60;
            }
            hud();
        }
    }

    void depart(Player player) {
        if (phase == Phase.LOBBY) {
            for (int side = 0; side < 2; side++) {
                if (player.getUniqueId().equals(participants[side])) releasePlayer(side);
            }
            tell(player, "Saliste de la mesa " + id + ".");
        } else {
            announce("Partida cancelada. " + player.getName() + " salió de su puesto.");
            reset();
        }
    }

    private Player player(int side) {
        return participants[side] == null ? null : Bukkit.getPlayer(participants[side]);
    }

    private void releasePlayer(int side) {
        if (participants[side] != null) plugin.unregisterPlayer(participants[side], this);
        participants[side] = null;
    }

    private boolean atStation(Player player, int side) {
        if (player == null || player.isDead() || !in(player.getWorld())) return false;
        Location feet = player.getLocation();
        Point p = board(feet);
        double z = side == 0 ? -STATION : STATION;
        return Math.abs(p.x()) <= 1.25 && Math.abs(p.z() - z) <= 0.65
                && Math.abs(feet.getY() - origin.getY()) <= 1.15;
    }

    private Point aim(Player player, int side) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        double drop = eye.getY() - origin.getY() - SURFACE;
        if (direction.getY() >= -0.015 || drop <= 0) return game.mallet(side);
        return board(eye.add(direction.multiply(drop / -direction.getY())));
    }

    void tick(boolean refreshHud) {
        elapsed++;
        Player red = player(0), blue = player(1);
        if (phase == Phase.LOBBY) {
            if (!atStation(red, 0)) releasePlayer(0);
            if (!atStation(blue, 1)) releasePlayer(1);
            if (refreshHud) hud();
            return;
        }
        if (!atStation(red, 0) || !atStation(blue, 1)) {
            announce("Partida detenida. Un jugador dejó su puesto.");
            reset();
            return;
        }
        if (refreshHud) hud();
        if (phase == Phase.COUNTDOWN || phase == Phase.GOAL) {
            if (phase == Phase.COUNTDOWN && remaining % 20 == 0) {
                title(Integer.toString(remaining / 20), "Apunta a la mesa");
                sound(Sound.BLOCK_NOTE_BLOCK_HAT, ZERO, 0.65f, 1.2f);
            }
            if (--remaining > 0) return;
            boolean opening = phase == Phase.COUNTDOWN;
            phase = Phase.PLAYING;
            game.serve(serveSide);
            disk.setTeleportDuration(1);
            sound(Sound.BLOCK_NOTE_BLOCK_PLING, ZERO, 0.65f, 1.35f);
            if (opening) title("¡Jueguen!", scoreboard());
        }

        Point oldDisk = game.puck();
        int scorer = game.tick(aim(red, 0), aim(blue, 1));
        if (scorer >= 0) disk.setTeleportDuration(0);
        if (!oldDisk.equals(game.puck())) move(disk, game.puck());
        for (int side = 0; side < 2; side++) {
            Point next = game.mallet(side);
            double dx = next.x() - shown[side].x(), dz = next.z() - shown[side].z();
            if (dx * dx + dz * dz >= 0.018 * 0.018) {
                move(paddles[side], next);
                shown[side] = next;
            }
        }
        if (scorer < 0) {
            playImpact();
            return;
        }

        handleGoal(scorer, scorer == 0 ? red : blue);
    }

    private void handleGoal(int scorer, Player scoringPlayer) {
        Point goal = new Point(0, scorer == 0 ? HALF_LENGTH : -HALF_LENGTH);
        if (game.winner() >= 0) {
            String winner = scoringPlayer.getName();
            sound(Sound.ENTITY_PLAYER_LEVELUP, goal, 0.75f, 1.1f);
            title("¡Ganó " + winner + "!", scoreboard());
            announce("¡Ganó " + winner + "! " + scoreboard() + " · Clic derecho para la revancha.");
            reset();
            return;
        }
        sound(Sound.BLOCK_NOTE_BLOCK_CHIME, goal, 0.85f, 1.35f);
        title("¡Gol de " + SIDES[scorer] + "!", scoreboard());
        phase = Phase.GOAL;
        serveSide = 1 - scorer;
        remaining = 28;
        hud();
    }

    private void playImpact() {
        Hockey.Impact impact = game.impact();
        if (impact == Hockey.Impact.NONE || elapsed - lastImpact < 3) return;
        lastImpact = elapsed;
        if (impact == Hockey.Impact.MALLET) sound(Sound.BLOCK_BAMBOO_WOOD_HIT, game.puck(), 0.65f, 1.45f);
        else sound(Sound.BLOCK_WOOD_HIT, game.puck(), 0.4f, 1.15f);
    }

    private void sound(Sound sound, Point point, float volume, float pitch) {
        Location where = world(point.x(), SURFACE, point.z());
        where.getWorld().playSound(where, sound, SoundCategory.BLOCKS, volume, pitch);
    }

    private void move(BlockDisplay display, Point point) {
        display.teleport(world(point.x(), SURFACE + 0.021, point.z()));
    }

    private String scoreboard() {
        return "Rojo " + game.score(0) + "  ·  " + game.score(1) + " Azul";
    }

    private void hud() {
        String status = switch (phase) {
            case LOBBY -> "Esperando rival · " + id;
            case COUNTDOWN -> "Preparados";
            case PLAYING -> "En juego";
            case GOAL -> "Próximo saque";
        };
        for (int side = 0; side < 2; side++) {
            Player player = player(side);
            if (player != null) player.sendActionBar(Component.text(scoreboard() + "  |  " + status));
        }
    }

    private void title(String heading, String subtitle) {
        Title value = Title.title(Component.text(heading), Component.text(subtitle),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(850), Duration.ofMillis(150)));
        for (int side = 0; side < 2; side++) {
            Player player = player(side);
            if (player != null) player.showTitle(value);
        }
    }

    void announce(String message) {
        for (int side = 0; side < 2; side++) {
            Player player = player(side);
            if (player != null) tell(player, message);
        }
    }

    private void reset() {
        clearMatch();
        disk.setTeleportDuration(0);
        move(disk, game.puck());
        for (int side = 0; side < 2; side++) {
            shown[side] = game.mallet(side);
            move(paddles[side], shown[side]);
        }
    }

    private void clearMatch() {
        releasePlayer(0);
        releasePlayer(1);
        for (Chunk chunk : tickets) plugin.release(chunk);
        tickets.clear();
        game = new Hockey();
        phase = Phase.LOBBY;
        remaining = elapsed = 0;
        lastImpact = -10;
        serveSide = 1;
    }

    void hide() {
        clearMatch();
        for (int side = 0; side < 2; side++) {
            Interaction entrance = entrances[side];
            if (entrance != null) {
                plugin.unregisterTarget(entrance.getUniqueId());
                entrance.remove();
                entrances[side] = null;
            }
        }
        displays.forEach(BlockDisplay::remove);
        displays.clear();
        disk = null;
        paddles[0] = paddles[1] = null;
    }
}

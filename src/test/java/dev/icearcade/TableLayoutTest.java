package dev.icearcade;

import java.util.UUID;
import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TableLayoutTest {
    private final UUID world = UUID.randomUUID();

    private Table table(double x, double y, double z, int dx, int dz, UUID worldId) {
        MemoryConfiguration config = new MemoryConfiguration();
        config.set("world", worldId.toString());
        config.set("x", x);
        config.set("y", y);
        config.set("z", z);
        config.set("dx", dx);
        config.set("dz", dz);
        return Table.load(null, "arena-1", config);
    }

    @Test void permitsAdjacentTablesWithRoomForBothStations() {
        Table a = table(0, 64, 0, 0, 1, world);
        assertFalse(a.overlaps(table(6, 64, 0, 0, 1, world)));
        assertTrue(a.overlaps(table(5, 64, 0, 0, 1, world)));
        assertTrue(a.overlaps(table(7, 64, 0, 1, 0, world)));
        assertFalse(a.overlaps(table(9, 64, 0, 1, 0, world)));
        assertFalse(a.overlaps(table(0, 64, 0, 0, 1, UUID.randomUUID())));
    }

    @Test void preservesPlacementAcrossConfigurationRoundTrip() {
        Table a = table(-17.25, 72, 32.5, -1, 0, world);
        MemoryConfiguration config = new MemoryConfiguration();
        a.save(config);
        Table restored = Table.load(null, a.id(), config);
        assertEquals(a.id(), restored.id());
        assertEquals(world.toString(), config.getString("world"));
        assertEquals(-17.25, config.getDouble("x"));
        assertEquals(72, config.getDouble("y"));
        assertEquals(32.5, config.getDouble("z"));
        assertEquals(-1, config.getInt("dx"));
        assertEquals(0, config.getInt("dz"));
        assertTrue(a.overlaps(restored));
        assertFalse(restored.occupied());
    }

    @Test void rejectsInvalidOrientations() {
        assertThrows(IllegalArgumentException.class, () -> table(0, 64, 0, 0, 0, world));
        assertThrows(IllegalArgumentException.class, () -> table(0, 64, 0, 1, 1, world));
        assertThrows(IllegalArgumentException.class, () -> table(0, 64, 0, Integer.MIN_VALUE, 0, world));
    }

    @Test void simultaneousMatchesKeepIndependentScoresAndMovement() {
        Hockey a = new Hockey(), b = new Hockey();
        a.setPuck(new Hockey.Point(0, 3.5), new Hockey.Point(0, 0.6));
        assertEquals(0, a.tick(a.mallet(0), a.mallet(1)));
        b.tick(b.mallet(0), b.mallet(1));
        assertEquals(1, a.score(0));
        assertEquals(0, b.score(0));
        assertEquals(Hockey.ZERO, a.puck());
        assertNotEquals(Hockey.ZERO, b.puck());
    }
}

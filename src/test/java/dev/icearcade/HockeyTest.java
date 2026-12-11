package dev.icearcade;

import org.junit.jupiter.api.Test;

import static dev.icearcade.Hockey.*;
import static org.junit.jupiter.api.Assertions.*;

class HockeyTest {
    private final Hockey game = new Hockey();

    private int tick() { return game.tick(game.mallet(0), game.mallet(1)); }

    @Test void advancesWithLightFriction() {
        game.setPuck(ZERO, new Point(0.25, 0));
        assertEquals(-1, tick());
        assertEquals(0.25, game.puck().x(), 1e-9);
        assertEquals(0.2495, game.velocity().x(), 1e-9);
        assertEquals(Impact.NONE, game.impact());
    }

    @Test void bouncesAtSideAndClosedEnd() {
        game.setPuck(new Point(2, 0), new Point(0.6, 0));
        assertEquals(-1, tick());
        assertTrue(game.puck().x() <= HALF_WIDTH - PUCK_RADIUS);
        assertTrue(game.velocity().x() < 0);
        assertEquals(Impact.WALL, game.impact());
        game.setPuck(new Point(1.5, 3.4), new Point(0, 0.6));
        assertEquals(-1, tick());
        assertTrue(game.puck().z() <= HALF_LENGTH - PUCK_RADIUS);
        assertTrue(game.velocity().z() < 0);
    }

    @Test void reboundsOffBothMallets() {
        for (int side = 0; side < 2; side++) {
            int sign = side == 0 ? -1 : 1;
            game.setPuck(new Point(0, sign * 1.9), new Point(0, sign * 0.55));
            assertEquals(-1, tick());
            assertTrue(game.velocity().z() * sign < 0);
            assertEquals(Impact.MALLET, game.impact());
        }
    }

    @Test void impactClearsOnTheNextTickWithoutCollision() {
        game.setPuck(new Point(2, 0), new Point(0.6, 0));
        tick();
        assertEquals(Impact.WALL, game.impact());
        tick();
        assertEquals(Impact.NONE, game.impact());
    }

    @Test void movingMalletTransfersVelocityAndRespectsCap() {
        game.setPuck(new Point(0, -2.04), new Point(0, -0.64));
        assertEquals(-1, game.tick(new Point(0, -1), game.mallet(1)));
        assertTrue(game.velocity().z() > 0.60);
        assertTrue(game.velocity().length() <= MAX_SPEED + 1e-9);
        game.setPuck(ZERO, new Point(3, 4));
        assertEquals(MAX_SPEED, game.velocity().length(), 1e-9);
    }

    @Test void malletCannotCrossCenterOrLeaveBoard() {
        Point targetRed = new Point(100, 100);
        Point targetBlue = new Point(-100, -100);
        for (int tick = 0; tick < 20; tick++) game.tick(targetRed, targetBlue);
        assertEquals(HALF_WIDTH - MALLET_RADIUS, game.mallet(0).x(), 1e-9);
        assertEquals(-MALLET_RADIUS, game.mallet(0).z(), 1e-9);
        assertEquals(MALLET_RADIUS, game.mallet(1).z(), 1e-9);
        assertEquals(-(HALF_LENGTH - MALLET_RADIUS), clampMallet(0, new Point(100, -99)).z(), 1e-9);
        assertEquals(HALF_LENGTH - MALLET_RADIUS, clampMallet(1, new Point(100, 99)).z(), 1e-9);
    }

    @Test void aimingIntoOwnNetKeepsMalletBackFromGoalLine() {
        for (int side = 0; side < 2; side++) {
            int direction = side == 0 ? -1 : 1;
            Point goalTarget = new Point(0, direction * HALF_LENGTH);
            Point clamped = clampMallet(side, goalTarget);
            assertTrue(Math.abs(clamped.z()) + MALLET_RADIUS + PUCK_RADIUS < HALF_LENGTH);
        }
    }

    @Test void countsEachGoalOnceAndResetsTheDisk() {
        for (int side = 0; side < 2; side++) {
            int direction = side == 0 ? 1 : -1;
            game.setPuck(new Point(0, 3.35 * direction), new Point(0, 0.65 * direction));
            assertEquals(side, tick());
            assertEquals(1, game.score(side));
            assertEquals(ZERO, game.puck());
            assertTrue(game.velocity().z() * direction > 0);
            assertEquals(-1, tick());
            assertEquals(1, game.score(side));
        }
    }

    @Test void grazingOutsideTheGoalMouthDoesNotScore() {
        game.setPuck(new Point(GOAL - PUCK_RADIUS + 0.01, 3.42), new Point(0, MAX_SPEED));
        assertEquals(-1, tick());
        assertEquals(0, game.score(0));
        assertTrue(game.velocity().z() < 0);
    }

    @Test void stalledDiskReturnsToCenterWithoutAwardingPoints() {
        game.setPuck(new Point(0.9, 0), ZERO);
        for (int i = 0; i < 60; i++) assertEquals(-1, tick());
        assertEquals(ZERO, game.puck());
        assertTrue(game.velocity().length() > 0.1);
        assertEquals(0, game.score(0));
        assertEquals(0, game.score(1));
    }

    @Test void awardsVictoryAtSevenAndFreshMatchStartsAtZero() {
        for (int i = 1; i <= WIN_SCORE; i++) {
            game.setPuck(new Point(0.4, 3.4), new Point(0, 0.7));
            assertEquals(0, tick());
            assertEquals(i, game.score(0));
            assertEquals(i == WIN_SCORE ? 0 : -1, game.winner());
        }
        assertEquals(-1, tick());
        assertEquals(7, game.score(0));
        assertEquals(0, new Hockey().score(0));
    }
}

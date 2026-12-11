package dev.icearcade;

/** Simulation in board coordinates. Positive z is the blue player's end. */
final class Hockey {
    enum Impact { NONE, WALL, MALLET }
    static final double HALF_WIDTH = 2.2, HALF_LENGTH = 3.6, GOAL = 0.84;
    static final double PUCK_RADIUS = 0.15, MALLET_RADIUS = 0.32;
    static final double MAX_SPEED = 0.62, MALLET_SPEED = 0.50;
    static final int WIN_SCORE = 7;
    private static final int STEPS = 12;
    private static final double CONTACT = PUCK_RADIUS + MALLET_RADIUS;

    record Point(double x, double z) {
        Point add(Point other) { return new Point(x + other.x, z + other.z); }
        Point subtract(Point other) { return new Point(x - other.x, z - other.z); }
        Point scale(double factor) { return new Point(x * factor, z * factor); }
        double dot(Point other) { return x * other.x + z * other.z; }
        double length() { return Math.hypot(x, z); }
        Point limit(double max) {
            double length = length();
            return length > max ? scale(max / length) : this;
        }
    }

    static final Point ZERO = new Point(0, 0);
    private final Point[] mallet = {new Point(0, -2.6), new Point(0, 2.6)};
    private final int[] score = new int[2];
    private Point puck;
    private Point velocity;
    private int winner = -1;
    private int slowTicks;
    private int serveSide;
    private Impact impact = Impact.NONE;

    Hockey() { serve(1); }
    Point puck() { return puck; }
    Point velocity() { return velocity; }
    Point mallet(int side) { return mallet[side]; }
    int score(int side) { return score[side]; }
    int winner() { return winner; }
    Impact impact() { return impact; }

    void serve(int side) {
        serveSide = side;
        slowTicks = 0;
        puck = ZERO;
        velocity = new Point(side == 0 ? 0.07 : -0.07, side == 0 ? -0.13 : 0.13);
    }

    // Also supports deterministic setup of a physics scenario.
    void setPuck(Point position, Point movement) {
        puck = position;
        velocity = movement.limit(MAX_SPEED);
    }

    static Point clampMallet(int side, Point point) {
        double sign = side == 0 ? -1 : 1;
        double width = HALF_WIDTH - MALLET_RADIUS;
        double rearLimit = Math.abs(point.x) < GOAL + MALLET_RADIUS ? HALF_LENGTH - CONTACT - .16 : HALF_LENGTH - MALLET_RADIUS;
        double depth = clamp(point.z * sign, MALLET_RADIUS, rearLimit);
        return new Point(clamp(point.x, -width, width), sign * depth);
    }

    /** Advances one tick and returns the scoring side, or -1. */
    int tick(Point target0, Point target1) {
        impact = Impact.NONE;
        if (winner >= 0) return -1;
        Point move0 = movement(0, target0);
        Point move1 = movement(1, target1);
        Point step0 = move0.scale(1.0 / STEPS);
        Point step1 = move1.scale(1.0 / STEPS);

        for (int step = 0; step < STEPS; step++) {
            mallet[0] = mallet[0].add(step0);
            mallet[1] = mallet[1].add(step1);
            Point previous = puck;
            puck = puck.add(velocity.scale(1.0 / STEPS));
            int scorer = crossedGoal(previous);
            if (scorer >= 0) return goal(scorer);

            hitMallet(0, move0);
            hitMallet(1, move1);
            scorer = crossedGoal(previous);
            if (scorer >= 0) return goal(scorer);
            bounce();
        }
        velocity = velocity.scale(0.998);
        slowTicks = velocity.length() < 0.018 ? slowTicks + 1 : 0;
        if (slowTicks == 60) serve(1 - serveSide);
        return -1;
    }

    private Point movement(int side, Point target) {
        return clampMallet(side, target).subtract(mallet[side]).limit(MALLET_SPEED);
    }

    private void hitMallet(int side, Point movement) {
        Point offset = puck.subtract(mallet[side]);
        double distance = offset.length();
        if (distance >= CONTACT) return;
        Point normal = distance > 1e-9 ? offset.scale(1 / distance)
                : new Point(0, side == 0 ? 1 : -1);
        puck = mallet[side].add(normal.scale(CONTACT + 1e-6));
        double closing = velocity.subtract(movement).dot(normal);
        if (closing < 0) {
            velocity = velocity.subtract(normal.scale(1.82 * closing)).limit(MAX_SPEED);
            if (closing < -0.045) impact = Impact.MALLET;
        }
    }

    private int crossedGoal(Point previous) {
        if (Math.abs(puck.z) < HALF_LENGTH || Math.abs(previous.z) >= HALF_LENGTH) return -1;
        double line = Math.copySign(HALF_LENGTH, puck.z);
        double fraction = (line - previous.z) / (puck.z - previous.z);
        double x = previous.x + fraction * (puck.x - previous.x);
        if (Math.abs(x) > GOAL - PUCK_RADIUS) return -1;
        return line > 0 ? 0 : 1;
    }

    private void bounce() {
        double x = puck.x;
        double z = puck.z;
        double vx = velocity.x;
        double vz = velocity.z;
        double wallX = HALF_WIDTH - PUCK_RADIUS;
        double wallZ = HALF_LENGTH - PUCK_RADIUS;
        if (Math.abs(x) > wallX) {
            x = Math.copySign(wallX, x);
            if (vx * x > 0) vx = rebound(vx);
        }
        if (Math.abs(z) > wallZ && Math.abs(x) > GOAL - PUCK_RADIUS) {
            z = Math.copySign(wallZ, z);
            if (vz * z > 0) vz = rebound(vz);
        } else if (Math.abs(z) >= HALF_LENGTH) {
            // A crossing outside the opening cannot escape the board.
            z = Math.copySign(wallZ, z);
            if (vz * z > 0) vz = rebound(vz);
        }
        puck = new Point(x, z);
        velocity = new Point(vx, vz);
    }

    private double rebound(double component) {
        if (impact == Impact.NONE && Math.abs(component) > 0.035) impact = Impact.WALL;
        return -0.94 * component;
    }

    private int goal(int side) {
        if (++score[side] == WIN_SCORE) winner = side;
        serve(1 - side);
        return side;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}

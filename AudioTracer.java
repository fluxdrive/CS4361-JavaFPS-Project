/*
 * Positional audio for the player: volume falls off with distance, sounds behind walls use walking
 * distance and lose 6 dB, pan comes from the direction, and gunshots echo in big rooms.
 * Java's sound API has no filters, so blocked sounds just get quieter instead of muffled.
 */
public class AudioTracer
{
    public static class Placement
    {
        public boolean audible;
        public boolean occluded;
        public double distance;  // tiles (walking distance when occluded)
        public double gain_db;   // relative to the menu volume (0 dB at 1 tile in plain view)
        public double pan;       // -1 left .. +1 right

        @Override
        public String toString()
        {
            if (audible == false)
                return "silent";
            return String.format("%s d=%.1f gain=%.1f dB pan=%+.2f", occluded ? "occluded" : "clear", distance, gain_db, pan);
        }
    }

    // BFS state, reused across events
    private int[] steps = new int[0];
    private int[] queue = new int[0];
    private int width, height;

    public double room_size = 0;     // tiles, average ray length at the last measurement
    private double room_measured_at = Double.NEGATIVE_INFINITY;

    // Where a sound at (sx, sy) seems to be, from the player's position and facing.
    public Placement place(int[][] map, Player player, double sx, double sy)
    {
        Placement p = new Placement();
        double dx = sx - player.x, dy = sy - player.y;
        if (LineOfSight.clear(map, player.x, player.y, sx, sy)) {
            p.audible = true;
            p.distance = Math.hypot(dx, dy);
            p.gain_db = -20 * Math.log10(Math.max(p.distance, 1));
            p.pan = panToward(player, dx, dy);
            return p;
        }

        int walked = walkingSteps(map, (int)sx, (int)sy, (int)player.x, (int)player.y);
        if (walked < 0)
            return p; // beyond the BFS radius: silent
        p.audible = true;
        p.occluded = true;
        p.distance = Math.max(walked, Math.hypot(dx, dy));
        p.gain_db = -20 * Math.log10(Math.max(p.distance, 1)) - AITuning.AUDIO_OCCLUSION_DB;

        // Pan toward the neighbor of the player's tile that the sound reached in the fewest steps. With a
        // diagonal opening two neighbors often tie; then pan toward their average (the diagonal).
        int ptx = (int)player.x, pty = (int)player.y;
        int best = Integer.MAX_VALUE;
        double ox = 0, oy = 0;
        int[][] dirs = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };
        for (int[] d : dirs) {
            int s = stepsAt(ptx + d[0], pty + d[1]);
            if (s < 0 || s > best)
                continue;
            if (s < best) {
                best = s;
                ox = oy = 0;
            }
            ox += ptx + d[0] + 0.5 - player.x;
            oy += pty + d[1] + 0.5 - player.y;
        }
        p.pan = best == Integer.MAX_VALUE ? panToward(player, dx, dy) : panToward(player, ox, oy);
        return p;
    }

    // pan = clamp(-vy / distance, -1, 1), with vy the sideways view-space offset (positive = left).
    public static double panToward(Player player, double dx, double dy)
    {
        double distance = Math.hypot(dx, dy);
        if (distance < 1e-6)
            return 0;
        double vy = dx * Math.sin(-player.angle) + dy * Math.cos(-player.angle);
        return Math.max(-1, Math.min(1, -vy / distance));
    }

    // Re-measure the room around the player every ECHO_INTERVAL_MS.
    public void update(int[][] map, Player player, double time)
    {
        if (time - room_measured_at < AITuning.ECHO_INTERVAL_MS)
            return;
        room_measured_at = time;
        room_size = measureRoom(map, player.x, player.y);
    }

    public static double measureRoom(int[][] map, double x, double y)
    {
        double total = 0;
        for (int i = 0; i < AITuning.ECHO_RAYS; i++) {
            double angle = i * 2 * Math.PI / AITuning.ECHO_RAYS;
            total += Math.min(Combat.wallDepth(map, x, y, angle, 0), 64);
        }
        return total / AITuning.ECHO_RAYS;
    }

    // Echo delay for the current room in ms, or 0 for no echo (rooms of 4 tiles or less).
    public double echoDelayMs()
    {
        if (room_size <= AITuning.ECHO_MIN_ROOM)
            return 0;
        return 2 * room_size * AITuning.TILE_METERS / AITuning.SPEED_OF_SOUND * 1000;
    }

    // An enemy sound at (sx, sy).
    public void play(String file, double sx, double sy, AIContext ctx)
    {
        play(file, sx, sy, ctx, false);
    }

    // An enemy gunshot: placed like any sound, plus the room echo.
    public void playGunshot(String file, double sx, double sy, AIContext ctx)
    {
        play(file, sx, sy, ctx, true);
    }

    // The player's own gunshot: full volume, centered, plus the room echo.
    public void playOwnGunshot(String file, AIContext ctx)
    {
        if (ctx.volume <= 0)
            return;
        float gain = Sound.menuDb(ctx.volume);
        Sound.play(file, gain, 0);
        echo(file, gain, 0);
    }

    private void play(String file, double sx, double sy, AIContext ctx, boolean gunshot)
    {
        if (ctx.volume <= 0)
            return; // muted, skip the line of sight check too
        Placement p = place(ctx.map, ctx.player, sx, sy);
        if (p.audible == false)
            return;
        float gain = (float)(Sound.menuDb(ctx.volume) + p.gain_db);
        if (gain < AITuning.AUDIO_MIN_DB)
            return;
        Sound.play(file, gain, (float)p.pan);
        if (gunshot)
            echo(file, gain, (float)p.pan);
    }

    private void echo(String file, float gain, float pan)
    {
        double delay = echoDelayMs();
        if (delay > 0)
            Sound.playDelayed(file, (float)(gain - AITuning.ECHO_DB), pan, Math.round(delay));
    }

    // BFS from the source tile through open tiles, up to AUDIO_MAX_STEPS. Returns the steps to the
    // target tile, or -1 if it isn't reached. Leaves the step counts in place for stepsAt().
    private int walkingSteps(int[][] map, int sx, int sy, int tx, int ty)
    {
        height = map.length;
        width = 0;
        for (int[] row : map)
            width = Math.max(width, row.length);
        int n = width * height;
        if (steps.length < n) {
            steps = new int[n];
            queue = new int[n];
        }
        java.util.Arrays.fill(steps, 0, n, -1);
        if (!open(map, sx, sy))
            return -1;
        int head = 0, tail = 0;
        int start = sy * width + sx;
        steps[start] = 0;
        queue[tail++] = start;
        int[][] dirs = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };
        while (head < tail) {
            int cur = queue[head++];
            if (steps[cur] >= AITuning.AUDIO_MAX_STEPS)
                continue;
            int cx = cur % width, cy = cur / width;
            for (int[] d : dirs) {
                int nx = cx + d[0], ny = cy + d[1];
                if (!open(map, nx, ny))
                    continue;
                int ni = ny * width + nx;
                if (steps[ni] >= 0)
                    continue;
                steps[ni] = steps[cur] + 1;
                queue[tail++] = ni;
            }
        }
        return stepsAt(tx, ty);
    }

    private int stepsAt(int x, int y)
    {
        if (x < 0 || y < 0 || x >= width || y >= height)
            return -1;
        return steps[y * width + x];
    }

    private static boolean open(int[][] map, int x, int y)
    {
        return y >= 0 && y < map.length && x >= 0 && x < map[y].length && map[y][x] == 0;
    }
}

import java.util.ArrayList;

/*
 * Sound spreads with a BFS through open tiles, so it goes around corners but not through walls.
 * Enemies on the reached tiles hear it (ambushers don't). Sounds get delivered at the start of the
 * next frame so the enemy update order doesn't matter.
 */
public class SoundMap
{
    private static class Event
    {
        final double x, y;
        final int loudness;
        final Enemy source; // the enemy that made it (doesn't hear itself), or null

        Event(double x, double y, int loudness, Enemy source)
        {
            this.x = x;
            this.y = y;
            this.loudness = loudness;
            this.source = source;
        }
    }

    private final ArrayList<Event> pending = new ArrayList<Event>();

    // Flood state, reused across fills. steps[i] is valid only when gen[i] == generation.
    private int[] steps = new int[0];
    private int[] gen = new int[0];
    private int[] queue = new int[0];
    private int generation = 0;
    private int width, height;

    // The last flood, for tests and the F4 overlay: tile index -> steps, or -1 if not reached.
    public int last_source_x = -1, last_source_y = -1, last_loudness = 0;

    public void emit(double x, double y, int loudness, Enemy source)
    {
        pending.add(new Event(x, y, loudness, source));
    }

    public int pendingCount()
    {
        return pending.size();
    }

    // Deliver everything queued since the last call. Returns how many enemies heard something.
    public int deliver(AIContext ctx)
    {
        int heard = 0;
        ArrayList<Event> events = new ArrayList<Event>(pending);
        pending.clear();
        for (Event ev : events) {
            flood(ctx.map, (int)ev.x, (int)ev.y, ev.loudness);
            for (Enemy e : ctx.enemies) {
                if (e == ev.source || e.dead || e.ambush || e.can_see_player)
                    continue;
                if (reached((int)e.x, (int)e.y) >= 0) {
                    e.hear(ev.x, ev.y);
                    heard++;
                }
            }
        }
        return heard;
    }

    // Steps from the last flood's source to tile (x, y), or -1 if the sound didn't get there.
    public int reached(int x, int y)
    {
        if (x < 0 || y < 0 || x >= width || y >= height)
            return -1;
        int i = y * width + x;
        return gen[i] == generation ? steps[i] : -1;
    }

    public void flood(int[][] map, int sx, int sy, int loudness)
    {
        height = map.length;
        width = 0;
        for (int[] row : map)
            width = Math.max(width, row.length);
        int n = width * height;
        if (steps.length < n) {
            steps = new int[n];
            gen = new int[n];
            queue = new int[n];
        }
        generation++;
        last_source_x = sx;
        last_source_y = sy;
        last_loudness = loudness;
        if (!open(map, sx, sy))
            return;

        int head = 0, tail = 0;
        int start = sy * width + sx;
        gen[start] = generation;
        steps[start] = 0;
        queue[tail++] = start;
        while (head < tail) {
            int cur = queue[head++];
            int cx = cur % width, cy = cur / width;
            if (steps[cur] >= loudness)
                continue;
            int[][] dirs = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };
            for (int[] d : dirs) {
                int nx = cx + d[0], ny = cy + d[1];
                if (!open(map, nx, ny))
                    continue;
                int ni = ny * width + nx;
                if (gen[ni] == generation)
                    continue;
                gen[ni] = generation;
                steps[ni] = steps[cur] + 1;
                queue[tail++] = ni;
            }
        }
    }

    private static boolean open(int[][] map, int x, int y)
    {
        return y >= 0 && y < map.length && x >= 0 && x < map[y].length && map[y][x] == 0;
    }
}

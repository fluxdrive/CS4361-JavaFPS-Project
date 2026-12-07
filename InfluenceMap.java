/*
 * Danger, cover and flank grids around where a squad thinks the player is. Updated twice a second.
 *   danger: tiles the player can see, higher when closer
 *   cover:  hidden tiles next to a wall, 3-8 tiles from the player
 *   flank:  visible tiles 3-8 tiles away, off to the player's side or behind
 */
public class InfluenceMap
{
    public float[][] danger = new float[0][0];
    public float[][] cover = new float[0][0];
    public float[][] flank = new float[0][0];
    public double source_x, source_y;     // the player position the maps were computed from
    private double computed_at = Double.NEGATIVE_INFINITY;
    public int recomputes = 0;

    // Recomputes if older than INFLUENCE_INTERVAL_MS, so it's cheap to call every frame.
    public void refresh(AIContext ctx, double px, double py)
    {
        if (ctx.time - computed_at < AITuning.INFLUENCE_INTERVAL_MS && danger.length == ctx.map.length)
            return;
        recompute(ctx, px, py);
    }

    public void recompute(AIContext ctx)
    {
        recompute(ctx, ctx.knownPlayerX(), ctx.knownPlayerY());
    }

    public void recompute(AIContext ctx, double px, double py)
    {
        computed_at = ctx.time;
        recomputes++;
        int[][] map = ctx.map;
        int h = map.length;
        int w = 0;
        for (int[] row : map)
            w = Math.max(w, row.length);
        if (danger.length != h || (h > 0 && danger[0].length != w)) {
            danger = new float[h][w];
            cover = new float[h][w];
            flank = new float[h][w];
        }
        source_x = px;
        source_y = py;
        double facing = ctx.player.angle;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                danger[y][x] = 0;
                cover[y][x] = 0;
                flank[y][x] = 0;
                if (x >= map[y].length || map[y][x] != 0)
                    continue;
                double cx = x + 0.5, cy = y + 0.5;
                double dx = cx - px, dy = cy - py;
                double d = Math.sqrt(dx * dx + dy * dy);
                boolean seen = LineOfSight.clear(map, px, py, cx, cy);
                double band = 1.0 - Math.abs(d - AITuning.COVER_IDEAL_DISTANCE) / AITuning.COVER_IDEAL_DISTANCE;
                boolean in_band = d >= AITuning.COVER_MIN_DISTANCE && d <= AITuning.COVER_MAX_DISTANCE;
                if (seen) {
                    danger[y][x] = (float)Math.max(0, 1.0 - d / AITuning.DANGER_RANGE);
                    if (in_band) {
                        double angle = Math.toDegrees(Math.abs(Enemy.angleDifference(Math.atan2(dy, dx), facing)));
                        if (angle > 90)
                            flank[y][x] = (float)((angle / 180.0) * band);
                    }
                } else if (in_band) {
                    int walls = wall(map, x + 1, y) + wall(map, x - 1, y) + wall(map, x, y + 1) + wall(map, x, y - 1);
                    if (walls > 0)
                        cover[y][x] = (float)((walls / 4.0) * band);
                }
            }
        }
    }

    public float at(float[][] grid, double x, double y)
    {
        int tx = (int)x, ty = (int)y;
        if (ty < 0 || ty >= grid.length || tx < 0 || tx >= grid[ty].length)
            return 0;
        return grid[ty][tx];
    }

    private static int wall(int[][] map, int x, int y)
    {
        if (y < 0 || y >= map.length || x < 0 || x >= map[y].length)
            return 1;
        return map[y][x] != 0 ? 1 : 0;
    }
}

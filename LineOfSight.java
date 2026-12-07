/*
 * Grid line of sight using DDA, like the renderer's wall rays. Any non-zero tile blocks.
 * At an exact corner it steps one axis first so it can't squeeze between two diagonal walls.
 */
public class LineOfSight
{
    public static boolean clear(int[][] walls, double x0, double y0, double x1, double y1)
    {
        int tx = (int)Math.floor(x0);
        int ty = (int)Math.floor(y0);
        int end_x = (int)Math.floor(x1);
        int end_y = (int)Math.floor(y1);

        double dx = x1 - x0;
        double dy = y1 - y0;
        int step_x = dx > 0 ? 1 : -1;
        int step_y = dy > 0 ? 1 : -1;

        // t is the fraction of the segment travelled (0 at the start, 1 at the end).
        double t_delta_x = dx == 0 ? 1e30 : Math.abs(1.0 / dx);
        double t_delta_y = dy == 0 ? 1e30 : Math.abs(1.0 / dy);
        double t_max_x = dx == 0 ? 1e30 : (dx > 0 ? tx + 1 - x0 : x0 - tx) * t_delta_x;
        double t_max_y = dy == 0 ? 1e30 : (dy > 0 ? ty + 1 - y0 : y0 - ty) * t_delta_y;

        while (tx != end_x || ty != end_y) {
            double t;
            if (t_max_x < t_max_y) {
                t = t_max_x;
                t_max_x += t_delta_x;
                tx += step_x;
            } else {
                t = t_max_y;
                t_max_y += t_delta_y;
                ty += step_y;
            }
            if (t > 1)
                return true;              // stepped past the end point
            if (isSolid(walls, tx, ty))
                return false;             // wall in the way
        }
        return true;
    }

    private static boolean isSolid(int[][] walls, int x, int y)
    {
        if (y < 0 || y >= walls.length || x < 0 || x >= walls[y].length)
            return true;
        return walls[y][x] != 0;
    }
}

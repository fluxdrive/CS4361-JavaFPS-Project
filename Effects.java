import java.util.ArrayList;
import java.util.Iterator;

/*
 * Impact puffs: smoke where a shot hits a wall, blood where it hits an enemy. 3 frames, PUFF_MS long.
 */
public class Effects
{
    public static class Puff
    {
        public final double x, y, born;
        public final boolean blood;

        Puff(double x, double y, double born, boolean blood)
        {
            this.x = x;
            this.y = y;
            this.born = born;
            this.blood = blood;
        }

        // 0, 1 or 2 by age.
        public int frame(double time)
        {
            return Math.max(0, Math.min(2, (int)(3 * (time - born) / AITuning.PUFF_MS)));
        }
    }

    public final ArrayList<Puff> puffs = new ArrayList<Puff>();

    public void add(double x, double y, boolean blood, double time)
    {
        if (puffs.size() >= AITuning.PUFF_MAX)
            puffs.remove(0);
        puffs.add(new Puff(x, y, time, blood));
    }

    // Drops puffs older than PUFF_MS.
    public void update(double time)
    {
        for (Iterator<Puff> it = puffs.iterator(); it.hasNext(); )
            if (time - it.next().born >= AITuning.PUFF_MS)
                it.remove();
    }

    public void clear()
    {
        puffs.clear();
    }

    // Where a ray hits the first wall, or null if it leaves the map or goes past 64 tiles.
    public static double[] wallPoint(int[][] walls, double x, double y, double angle)
    {
        double dir_x = Math.cos(angle), dir_y = Math.sin(angle);
        int tx = (int)Math.floor(x), ty = (int)Math.floor(y);
        int step_x = dir_x > 0 ? 1 : -1, step_y = dir_y > 0 ? 1 : -1;
        double t_delta_x = dir_x == 0 ? 1e30 : Math.abs(1.0 / dir_x);
        double t_delta_y = dir_y == 0 ? 1e30 : Math.abs(1.0 / dir_y);
        double t_max_x = dir_x == 0 ? 1e30 : (dir_x > 0 ? tx + 1 - x : x - tx) * t_delta_x;
        double t_max_y = dir_y == 0 ? 1e30 : (dir_y > 0 ? ty + 1 - y : y - ty) * t_delta_y;
        for (int i = 0; i < 256; i++) {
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
            if (ty < 0 || ty >= walls.length || tx < 0 || tx >= walls[ty].length)
                return null;
            if (walls[ty][tx] != 0)
                return t > 64 ? null : new double[] { x + dir_x * t, y + dir_y * t };
        }
        return null;
    }
}

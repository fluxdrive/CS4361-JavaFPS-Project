import java.util.ArrayList;

/*
 * A* on the tile grid. 8 directions, no cutting wall corners, octile heuristic. Can add a danger cost per
 * tile so paths avoid what the player can see. Keeps a reference to the live map so opened doors just work.
 */
public class NavGrid
{
    private final int[][] walls;
    private final int width;
    private final int height;

    // Per-tile search state, indexed by y * width + x. Only valid when its generation matches.
    private final double[] g_score;
    private final int[] parent;
    private final int[] visited_gen;
    private final int[] closed_gen;
    private int generation = 0;

    // Binary min-heap of (tile, f). A tile can be pushed again when a cheaper route shows up; the old
    // copy gets skipped when it's popped.
    private int[] heap;
    private double[] heap_key;
    private int heap_size;

    // Cost of the last path found (tiles, including danger).
    public double last_path_cost = 0;
    // Searches run this frame (F3 overlay).
    public int searches = 0;

    private static final int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 };
    private static final int[] DY = { 0, 0, 1, -1, 1, -1, 1, -1 };

    public NavGrid(int[][] walls)
    {
        this.walls = walls;
        this.height = walls.length;
        int w = 0;
        for (int[] row : walls)
            w = Math.max(w, row.length);
        this.width = w;

        int n = width * height;
        g_score = new double[n];
        parent = new int[n];
        visited_gen = new int[n];
        closed_gen = new int[n];
        heap = new int[n * 2 + 16];
        heap_key = new double[n * 2 + 16];
    }

    public int getWidth()
    {
        return width;
    }

    public int getHeight()
    {
        return height;
    }

    public boolean isOpen(int x, int y)
    {
        if (y < 0 || y >= height || x < 0 || x >= walls[y].length)
            return false;
        return walls[y][x] == 0;
    }

    // Shortest path from tile (sx, sy) to tile (gx, gy), as tile centers, not including the start tile.
    // Start == goal gives a one-element list (the goal center). An empty list means unreachable.
    public ArrayList<double[]> findPath(int sx, int sy, int gx, int gy)
    {
        return findPath(sx, sy, gx, gy, null, 0);
    }

    public ArrayList<double[]> findPath(int sx, int sy, int gx, int gy, float[][] danger, double danger_weight)
    {
        searches++;
        ArrayList<double[]> path = new ArrayList<double[]>();
        last_path_cost = 0;

        // The goal must be open. The start may not be (an enemy pushed against a wall corner can
        // report a solid tile); we still search from it so it can walk back out.
        if (!isOpen(gx, gy) || sy < 0 || sy >= height || sx < 0 || sx >= width)
            return path;

        generation++;
        if (generation == Integer.MAX_VALUE) { // basically never happens
            java.util.Arrays.fill(visited_gen, 0);
            java.util.Arrays.fill(closed_gen, 0);
            generation = 1;
        }
        heap_size = 0;

        int start = sy * width + sx;
        int goal = gy * width + gx;
        visited_gen[start] = generation;
        g_score[start] = 0;
        parent[start] = -1;
        push(start, octile(sx, sy, gx, gy));

        while (heap_size > 0) {
            int current = pop();
            if (closed_gen[current] == generation)
                continue; // stale duplicate
            closed_gen[current] = generation;

            if (current == goal) {
                last_path_cost = g_score[goal];
                buildPath(goal, start, path);
                return path;
            }

            int cx = current % width;
            int cy = current / width;
            for (int i = 0; i < 8; i++) {
                int nx = cx + DX[i];
                int ny = cy + DY[i];
                if (!isOpen(nx, ny))
                    continue;

                boolean diagonal = DX[i] != 0 && DY[i] != 0;
                // No corner cutting: both straight neighbors must be open for a diagonal.
                if (diagonal && (!isOpen(cx + DX[i], cy) || !isOpen(cx, cy + DY[i])))
                    continue;

                int next = ny * width + nx;
                if (closed_gen[next] == generation)
                    continue;

                double step = diagonal ? AITuning.DIAGONAL_COST : 1.0;
                if (danger != null && danger_weight != 0)
                    step += danger_weight * danger[ny][nx];
                double g = g_score[current] + step;

                if (visited_gen[next] != generation || g < g_score[next]) {
                    visited_gen[next] = generation;
                    g_score[next] = g;
                    parent[next] = current;
                    push(next, g + octile(nx, ny, gx, gy));
                }
            }
        }

        return path; // unreachable
    }

    // Dijkstra flood from (sx, sy). Afterwards costTo(x, y) gives the path cost to any tile. Cheaper than
    // running A* to each candidate when picking the first reachable tile.
    public void floodFrom(int sx, int sy, float[][] danger, double danger_weight)
    {
        searches++;
        generation++;
        if (generation == Integer.MAX_VALUE) {
            java.util.Arrays.fill(visited_gen, 0);
            java.util.Arrays.fill(closed_gen, 0);
            generation = 1;
        }
        flood_generation = generation;
        heap_size = 0;
        if (sy < 0 || sy >= height || sx < 0 || sx >= width)
            return;
        int start = sy * width + sx;
        visited_gen[start] = generation;
        g_score[start] = 0;
        push(start, 0);
        while (heap_size > 0) {
            int current = pop();
            if (closed_gen[current] == generation)
                continue;
            closed_gen[current] = generation;
            int cx = current % width;
            int cy = current / width;
            for (int i = 0; i < 8; i++) {
                int nx = cx + DX[i];
                int ny = cy + DY[i];
                if (!isOpen(nx, ny))
                    continue;
                boolean diagonal = DX[i] != 0 && DY[i] != 0;
                if (diagonal && (!isOpen(cx + DX[i], cy) || !isOpen(cx, cy + DY[i])))
                    continue;
                int next = ny * width + nx;
                if (closed_gen[next] == generation)
                    continue;
                double step = diagonal ? AITuning.DIAGONAL_COST : 1.0;
                if (danger != null && danger_weight != 0)
                    step += danger_weight * danger[ny][nx];
                double g = g_score[current] + step;
                if (visited_gen[next] != generation || g < g_score[next]) {
                    visited_gen[next] = generation;
                    g_score[next] = g;
                    push(next, g);
                }
            }
        }
    }

    // Path cost to (x, y) from the last floodFrom(), or infinity if unreachable or another search ran since.
    public double costTo(int x, int y)
    {
        if (y < 0 || y >= height || x < 0 || x >= width || flood_generation != generation)
            return Double.POSITIVE_INFINITY;
        int t = y * width + x;
        return closed_gen[t] == generation ? g_score[t] : Double.POSITIVE_INFINITY;
    }

    private int flood_generation = -1;

    private void buildPath(int goal, int start, ArrayList<double[]> path)
    {
        if (goal == start) {
            path.add(new double[] { goal % width + 0.5, goal / width + 0.5 });
            return;
        }
        for (int t = goal; t != start; t = parent[t])
            path.add(new double[] { t % width + 0.5, t / width + 0.5 });
        java.util.Collections.reverse(path);
    }

    // Octile distance: exact cost on an empty 8-connected grid, so it never overestimates.
    private static double octile(int x0, int y0, int x1, int y1)
    {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        return Math.max(dx, dy) + (AITuning.DIAGONAL_COST - 1.0) * Math.min(dx, dy);
    }

    // Heap helpers
    private void push(int node, double key)
    {
        if (heap_size == heap.length) {
            heap = java.util.Arrays.copyOf(heap, heap.length * 2);
            heap_key = java.util.Arrays.copyOf(heap_key, heap_key.length * 2);
        }
        int i = heap_size++;
        heap[i] = node;
        heap_key[i] = key;
        while (i > 0) {
            int p = (i - 1) / 2;
            if (heap_key[p] <= heap_key[i])
                break;
            swap(p, i);
            i = p;
        }
    }
    
    private int pop()
    {
        int top = heap[0];
        heap_size--;
        heap[0] = heap[heap_size];
        heap_key[0] = heap_key[heap_size];
        int i = 0;
        while (true) {
            int l = 2 * i + 1;
            int r = l + 1;
            int smallest = i;
            if (l < heap_size && heap_key[l] < heap_key[smallest])
                smallest = l;
            if (r < heap_size && heap_key[r] < heap_key[smallest])
                smallest = r;
            if (smallest == i)
                break;
            swap(smallest, i);
            i = smallest;
        }
        return top;
    }
    
    private void swap(int a, int b)
    {
        int t = heap[a]; heap[a] = heap[b]; heap[b] = t;
        double k = heap_key[a]; heap_key[a] = heap_key[b]; heap_key[b] = k;
    }
}

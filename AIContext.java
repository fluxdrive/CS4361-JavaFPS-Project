import java.util.ArrayList;
import java.util.Random;

/*
 * Everything the AI needs each tick, passed around as one object.
 */
public class AIContext
{
    public int[][] map;
    public Player player;
    public ArrayList<Enemy> enemies;
    public NavGrid nav;
    public TokenPool tokens;
    public SoundMap sound = new SoundMap();
    public InfluenceMap influence = new InfluenceMap();
    public Item[] items = new Item[0]; // the level's items (enemies take health packs from the same array)
    public java.util.List<Squad> squads = new java.util.ArrayList<Squad>();
    public AudioTracer audio = new AudioTracer();
    public Effects effects = new Effects();  // impact puffs
    public AIStats stats = new AIStats();

    // Boss summon: tiles in the boss room it can summon to, and enemies waiting to be added.
    // New enemies get added at the start of the next frame so the list isn't changed mid-loop.
    public ArrayList<double[]> summon_points = new ArrayList<double[]>();
    private ArrayList<Enemy> spawn_queue = new ArrayList<Enemy>();
    public Random random;
    public double time;                           // ms since the level started
    public int volume;                            // sound volume from the menu, 0..10
    public int replans_left = Integer.MAX_VALUE;  // replans left this frame

    // Freshest sighting by any enemy, used by enemies without a squad (tests).
    // Before anyone sees the player, the influence maps use the real position.
    public double last_known_x, last_known_y;
    public boolean player_ever_seen = false;

    public AIContext(int[][] map, Player player, ArrayList<Enemy> enemies, Random random)
    {
        this.map = map;
        this.player = player;
        this.enemies = enemies;
        this.nav = new NavGrid(map);
        this.tokens = new TokenPool(AITuning.TOKENS_RANGED);
        this.random = random;
        this.time = 0;
        this.volume = 0;
    }
    
    // Call once per frame before updating enemies: delivers sounds, updates squads and resets
    // the replan budget.
    public void beginFrame()
    {
        replans_left = AITuning.REPLANS_PER_FRAME;
        enemies.addAll(spawn_queue);
        spawn_queue.clear();
        audio.update(map, player, time);
        sound.deliver(this);
        for (Squad s : squads)
            s.update(this); // roles every 500 ms
    }

    // Boss room = every open tile reachable from the boss spawn with doors closed. Spawn points inside it
    // are used for summons first.
    public void setBossRoom(double boss_x, double boss_y, double[][] spawns)
    {
        summon_points.clear();
        int h = map.length, w = map[0].length;
        boolean[][] room = new boolean[h][w];
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<int[]>();
        int bx = (int)boss_x, by = (int)boss_y;
        if (!nav.isOpen(bx, by))
            return;
        room[by][bx] = true;
        queue.add(new int[] { bx, by });
        ArrayList<double[]> tiles = new ArrayList<double[]>();
        while (!queue.isEmpty()) {
            int[] t = queue.poll();
            tiles.add(new double[] { t[0] + 0.5, t[1] + 0.5, 1 });
            int[][] dirs = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };
            for (int[] d : dirs) {
                int nx = t[0] + d[0], ny = t[1] + d[1];
                if (nav.isOpen(nx, ny) && !room[ny][nx]) {
                    room[ny][nx] = true;
                    queue.add(new int[] { nx, ny });
                }
            }
        }
        if (spawns != null)
            for (double[] sp : spawns)
                if (room[(int)sp[1]][(int)sp[0]] && !((int)sp[0] == bx && (int)sp[1] == by))
                    summon_points.add(new double[] { sp[0], sp[1], 0 }); // 0 = spawn point
        summon_points.addAll(tiles);
    }

    // Summons SUMMON_COUNT Grunts at the room tiles farthest from the player. They join the boss's squad,
    // already alerted, on the next frame.
    public ArrayList<Enemy> summon(Enemy boss)
    {
        ArrayList<double[]> ranked = new ArrayList<double[]>(summon_points);
        ranked.sort((a, b) -> {
            if (a[2] != b[2])
                return Double.compare(a[2], b[2]);
            return Double.compare(Math.hypot(b[0] - player.x, b[1] - player.y), Math.hypot(a[0] - player.x, a[1] - player.y));
        });
        ArrayList<Enemy> made = new ArrayList<Enemy>();
        for (double[] pt : ranked) {
            if (made.size() >= AITuning.SUMMON_COUNT)
                break;
            if (Math.hypot(pt[0] - player.x, pt[1] - player.y) < AITuning.SUMMON_MIN_PLAYER_DISTANCE)
                continue;
            boolean taken = false;
            for (Enemy other : enemies)
                if (!other.dead && Math.hypot(other.x - pt[0], other.y - pt[1]) < 1)
                    taken = true;
            for (Enemy other : made)
                if (Math.hypot(other.x - pt[0], other.y - pt[1]) < 1)
                    taken = true;
            if (taken)
                continue;
            Enemy g = new Enemy(Archetype.GRUNT, pt[0], pt[1], Math.atan2(player.y - pt[1], player.x - pt[0]));
            g.alerted = true;
            g.last_seen_x = player.x;
            g.last_seen_y = player.y;
            g.time_since_seen = 0;
            g.called_allies = true;   // the boss already called them
            if (boss.squad != null) {
                g.squad = boss.squad;
                boss.squad.members.add(g);
            }
            made.add(g);
        }
        spawn_queue.addAll(made);
        return made;
    }

    public void playerSeen(double x, double y)
    {
        last_known_x = x;
        last_known_y = y;
        player_ever_seen = true;
    }

    public double knownPlayerX()
    {
        return player_ever_seen ? last_known_x : player.x;
    }

    public double knownPlayerY()
    {
        return player_ever_seen ? last_known_y : player.y;
    }
}

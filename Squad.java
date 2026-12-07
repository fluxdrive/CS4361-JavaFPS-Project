import java.util.ArrayList;
import java.util.List;

/*
 * Enemies that spawn close together (by walking distance) fight as a squad. They share the last place
 * anyone saw the player and one set of influence maps. The first Grunt is the leader; if it dies everyone
 * loses morale. Every 500 ms, once 2+ members are alerted, one becomes the suppressor and up to two flank.
 */
public class Squad
{
    public enum Role { NONE, SUPPRESSOR, FLANKER }

    public final int id;
    public final List<Enemy> members = new ArrayList<Enemy>();
    public Enemy leader;                 // first Grunt, or null

    // Blackboard
    public double last_known_x, last_known_y;
    public double seen_at = Double.NEGATIVE_INFINITY; // ctx.time of the freshest sighting
    public double pinned_until = Double.NEGATIVE_INFINITY;

    public final InfluenceMap influence = new InfluenceMap();
    private double roles_at = Double.NEGATIVE_INFINITY;

    public Squad(int id)
    {
        this.id = id;
    }

    public boolean hasSighting()
    {
        return seen_at > Double.NEGATIVE_INFINITY;
    }

    public void playerSeen(double x, double y, double time)
    {
        last_known_x = x;
        last_known_y = y;
        seen_at = time;
    }

    public boolean playerPinned(AIContext ctx)
    {
        return ctx.time < pinned_until;
    }

    // Where this squad thinks the player is (its freshest sighting, else the real position).
    public double knownX(AIContext ctx)
    {
        return hasSighting() ? last_known_x : ctx.player.x;
    }

    public double knownY(AIContext ctx)
    {
        return hasSighting() ? last_known_y : ctx.player.y;
    }

    public InfluenceMap influence(AIContext ctx)
    {
        influence.refresh(ctx, knownX(ctx), knownY(ctx));
        return influence;
    }

    public int alertedCount()
    {
        int n = 0;
        for (Enemy e : members)
            if (!e.dead && e.isAlertedNow())
                n++;
        return n;
    }

    // Every ROLES_INTERVAL_MS: pick the suppressor and flankers among alerted members.
    public void update(AIContext ctx)
    {
        if (roles_at == Double.NEGATIVE_INFINITY) // spread squads over different frames
            roles_at = ctx.time - AITuning.ROLES_INTERVAL_MS + (id * 97) % AITuning.ROLES_INTERVAL_MS;
        if (ctx.time - roles_at < AITuning.ROLES_INTERVAL_MS)
            return;
        roles_at = ctx.time;
        for (Enemy e : members)
            e.role = Role.NONE;
        if (alertedCount() < 2)
            return;

        Enemy suppressor = null;
        for (Enemy e : members) {
            if (e.dead || e.broken || e.type == Archetype.BOSS || !e.isAlertedNow() || !e.can_see_player)
                continue;
            if (suppressor == null || e.type.accuracy > suppressor.type.accuracy)
                suppressor = e;
        }
        if (suppressor != null)
            suppressor.role = Role.SUPPRESSOR;

        // Flankers: the two with the cheapest path to a good flank tile.
        Enemy first = null, second = null;
        double first_cost = Double.POSITIVE_INFINITY, second_cost = Double.POSITIVE_INFINITY;
        InfluenceMap map = influence(ctx);
        for (Enemy e : members) {
            if (e.dead || e.broken || e == suppressor || e.type == Archetype.BOSS || e.ambush || !e.isAlertedNow())
                continue;
            double[] t = Actions.bestTile(e, ctx, map.flank, knownX(ctx), knownY(ctx), AITuning.FLANK_MAX_DISTANCE, true);
            if (t == null)
                continue;
            if (t[2] < first_cost) {
                second = first; second_cost = first_cost;
                first = e; first_cost = t[2];
            } else if (t[2] < second_cost) {
                second = e; second_cost = t[2];
            }
        }
        if (first != null)
            first.role = Role.FLANKER;
        if (second != null)
            second.role = Role.FLANKER;
    }

    // Build squads from the spawned enemies (call once per level, after the map is loaded).
    public static List<Squad> form(List<Enemy> enemies, NavGrid nav)
    {
        int n = enemies.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++)
            parent[i] = i;
        for (int i = 0; i < n; i++) {
            Enemy a = enemies.get(i);
            for (int j = i + 1; j < n; j++) {
                Enemy b = enemies.get(j);
                if (Math.hypot(a.x - b.x, a.y - b.y) > AITuning.SQUAD_LINK_DISTANCE)
                    continue; // can't be within 6 walking tiles
                if (nav.findPath((int)a.x, (int)a.y, (int)b.x, (int)b.y).isEmpty())
                    continue;
                if (nav.last_path_cost <= AITuning.SQUAD_LINK_DISTANCE)
                    parent[find(parent, i)] = find(parent, j);
            }
        }
        List<Squad> squads = new ArrayList<Squad>();
        Squad[] by_root = new Squad[n];
        for (int i = 0; i < n; i++) {
            int root = find(parent, i);
            if (by_root[root] == null) {
                by_root[root] = new Squad(squads.size());
                squads.add(by_root[root]);
            }
            Squad s = by_root[root];
            Enemy e = enemies.get(i);
            s.members.add(e);
            e.squad = s;
            if (s.leader == null && e.type == Archetype.GRUNT)
                s.leader = e;
        }
        return squads;
    }

    private static int find(int[] parent, int i)
    {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}

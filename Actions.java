import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/*
 * Helpers the actions share, and the actions themselves. Actions don't store per-enemy state (that's on
 * Enemy), so every enemy shares one instance of each.
 */
public class Actions
{
    public static final AcquireToken ACQUIRE_TOKEN = new AcquireToken();
    public static final ShootPlayer SHOOT_PLAYER = new ShootPlayer();
    public static final MoveToAttackPosition MOVE_TO_ATTACK_POSITION = new MoveToAttackPosition();
    public static final FlankPlayer FLANK_PLAYER = new FlankPlayer();
    public static final Investigate INVESTIGATE = new Investigate();
    public static final AlertAllies ALERT_ALLIES = new AlertAllies();
    public static final TakeCover TAKE_COVER = new TakeCover();
    public static final Flee FLEE = new Flee();
    public static final PickUpHealth PICK_UP_HEALTH = new PickUpHealth();
    public static final AttackGrudge ATTACK_GRUDGE = new AttackGrudge();
    public static final SuppressFire SUPPRESS_FIRE = new SuppressFire();
    public static final Summon SUMMON = new Summon();
    public static final Idle IDLE = new Idle(); // runs when there's no plan, never planned

    public static final List<Action> ALL = Collections.unmodifiableList(Arrays.asList(
        ACQUIRE_TOKEN, SHOOT_PLAYER, MOVE_TO_ATTACK_POSITION, FLANK_PLAYER, INVESTIGATE,
        ALERT_ALLIES, TAKE_COVER, FLEE, PICK_UP_HEALTH, ATTACK_GRUDGE, SUPPRESS_FIRE,
        SUMMON
    ));

    // Everyone uses the same actions; archetypes change the costs and goal weights.
    public static List<Action> forEnemy(Enemy e)
    {
        return ALL;
    }

    // Same squad. Enemies without a squad (tests) count everyone.
    public static boolean sameSquad(Enemy a, Enemy b)
    {
        return a.squad == null || b.squad == null || a.squad == b.squad;
    }

    // The player is pinned by this enemy's squad's suppressor (PLAYER_PINNED).
    public static boolean pinned(Enemy e, AIContext ctx)
    {
        return e.squad != null && e.squad.playerPinned(ctx);
    }

    // The squad's influence maps, refreshed if needed.
    public static InfluenceMap influence(Enemy e, AIContext ctx)
    {
        if (e.squad != null)
            return e.squad.influence(ctx);
        ctx.influence.refresh(ctx, ctx.knownPlayerX(), ctx.knownPlayerY());
        return ctx.influence;
    }

    // Where the enemy's squad thinks the player is.
    public static double knownPlayerX(Enemy e, AIContext ctx)
    {
        return e.squad != null ? e.squad.knownX(ctx) : ctx.knownPlayerX();
    }

    public static double knownPlayerY(Enemy e, AIContext ctx)
    {
        return e.squad != null ? e.squad.knownY(ctx) : ctx.knownPlayerY();
    }

    // A* path length in tiles from the enemy to a point, or infinity if it can't get there.
    // Ambushers hold their spot: anything farther than AMBUSH_MAX_MOVE tiles counts as unreachable.
    public static double pathLength(Enemy e, AIContext ctx, double goal_x, double goal_y)
    {
        return pathLength(e, ctx, goal_x, goal_y, false);
    }

    // With avoid_danger, tiles the player can see cost extra so the path goes around the player's view.
    // The returned cost includes that extra.
    public static double pathLength(Enemy e, AIContext ctx, double goal_x, double goal_y, boolean avoid_danger)
    {
        ArrayList<double[]> p = avoid_danger
            ? ctx.nav.findPath((int)e.x, (int)e.y, (int)goal_x, (int)goal_y, influence(e, ctx).danger, AITuning.DANGER_PATH_WEIGHT)
            : ctx.nav.findPath((int)e.x, (int)e.y, (int)goal_x, (int)goal_y);
        if (p.isEmpty())
            return Double.POSITIVE_INFINITY;
        if (e.ambush && p.size() > AITuning.AMBUSH_MAX_MOVE)
            return Double.POSITIVE_INFINITY;
        return ctx.nav.last_path_cost;
    }

    // Best tile on an influence grid within `radius` of (cx, cy) that the enemy can reach.
    // Returns {x, y, path cost} or null. Only the top few candidates get a path check.
    public static double[] bestTile(Enemy e, AIContext ctx, float[][] grid, double cx, double cy, double radius, boolean avoid_danger)
    {
        return bestTile(e, ctx, grid, cx, cy, radius, avoid_danger, -1, -1);
    }

    // The same, never choosing tile (skip_x, skip_y).
    public static double[] bestTile(Enemy e, AIContext ctx, float[][] grid, double cx, double cy, double radius, boolean avoid_danger,
                                    int skip_x, int skip_y)
    {
        ArrayList<double[]> candidates = new ArrayList<double[]>();
        int r = (int)Math.ceil(radius);
        for (int ty = (int)cy - r; ty <= (int)cy + r; ty++) {
            if (ty < 0 || ty >= grid.length)
                continue;
            for (int tx = (int)cx - r; tx <= (int)cx + r; tx++) {
                if (tx < 0 || tx >= grid[ty].length || grid[ty][tx] <= 0 || (tx == skip_x && ty == skip_y))
                    continue;
                double dx = tx + 0.5 - cx, dy = ty + 0.5 - cy;
                if (dx * dx + dy * dy <= radius * radius)
                    candidates.add(new double[] { tx + 0.5, ty + 0.5, grid[ty][tx] });
            }
        }
        candidates.sort((a, b) -> Double.compare(b[2], a[2]));
        return firstReachable(e, ctx, candidates, avoid_danger);
    }

    // Flee target: far from the player, low danger, within FLEE_SEARCH_RADIUS. {x, y, path cost} or null.
    public static double[] fleeTile(Enemy e, AIContext ctx)
    {
        double px = knownPlayerX(e, ctx), py = knownPlayerY(e, ctx);
        double my_distance = Math.hypot(e.x - px, e.y - py);
        float[][] danger = influence(e, ctx).danger;
        ArrayList<double[]> candidates = new ArrayList<double[]>();
        int r = (int)Math.ceil(AITuning.FLEE_SEARCH_RADIUS);
        for (int ty = (int)e.y - r; ty <= (int)e.y + r; ty++) {
            for (int tx = (int)e.x - r; tx <= (int)e.x + r; tx++) {
                if (!ctx.nav.isOpen(tx, ty) || danger[ty][tx] > AITuning.FLEE_MAX_DANGER)
                    continue;
                double cx = tx + 0.5, cy = ty + 0.5;
                if (Math.hypot(cx - e.x, cy - e.y) > AITuning.FLEE_SEARCH_RADIUS)
                    continue;
                double from_player = Math.hypot(cx - px, cy - py);
                // Has to be an actual step away, or a cornered enemy "flees" to its own tile and stands there.
                if (from_player >= my_distance + AITuning.FLEE_MIN_STEP && Math.hypot(cx - e.x, cy - e.y) >= AITuning.FLEE_MIN_STEP)
                    candidates.add(new double[] { cx, cy, from_player });
            }
        }
        candidates.sort((a, b) -> Double.compare(b[2], a[2]));
        return firstReachable(e, ctx, candidates, true);
    }

    private static double[] firstReachable(Enemy e, AIContext ctx, ArrayList<double[]> ranked, boolean avoid_danger)
    {
        // One Dijkstra flood covers all the candidates. Ambushers still use A* so their move limit applies.
        if (!e.ambush && ranked.size() > 1) {
            if (avoid_danger)
                ctx.nav.floodFrom((int)e.x, (int)e.y, influence(e, ctx).danger, AITuning.DANGER_PATH_WEIGHT);
            else
                ctx.nav.floodFrom((int)e.x, (int)e.y, null, 0);
            for (int i = 0; i < ranked.size() && i < AITuning.TILE_CANDIDATES; i++) {
                double[] c = ranked.get(i);
                double length = ctx.nav.costTo((int)c[0], (int)c[1]);
                if (length < Double.POSITIVE_INFINITY)
                    return new double[] { c[0], c[1], length };
            }
            return null;
        }
        for (int i = 0; i < ranked.size() && i < AITuning.TILE_CANDIDATES; i++) {
            double[] c = ranked.get(i);
            double length = pathLength(e, ctx, c[0], c[1], avoid_danger);
            if (length < Double.POSITIVE_INFINITY)
                return new double[] { c[0], c[1], length };
        }
        return null;
    }

    // Costs can't go below the planner's cheapest action or the heuristic stops being admissible.
    public static double atLeastCheapest(double cost)
    {
        return Math.max(Planner.CHEAPEST_ACTION_COST, cost);
    }

    public static boolean arrived(Enemy e, double x, double y)
    {
        double dx = x - e.x;
        double dy = y - e.y;
        return dx * dx + dy * dy <= AITuning.ARRIVED_DISTANCE * AITuning.ARRIVED_DISTANCE;
    }

    // How close a Grunt or Skirmisher is willing to be: 5 tiles while the player holds a loaded shotgun.
    public static double keepAway(Enemy e, AIContext ctx)
    {
        boolean wary = e.type == Archetype.GRUNT || e.type == Archetype.SKIRMISHER;
        Player p = ctx.player;
        boolean shotgun_out = p.weapon == Weapon.SHOTGUN && p.has_shotgun && p.ammo > 0;
        return wary && shotgun_out ? AITuning.SHOTGUN_KEEP_AWAY : 0;
    }

    // In attack range and not closer than keepAway.
    public static boolean inGoodRange(Enemy e, AIContext ctx)
    {
        double distance = Math.hypot(ctx.player.x - e.x, ctx.player.y - e.y);
        return distance <= e.type.attack_range && distance >= keepAway(e, ctx);
    }

    // Nearest reachable tile the player can see, between min_range and attack range from them.
    // {x, y, path cost} or null.
    public static double[] attackTile(Enemy e, AIContext ctx, double min_range)
    {
        double px = knownPlayerX(e, ctx), py = knownPlayerY(e, ctx);
        float[][] danger = influence(e, ctx).danger;
        double range = e.type.attack_range;
        ArrayList<double[]> candidates = new ArrayList<double[]>();
        int r = (int)Math.ceil(range);
        for (int ty = (int)py - r; ty <= (int)py + r; ty++) {
            if (ty < 0 || ty >= danger.length)
                continue;
            for (int tx = (int)px - r; tx <= (int)px + r; tx++) {
                if (tx < 0 || tx >= danger[ty].length || danger[ty][tx] <= 0)
                    continue;
                double cx = tx + 0.5, cy = ty + 0.5;
                double d = Math.hypot(cx - px, cy - py);
                // A bit of margin so standing near the tile center still counts.
                if (d > range - AITuning.ATTACK_TILE_MARGIN || (min_range > 0 && d < min_range + AITuning.ATTACK_TILE_MARGIN))
                    continue;
                candidates.add(new double[] { cx, cy, Math.hypot(cx - e.x, cy - e.y) });
            }
        }
        candidates.sort((a, b) -> Double.compare(a[2], b[2])); // nearest to the enemy first
        return firstReachable(e, ctx, candidates, false);
    }

    // Nearest reachable tile in range that's on the player's screen with a clear line to them.
    // AcquireToken uses it to get back into view. {x, y, cost} or null.
    public static double[] viewTile(Enemy e, AIContext ctx)
    {
        Player p = ctx.player;
        double range = e.type.attack_range, min_range = keepAway(e, ctx);
        ArrayList<double[]> candidates = new ArrayList<double[]>();
        int r = (int)Math.ceil(Math.min(range, AITuning.VIEW_TILE_RADIUS + Math.hypot(p.x - e.x, p.y - e.y)));
        for (int ty = (int)p.y - r; ty <= (int)p.y + r; ty++) {
            for (int tx = (int)p.x - r; tx <= (int)p.x + r; tx++) {
                if (!ctx.nav.isOpen(tx, ty))
                    continue;
                double cx = tx + 0.5, cy = ty + 0.5;
                double d = Math.hypot(cx - p.x, cy - p.y);
                double from_enemy = Math.hypot(cx - e.x, cy - e.y);
                if (d > range - AITuning.ATTACK_TILE_MARGIN || d < min_range + AITuning.ATTACK_TILE_MARGIN || d < 1.5)
                    continue;
                if (from_enemy > AITuning.VIEW_TILE_RADIUS || !Combat.isOnScreen(p, cx, cy) || !LineOfSight.clear(ctx.map, cx, cy, p.x, p.y))
                    continue;
                candidates.add(new double[] { cx, cy, from_enemy });
            }
        }
        candidates.sort((a, b) -> Double.compare(a[2], b[2]));
        return firstReachable(e, ctx, candidates, false);
    }

    public static boolean inAttackRange(Enemy e, AIContext ctx)
    {
        double dx = ctx.player.x - e.x;
        double dy = ctx.player.y - e.y;
        return dx * dx + dy * dy <= e.type.attack_range * e.type.attack_range;
    }

    // Anyone in range this enemy could still call?
    public static boolean anyoneToCall(Enemy e, AIContext ctx)
    {
        for (Enemy ally : ctx.enemies) {
            if (ally == e || ally.dead || ally.ambush || ally.isAlertedNow() || !sameSquad(e, ally))
                continue;
            double dx = ally.x - e.x, dy = ally.y - e.y;
            if (dx * dx + dy * dy <= AITuning.ALERT_RADIUS * AITuning.ALERT_RADIUS)
                return true;
        }
        return false;
    }

    // The nearest untaken health pack within HEALTH_SEARCH_PATH path tiles (stored on the enemy), or null.
    public static Item findPack(Enemy e, AIContext ctx)
    {
        e.health_target = null;
        double best = Double.POSITIVE_INFINITY;
        for (Item item : ctx.items) {
            if (item.taken || item.type != Item.HEALTH)
                continue;
            if (Math.hypot(item.x - e.x, item.y - e.y) > AITuning.HEALTH_SEARCH_PATH)
                continue; // can't be within 8 path tiles if it's farther than 8 in a straight line
            double length = pathLength(e, ctx, item.x, item.y);
            if (length <= AITuning.HEALTH_SEARCH_PATH && length < best) {
                best = length;
                e.health_target = item;
            }
        }
        return e.health_target;
    }

    /*
     * Take an attack token. Waits facing the player until it can actually fire, then takes one, so nobody
     * holds a token without shooting. Fails if they run out, which usually makes the enemy flank instead.
     * If its last hit was from off-screen, it walks back into view first.
     */
    static class AcquireToken extends Action
    {
        public AcquireToken()
        {
            super("AcquireToken");
            pre_true = WorldState.PLAYER_VISIBLE | WorldState.IN_ATTACK_RANGE;
            eff_set = WorldState.HAS_TOKEN;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 0.5;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return e.type == Archetype.BOSS || ctx.tokens.canAcquire(e, ctx.player);
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (!e.can_see_player || !inAttackRange(e, ctx))
                return Status.FAILED;
            if (e.heldOffscreen(ctx)) {
                // Last hit was from off-screen, so walk somewhere on the player's screen first.
                // Re-picked twice a second since the player keeps turning.
                if (ctx.time - e.view_picked_at >= AITuning.VIEW_TILE_INTERVAL_MS) {
                    e.view_picked_at = ctx.time;
                    double[] t = viewTile(e, ctx);
                    e.view_x = t != null ? t[0] : e.x;
                    e.view_y = t != null ? t[1] : e.y;
                }
                if (!arrived(e, e.view_x, e.view_y) && e.goTo(e.view_x, e.view_y, dt, ctx))
                    return Status.RUNNING;
                e.facePlayer(ctx, dt);
                return Status.RUNNING;
            }
            e.facePlayer(ctx, dt);
            if (!e.readyToFire(ctx))
                return Status.RUNNING;
            if (e.type == Archetype.BOSS)
                return Status.DONE;
            return ctx.tokens.tryAcquire(e, ctx.player) ? Status.DONE : Status.FAILED;
        }
    }

    /*
     * Wind up (red tint) and fire one shot. Losing sight or the token during the wind-up cancels it.
     * TARGET_DOWN never actually becomes true, so it just replans and shoots again.
     */
    static class ShootPlayer extends Action
    {
        public ShootPlayer()
        {
            super("ShootPlayer");
            pre_true = WorldState.PLAYER_VISIBLE | WorldState.IN_ATTACK_RANGE | WorldState.HAS_TOKEN;
            eff_set = WorldState.TARGET_DOWN;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 1;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true; // the token and sight are checked every tick in update()
        }

        public void start(Enemy e, AIContext ctx)
        {
            e.startWindup();
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (!e.can_see_player || (!e.holds_token && e.type != Archetype.BOSS))
                return Status.FAILED;
            e.facePlayer(ctx, dt);
            if (e.windup_timer > 0)
                return Status.RUNNING;
            e.fire(ctx);
            return Status.DONE;
        }

        public void stop(Enemy e, AIContext ctx)
        {
            e.winding_up = false;
            ctx.tokens.release(e);
        }
    }

    /*
     * Get a shot: walk to the nearest tile that can see the player from attack range, or to where they
     * were last seen. Grunts and Skirmishers keep 5 tiles away from a loaded shotgun when they can.
     */
    static class MoveToAttackPosition extends Action
    {
        public MoveToAttackPosition()
        {
            super("MoveToAttackPosition");
            eff_set = WorldState.PLAYER_VISIBLE | WorldState.IN_ATTACK_RANGE;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            if (e.can_see_player == false) {
                // Lost them, so go to where they were last seen.
                e.attack_x = e.last_seen_x;
                e.attack_y = e.last_seen_y;
                e.attack_min_range = 0;
                return atLeastCheapest(pathLength(e, ctx, e.last_seen_x, e.last_seen_y) * e.type.move_cost);
            }
            double min = keepAway(e, ctx);
            double[] t = attackTile(e, ctx, min);
            if (t == null && min > 0) {
                min = 0;
                t = attackTile(e, ctx, 0);
            }
            if (t == null)
                return Double.POSITIVE_INFINITY;
            e.attack_x = t[0];
            e.attack_y = t[1];
            e.attack_min_range = min;
            return atLeastCheapest(t[2] * e.type.move_cost);
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true; // reachability is checked in cost()
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            double distance = Math.hypot(ctx.player.x - e.x, ctx.player.y - e.y);
            if (e.can_see_player && inAttackRange(e, ctx) && distance >= e.attack_min_range)
                return Status.DONE;
            double tx = e.attack_x - e.x, ty = e.attack_y - e.y;
            if (tx * tx + ty * ty <= AITuning.ARRIVE_DISTANCE * AITuning.ARRIVE_DISTANCE)
                return Status.FAILED; // got here and still no shot, replan
            return e.goTo(e.attack_x, e.attack_y, dt, ctx) ? Status.RUNNING : Status.FAILED;
        }
    }

    /*
     * Move to a flank tile from the flank grid, avoiding the player's view on the way. Allowed for flankers,
     * for anyone while the player is pinned, and for anyone who can't get a token.
     */
    static class FlankPlayer extends Action
    {
        public FlankPlayer()
        {
            super("FlankPlayer");
            eff_set = WorldState.IN_FLANK_POSITION | WorldState.PLAYER_VISIBLE | WorldState.IN_ATTACK_RANGE;
        }

        // Flankers, anyone while the player is pinned, or anyone with no free token.
        public boolean isValid(Enemy e, AIContext ctx)
        {
            if (e.type == Archetype.BOSS || e.holds_token)
                return false;
            return e.role == Squad.Role.FLANKER || pinned(e, ctx) || !ctx.tokens.canAcquire(e, ctx.player);
        }

        // Picks the target tile from the flank map and returns the danger-weighted cost.
        public double cost(Enemy e, AIContext ctx)
        {
            double[] t = bestTile(e, ctx, influence(e, ctx).flank, knownPlayerX(e, ctx), knownPlayerY(e, ctx),
                                          AITuning.FLANK_MAX_DISTANCE, true);
            if (t == null)
                return Double.POSITIVE_INFINITY;
            e.flank_x = t[0];
            e.flank_y = t[1];
            return atLeastCheapest(t[2] * e.type.move_cost);
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (arrived(e, e.flank_x, e.flank_y))
                return Status.DONE;
            return e.goTo(e.flank_x, e.flank_y, dt, ctx, true) ? Status.RUNNING : Status.FAILED;
        }
    }

    /*
     * Go check out the newest clue (a sound or the last sighting). Idle looks around once it gets there.
     */
    static class Investigate extends Action
    {
        public Investigate()
        {
            super("Investigate");
            pre_true = WorldState.ALERTED;
            eff_set = WorldState.AT_LAST_KNOWN_POS;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return atLeastCheapest(pathLength(e, ctx, e.knownX(), e.knownY()));
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true;
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (arrived(e, e.knownX(), e.knownY()))
                return Status.DONE;
            return e.goTo(e.knownX(), e.knownY(), dt, ctx) ? Status.RUNNING : Status.FAILED;
        }
    }

    /*
     * Call for help: plays the alert sound, stands still for 400 ms (a tell, and a chance to shoot it), then
     * tells squadmates within 10 tiles where the player is. Ambushers don't get called.
     */
    static class AlertAllies extends Action
    {
        public AlertAllies()
        {
            super("AlertAllies");
            pre_true = WorldState.PLAYER_VISIBLE;
            // Call first, then take a token. Never stand around holding one.
            pre_false = WorldState.ALLIES_ALERTED | WorldState.HAS_TOKEN;
            eff_set = WorldState.ALLIES_ALERTED;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 2 * e.type.alert_cost;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true;
        }

        public void start(Enemy e, AIContext ctx)
        {
            e.action_timer = AITuning.ALERT_PAUSE_MS;
            ctx.audio.play(AITuning.SOUND_ENEMY_ALERT, e.x, e.y, ctx);
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            e.facePlayer(ctx, dt);
            e.action_timer -= dt;
            if (e.action_timer > 0)
                return Status.RUNNING;
            e.called_allies = true;
            for (Enemy ally : ctx.enemies) {
                if (ally == e || ally.dead || ally.ambush || ally.can_see_player || !sameSquad(e, ally))
                    continue;
                double dx = ally.x - e.x, dy = ally.y - e.y;
                if (dx * dx + dy * dy <= AITuning.ALERT_RADIUS * AITuning.ALERT_RADIUS)
                    ally.hear(e.last_seen_x, e.last_seen_y);
            }
            return Status.DONE;
        }
    }

    /*
     * Get behind a wall. SAFE never becomes true, so it keeps re-picking cover as the player moves.
     * If the tile turns out to still be in view, it fails and skips that tile for COVER_REJECT_MS.
     */
    static class TakeCover extends Action
    {
        public TakeCover()
        {
            super("TakeCover");
            eff_set = WorldState.IN_COVER | WorldState.SAFE;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            boolean skip = ctx.time < e.rejected_cover_until;
            double[] target = bestTile(e, ctx, influence(e, ctx).cover, e.x, e.y, AITuning.COVER_SEARCH_RADIUS, true,
                                               skip ? e.rejected_cover_x : -1, skip ? e.rejected_cover_y : -1);
            if (target == null)
                return Double.POSITIVE_INFINITY;
            e.cover_x = target[0];
            e.cover_y = target[1];
            return atLeastCheapest(target[2] * e.type.cover_cost);
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (arrived(e, e.cover_x, e.cover_y)) {
                if (e.can_see_player == false)
                    return Status.DONE;
                e.rejected_cover_x = (int)e.cover_x;
                e.rejected_cover_y = (int)e.cover_y;
                e.rejected_cover_until = ctx.time + AITuning.COVER_REJECT_MS;
                return Status.FAILED;
            }
            return e.goTo(e.cover_x, e.cover_y, dt, ctx, true) ? Status.RUNNING : Status.FAILED;
        }
    }

    /*
     * Run away from the player, to a low-danger tile within 10 tiles.
     */
    static class Flee extends Action
    {
        public Flee()
        {
            super("Flee");
            eff_set = WorldState.SAFE;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            double[] target = fleeTile(e, ctx);
            if (target == null)
                return Double.POSITIVE_INFINITY;
            e.flee_x = target[0];
            e.flee_y = target[1];
            return atLeastCheapest(AITuning.FLEE_COST_FACTOR * target[2] * e.type.flee_cost);
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (arrived(e, e.flee_x, e.flee_y))
                return Status.DONE;
            return e.goTo(e.flee_x, e.flee_y, dt, ctx, true) ? Status.RUNNING : Status.FAILED;
        }
    }

    /*
     * Grab a health pack. Uses the same items as the player, so the player can lose a pack to an enemy.
     */
    static class PickUpHealth extends Action
    {
        public PickUpHealth()
        {
            super("PickUpHealth");
            pre_true = WorldState.HEALTH_AVAILABLE;
            eff_set = WorldState.HEALED;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return e.health_target != null && !e.health_target.taken;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            if (e.health_target == null || e.health_target.taken)
                return Double.POSITIVE_INFINITY;
            return atLeastCheapest(pathLength(e, ctx, e.health_target.x, e.health_target.y));
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            Item pack = e.health_target;
            double dx = pack.x - e.x, dy = pack.y - e.y;
            if (dx * dx + dy * dy <= 0.5 * 0.5) {
                pack.taken = true;
                e.health = Math.min(e.max_health, e.health + AITuning.HEAL_AMOUNT);
                ctx.audio.play("pickup.wav", e.x, e.y, ctx);
                return Status.DONE;
            }
            return e.goTo(pack.x, pack.y, dt, ctx) ? Status.RUNNING : Status.FAILED;
        }
    }

    /*
     * Infighting: go after the enemy (different type) that shot it, while the grudge lasts (6 s).
     */
    static class AttackGrudge extends Action
    {
        public AttackGrudge()
        {
            super("AttackGrudge");
            eff_set = WorldState.GRUDGE_TARGET_DOWN;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return e.grudge != null && !e.grudge.dead;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 1;
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            Enemy target = e.grudge;
            double dx = target.x - e.x, dy = target.y - e.y;
            double distance = Math.sqrt(dx * dx + dy * dy);
            boolean clear = LineOfSight.clear(ctx.map, e.x, e.y, target.x, target.y);
            if (e.winding_up) {
                e.turnToward(Math.atan2(dy, dx), dt);
                if (e.windup_timer > 0)
                    return Status.RUNNING;
                e.fireAt(target, ctx);
                return Status.DONE;
            }
            if (clear && distance <= e.type.attack_range) {
                e.turnToward(Math.atan2(dy, dx), dt);
                if (e.attack_cooldown <= 0)
                    e.startWindup();
                return Status.RUNNING;
            }
            return e.goTo(target.x, target.y, dt, ctx) ? Status.RUNNING : Status.FAILED;
        }

        public void stop(Enemy e, AIContext ctx)
        {
            e.winding_up = false;
        }
    }

    /*
     * Suppressor only: after the wind-up, a 2 s burst at half accuracy, one shot every 300 ms. Each shot
     * pins the player for 1.5 s, and while pinned any squadmate can flank.
     */
    static class SuppressFire extends Action
    {
        public SuppressFire()
        {
            super("SuppressFire");
            pre_true = WorldState.PLAYER_VISIBLE | WorldState.HAS_TOKEN;
            eff_set = WorldState.PLAYER_PINNED;
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 1;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return e.role == Squad.Role.SUPPRESSOR && e.squad != null;
        }

        public void start(Enemy e, AIContext ctx)
        {
            e.startWindup();
            e.action_timer = AITuning.SUPPRESS_DURATION_MS; // burst length, counted after the wind-up
            e.suppress_shot_timer = 0;
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (!e.can_see_player || !e.holds_token)
                return Status.FAILED;
            e.facePlayer(ctx, dt);
            if (e.winding_up) {
                if (e.windup_timer > 0)
                    return Status.RUNNING;
                e.winding_up = false;
            }
            e.action_timer -= dt;
            e.suppress_shot_timer -= dt;
            if (e.suppress_shot_timer <= 0) {
                e.suppress_shot_timer = AITuning.SUPPRESS_SHOT_MS;
                e.shootAtPlayer(ctx, AITuning.SUPPRESS_ACCURACY);
                e.squad.pinned_until = ctx.time + AITuning.PIN_MS;
            }
            return e.action_timer > 0 ? Status.RUNNING : Status.DONE;
        }

        public void stop(Enemy e, AIContext ctx)
        {
            e.winding_up = false;
            e.attack_cooldown = AITuning.COOLDOWN_MIN_MS
                             + ctx.random.nextDouble() * (AITuning.COOLDOWN_MAX_MS - AITuning.COOLDOWN_MIN_MS);
            ctx.tokens.release(e);
        }
    }

    /*
     * Boss only, once: stands still for SUMMON_CAST_MS (yellow), then two Grunts show up in the boss room.
     * Getting staggered cancels it and it tries again later.
     */
    static class Summon extends Action
    {
        public Summon()
        {
            super("Summon");
            eff_set = WorldState.REINFORCED;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return e.type == Archetype.BOSS && e.phase() >= 2 && !e.summoned && !ctx.summon_points.isEmpty();
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 1;
        }

        public void start(Enemy e, AIContext ctx)
        {
            e.action_timer = AITuning.SUMMON_CAST_MS;
            e.summoning = true;
            ctx.audio.play(AITuning.SOUND_ENEMY_ALERT, e.x, e.y, ctx);
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            e.facePlayer(ctx, dt);
            e.action_timer -= dt;
            if (e.action_timer > 0)
                return Status.RUNNING;
            int count = ctx.summon(e).size();
            e.summoned = true;
            PlaytestLog.event(ctx, "summon", e.x, e.y, "who=" + PlaytestLog.who(e) + ";count=" + count);
            return Status.DONE;
        }

        public void stop(Enemy e, AIContext ctx)
        {
            e.summoning = false;
        }
    }

    /*
     * No plan. Unalerted: does nothing, so it keeps facing the same way (sneaking relies on this). Sees the
     * player: faces them. Alerted but can't see them: looks around.
     */
    static class Idle extends Action
    {
        public Idle()
        {
            super("Idle");
        }

        public double cost(Enemy e, AIContext ctx)
        {
            return 1;
        }

        public boolean isValid(Enemy e, AIContext ctx)
        {
            return true;
        }

        public Status update(Enemy e, AIContext ctx, double dt)
        {
            if (e.can_see_player) {
                e.facePlayer(ctx, dt);
            } else if (e.isAlertedNow()) {
                e.angle += AITuning.SCAN_TURN_RATE * dt;
                e.scan_timer += dt;
            }
            return Status.RUNNING;
        }
    }
}

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.Random;

/*
 * Headless tests for the enemy AI. No framework: compile everything, then run
 *     java AITests
 * Exits with status 1 if any check fails. Maps here are walls[y][x], 0 = open, like the game.
 */
public class AITests
{
    // "Caught up" distance for the chase tests (enemies stop once they have a shot, so this is generous).
    private static final double REACHED = 3.0;

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args)
    {
        testNavGridStraightAndDiagonal();
        testNavGridNoCornerCutting();
        testNavGridAroundWall();
        testNavGridUnreachable();
        testNavGridDoorOpens();
        testLineOfSight();
        testChaseAroundPillar();
        testAmbusherHoldsSpot();
        testSeparation();
        testWeaponFalloff();
        testHitScan();
        testSightFieldOfView();
        testReactionAndGrace();
        testAccuracy();
        testTokenPool();
        testTokensLimitShooters();
        testStaggerCancelsShot();
        testDeath();
        testMemory();
        testOffscreenRule();
        testGruntFight();
        testWorldStateHelpers();
        testSense();
        testPlannerKillPlayer();
        testPlannerLimitsAndCost();
        testPlannerCachesRealWorldChecks();
        testGoalSelection();
        testGoalHysteresis();
        testStealthRoutes();
        testRealActionPlans();
        testGoapFightGoals();
        testThirdGruntFlanks();
        testAmbusherWithActions();
        testStaggerDropsPlan();
        testBossOwnToken();
        testReplanBudget();
        testSoundFlood();
        testHearingRules();
        testInvestigateGunshot();
        testAlertAllies();
        testInfluenceMap();
        testTakeCover();
        testFleeWithoutCover();
        testLevelSounds();
        testWeaponsAndSwitching();
        testShotgunLouder();
        testKeepAwayFromShotgun();
        testOutOfShellsPressure();
        testHealthContest();
        testMorale();
        testInfighting();
        testSquadFormation();
        testSquadRoles();
        testSuppressAndPin();
        testFlankersFlank();
        testSquadBlackboard();
        testLeaderDeath();
        testSquadOnlyAlerts();
        testLevelSquads();
        testShakenSquadmate();
        testFloodMatchesAStar();
        testRulesExportInSync();
        testTuningFile();
        testPlaytestLog();
        testShotEffects();
        testOffscreenWalksIntoView();
        testFleeNeedsARealStep();
        testCoverInViewIsRejected();
        testGoToWaitsForRepath();
        testBossPhases();
        testBossSummon();
        testSummonInterrupted();
        testBossWithoutRoom();
        testLevelBossFight();
        testAudioPlacement();
        testAudioEcho();
        testDebugOverlay();
        testStats();

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0)
            System.exit(1);
    }

    private static void check(boolean condition, String name)
    {
        if (condition) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name);
        }
    }

    private static boolean near(double a, double b)
    {
        return Math.abs(a - b) < 1e-9;
    }

    private static int[][] openRoom(int w, int h)
    {
        int[][] map = new int[h][w];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                map[y][x] = (x == 0 || y == 0 || x == w - 1 || y == h - 1) ? 1 : 0;
        return map;
    }

    // --- NavGrid ---

    private static void testNavGridStraightAndDiagonal()
    {
        NavGrid nav = new NavGrid(openRoom(7, 7));
        ArrayList<double[]> p = nav.findPath(1, 1, 5, 1);
        check(p.size() == 4 && near(nav.last_path_cost, 4), "A* straight row: 4 steps, cost 4");

        p = nav.findPath(1, 1, 5, 5);
        check(p.size() == 4 && near(nav.last_path_cost, 4 * Math.sqrt(2)), "A* diagonal: 4 steps, cost 4*sqrt(2)");

        p = nav.findPath(1, 1, 5, 3);
        check(near(nav.last_path_cost, 2 + 2 * Math.sqrt(2)), "A* mixed: octile-optimal cost 2 + 2*sqrt(2)");

        p = nav.findPath(3, 3, 3, 3);
        check(p.size() == 1 && near(p.get(0)[0], 3.5) && near(p.get(0)[1], 3.5), "A* start == goal gives the goal center");

        double[] last = nav.findPath(1, 1, 5, 1).get(3);
        check(near(last[0], 5.5) && near(last[1], 1.5), "A* path ends at the goal tile center");
    }

    private static void testNavGridNoCornerCutting()
    {
        // . #
        // # .   Two open tiles touching only at a corner: no path.
        int[][] map = {
            {1,1,1,1},
            {1,0,1,1},
            {1,1,0,1},
            {1,1,1,1}
        };
        NavGrid nav = new NavGrid(map);
        check(nav.findPath(1, 1, 2, 2).isEmpty(), "A* never squeezes diagonally between two corner walls");

        // One wall beside the diagonal is enough to forbid it.
        int[][] map2 = openRoom(5, 5);
        map2[1][2] = 1;
        NavGrid nav2 = new NavGrid(map2);
        ArrayList<double[]> p = nav2.findPath(1, 1, 2, 2);
        check(p.size() == 2 && near(nav2.last_path_cost, 2), "A* goes around a wall corner instead of cutting it");
    }

    private static void testNavGridAroundWall()
    {
        // Wall across the middle with a gap at the bottom.
        int[][] map = openRoom(9, 7);
        for (int y = 1; y <= 4; y++)
            map[y][4] = 1;
        NavGrid nav = new NavGrid(map);
        ArrayList<double[]> p = nav.findPath(2, 1, 6, 1);
        boolean uses_gap = false;
        for (double[] node : p)
            if ((int)node[0] == 4 && (int)node[1] == 5)
                uses_gap = true;
        check(!p.isEmpty() && uses_gap, "A* routes through the only gap in a wall");
        boolean all_open = true;
        for (double[] node : p)
            if (map[(int)node[1]][(int)node[0]] != 0)
                all_open = false;
        check(all_open, "A* path only visits open tiles");
    }

    private static void testNavGridUnreachable()
    {
        int[][] map = openRoom(7, 5);
        for (int y = 0; y < 5; y++)
            map[y][3] = 1;
        NavGrid nav = new NavGrid(map);
        check(nav.findPath(1, 2, 5, 2).isEmpty(), "A* returns empty when walled off");
        check(nav.findPath(1, 2, 3, 2).isEmpty(), "A* returns empty when the goal is a wall");
    }

    private static void testNavGridDoorOpens()
    {
        int[][] map = openRoom(7, 5);
        for (int y = 0; y < 5; y++)
            map[y][3] = 1;
        map[2][3] = 6; // a door
        NavGrid nav = new NavGrid(map);
        check(nav.findPath(1, 2, 5, 2).isEmpty(), "A* treats a closed door as a wall");
        map[2][3] = 0; // the door opens (same array, like Display does)
        check(nav.findPath(1, 2, 5, 2).size() == 4, "A* walks through a door once it opens");
    }

    // --- LineOfSight ---

    private static void testLineOfSight()
    {
        int[][] map = openRoom(5, 5);
        map[2][2] = 1;
        check(!LineOfSight.clear(map, 1.5, 2.5, 3.5, 2.5), "LOS blocked by a wall between");
        check(LineOfSight.clear(map, 1.5, 1.5, 3.5, 1.5), "LOS clear along an open row");
        check(LineOfSight.clear(map, 1.5, 1.5, 1.5, 3.5), "LOS clear along an open column");
        check(!LineOfSight.clear(map, 1.5, 1.5, 3.5, 3.5), "LOS blocked on a diagonal through a wall");
        check(LineOfSight.clear(map, 3.5, 1.5, 3.2, 3.5), "LOS clear on an open diagonal");

        int[][] corner = {
            {1,1,1,1},
            {1,0,1,1},
            {1,1,0,1},
            {1,1,1,1}
        };
        check(!LineOfSight.clear(corner, 1.5, 1.5, 2.5, 2.5), "LOS never passes through a wall corner");
    }

    // --- Enemy chase (simulated frames, no rendering) ---

    private static AIContext context(int[][] map, Player player, ArrayList<Enemy> enemies)
    {
        return new AIContext(map, player, enemies, new Random(42));
    }

    private static void testChaseAroundPillar()
    {
        // 9x9 room with a 3x3 pillar in the middle. The player stands right behind it.
        int[][] map = openRoom(9, 9);
        for (int y = 3; y <= 5; y++)
            for (int x = 3; x <= 5; x++)
                map[y][x] = 1;
        Player player = new Player(6.5, 4.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy grunt = new Enemy(Archetype.GRUNT, 1.5, 4.5, 0);
        enemies.add(grunt);
        AIContext ctx = context(map, player, enemies);

        // The pillar blocks sight, so mark it alerted with a last known position by hand.
        grunt.alerted = true;
        grunt.last_seen_x = player.x;
        grunt.last_seen_y = player.y;
        grunt.time_since_seen = 0;

        boolean touched_wall = false;
        double t = 0;
        for (; t < 15000; t += 16) {
            ctx.time = t;
            grunt.update(16, ctx);
            if (Collision.isBlocked(map, grunt.x, grunt.y))
                touched_wall = true;
            double dx = player.x - grunt.x, dy = player.y - grunt.y;
            if (Math.sqrt(dx * dx + dy * dy) <= REACHED + 0.05)
                break;
        }
        check(t < 15000, "Grunt reaches a player hidden behind a pillar (" + (int)t + " ms)");
        check(!touched_wall, "Grunt never overlaps a wall while chasing");

        // The player walks around the pillar to the far side (over the top), then stops.
        // The Grunt keeps re-pathing as the player changes tiles and catches up again.
        double[][] route = { {6.5, 1.5}, {1.5, 1.5}, {1.5, 4.5} };
        int leg = 0;
        double max_gap = 0;
        for (t = 0; t < 20000; t += 16) {
            if (leg < route.length) {
                double rx = route[leg][0] - player.x, ry = route[leg][1] - player.y;
                double rd = Math.sqrt(rx * rx + ry * ry);
                double step = 0.0015 * 16;
                if (rd <= step) {
                    player.x = route[leg][0];
                    player.y = route[leg][1];
                    leg++;
                } else {
                    player.x += rx / rd * step;
                    player.y += ry / rd * step;
                }
            }
            grunt.update(16, ctx);
            double dx = player.x - grunt.x, dy = player.y - grunt.y;
            double gap = Math.sqrt(dx * dx + dy * dy);
            max_gap = Math.max(max_gap, gap);
            if (leg >= route.length && gap <= REACHED + 0.05)
                break;
        }
        check(t < 20000, "Grunt follows the player around the pillar to the far side (" + (int)t + " ms, max gap "
              + String.format("%.1f", max_gap) + " tiles)");
    }

    private static void testAmbusherHoldsSpot()
    {
        int[][] map = openRoom(12, 5);
        Player player = new Player(9.5, 2.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy ambusher = new Enemy(Archetype.AMBUSHER, 2.5, 2.5, 0);
        enemies.add(ambusher);
        AIContext ctx = context(map, player, enemies);
        for (int i = 0; i < 300; i++)
            ambusher.update(16, ctx);
        check(ambusher.alerted && near(ambusher.x, 2.5) && near(ambusher.y, 2.5), "Ambusher spots the player but holds its spot");
        check(Math.abs(ambusher.angle) < 0.05, "Ambusher turns to face the player");
    }

    private static void testSeparation()
    {
        int[][] map = openRoom(12, 7);
        Player player = new Player(10.5, 3.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        for (int i = 0; i < 4; i++)
            enemies.add(new Enemy(Archetype.GRUNT, 1.5, 3.5, 0)); // all on one spot
        AIContext ctx = context(map, player, enemies);
        for (int i = 0; i < 400; i++)
            for (Enemy e : enemies)
                e.update(16, ctx);
        double closest = 1e9;
        for (int i = 0; i < enemies.size(); i++)
            for (int j = i + 1; j < enemies.size(); j++) {
                double dx = enemies.get(i).x - enemies.get(j).x;
                double dy = enemies.get(i).y - enemies.get(j).y;
                closest = Math.min(closest, Math.sqrt(dx * dx + dy * dy));
            }
        check(closest > 0.2, "Stacked Grunts spread out while chasing (closest pair " + String.format("%.2f", closest) + " tiles)");
    }

    // --- Weapons, sight, shot sequence, tokens, damage ---

    private static Enemy single(AIContext ctx, Archetype type, double x, double y, double angle)
    {
        Enemy e = new Enemy(type, x, y, angle);
        ctx.enemies.add(e);
        return e;
    }

    private static void testWeaponFalloff()
    {
        check(Weapon.PISTOL.damageAt(1) == 15 && Weapon.PISTOL.damageAt(20) == 15, "Pistol: 15 damage at any range");
        check(Weapon.SHOTGUN.damageAt(2) == 10 && Weapon.SHOTGUN.damageAt(3) == 10, "Shotgun pellet: full 10 within 3 tiles");
        check(Weapon.SHOTGUN.damageAt(4.5) == 7, "Shotgun pellet: 7 at 4.5 tiles (halfway down the falloff)");
        check(Weapon.SHOTGUN.damageAt(6) == 4 && Weapon.SHOTGUN.damageAt(15) == 4, "Shotgun pellet: 40% (4) at 6 tiles and beyond");
    }

    private static void testHitScan()
    {
        int[][] map = openRoom(12, 7);
        map[3][6] = 1;                            // a pillar on row 3
        Player player = new Player(1.5, 3.5, 0);  // facing +X along row 3
        player.has_gun = true;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);

        Enemy near = single(ctx, Archetype.GRUNT, 4.5, 3.5, Math.PI);
        Enemy far = single(ctx, Archetype.GRUNT, 5.2, 3.6, Math.PI);
        Enemy hidden = single(ctx, Archetype.GRUNT, 8.5, 3.5, Math.PI);
        Enemy side = single(ctx, Archetype.GRUNT, 4.5, 5.0, Math.PI);

        check(Combat.hitScan(player, ctx, 0) == enemies.indexOf(near), "Hit scan: the nearest enemy on the ray takes the hit");
        near.dead = true;
        check(Combat.hitScan(player, ctx, 0) == enemies.indexOf(far), "Hit scan: dead enemies don't block shots");
        far.dead = true;
        check(Combat.hitScan(player, ctx, 0) == -1, "Hit scan: an enemy behind a pillar can't be hit");
        double to_side = Math.atan2(side.y - player.y, side.x - player.x); // positive: to the player's left
        check(Combat.hitScan(player, ctx, to_side) == enemies.indexOf(side), "Hit scan: an angled ray (shotgun pellet) hits an enemy off center");
        player.angle = Math.PI;
        check(Combat.hitScan(player, ctx, 0) == -1, "Hit scan: nothing behind the player is hit");
        check(hidden.health == hidden.max_health, "Hit scan itself deals no damage");

        // Full pistol shots: a Grunt (50) survives 3 hits and dies on the 4th.
        player.angle = 0;
        near.dead = false;
        for (int i = 0; i < 3; i++) {
            player.fire_cooldown = 0;
            Combat.playerFire(player, ctx);
        }
        boolean alive_after3 = !near.dead && near.health == 5;
        player.fire_cooldown = 0;
        Combat.playerFire(player, ctx);
        check(alive_after3 && near.dead, "Pistol: a Grunt survives 3 hits and dies on the 4th");
        check(Combat.playerFire(player, ctx) == 0 && player.fire_cooldown > 0, "Pistol: can't fire again during the 400 ms cooldown");
    }

    private static void testSightFieldOfView()
    {
        int[][] map = openRoom(12, 7);
        map[2][6] = 1;
        Player player = new Player(8.5, 3.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);

        Enemy facing_away = single(ctx, Archetype.GRUNT, 3.5, 3.5, Math.PI);
        facing_away.update(16, ctx);
        check(!facing_away.can_see_player && !facing_away.alerted, "Sight: an unalerted enemy facing away doesn't see the player (sneaking)");

        Enemy edge = single(ctx, Archetype.GRUNT, 3.5, 3.5, Math.toRadians(70)); // player at 0 deg, inside 75
        edge.update(16, ctx);
        check(edge.can_see_player, "Sight: the player at 70 degrees off facing is inside the 75 degree half-FOV");

        Enemy blocked = single(ctx, Archetype.GRUNT, 6.5, 1.5, -Math.PI / 4);
        player.x = 6.5; player.y = 4.5;
        blocked.update(16, ctx);
        check(!blocked.can_see_player, "Sight: a wall between blocks sight");

        player.x = 8.5; player.y = 3.5;
        facing_away.alerted = true;
        facing_away.update(16, ctx);
        check(facing_away.can_see_player, "Sight: an alerted enemy sees all around");

        Enemy far_away = single(ctx, Archetype.GRUNT, 1.5, 1.5, 0);
        int[][] long_map = openRoom(20, 5);
        AIContext long_ctx = context(long_map, new Player(15.5, 2.5, 0), new ArrayList<Enemy>());
        Enemy long_sight = single(long_ctx, Archetype.GRUNT, 2.5, 2.5, 0); // 13 tiles, range 10
        long_sight.update(16, long_ctx);
        check(!long_sight.can_see_player && far_away != null, "Sight: the player beyond sight range is not seen");
    }

    private static void testReactionAndGrace()
    {
        int[][] map = openRoom(12, 5);
        Player player = new Player(7.5, 2.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 2.5, 2.5, 0);

        // Level start: grace period, nobody fires for 2 s even with the player in plain view.
        boolean windup_during_grace = false;
        for (ctx.time = 0; ctx.time < AITuning.GRACE_PERIOD_MS - 16; ctx.time += 16) {
            grunt.update(16, ctx);
            if (grunt.winding_up) windup_during_grace = true;
        }
        check(!windup_during_grace, "Grace period: no wind-up in the first 2 s");

        // After the grace period, a fresh sighting still waits the reaction delay.
        ctx.time = 10000;
        Enemy late = single(ctx, Archetype.GRUNT, 2.5, 1.5, 0);
        double t = 0;
        while (!late.winding_up && t < 3000) {
            late.update(16, ctx);
            t += 16;
        }
        check(late.winding_up && t >= Archetype.GRUNT.reaction_ms - 16, "Reaction delay: first wind-up comes " + (int)t + " ms after spotting (Grunt: " + (int)Archetype.GRUNT.reaction_ms + ")");
        check(late.currentTint() >>> 24 > 0 && ((late.currentTint() >> 16) & 0xFF) == 0xFF, "Wind-up: the sprite is tinted red");
        double ox = late.x, oy = late.y;
        for (int i = 0; i < 10; i++) late.update(16, ctx);
        check(late.x == ox && late.y == oy, "Wind-up: the enemy stops moving");
    }

    private static void testAccuracy()
    {
        Player player = new Player(5, 0.5, 0);
        Enemy e = new Enemy(Archetype.GRUNT, 2, 0.5, 0); // 3 tiles away
        e.shots_this_sighting = 0;
        check(Combat.enemyHitChance(e, player) == 0, "Accuracy: the first shot after spotting always misses");
        e.shots_this_sighting = 1;
        e.visible_time = 0;
        double fresh = Combat.enemyHitChance(e, player);
        e.visible_time = AITuning.EXPOSURE_RAMP_MS;
        double exposed = Combat.enemyHitChance(e, player);
        check(near(fresh * 2, exposed), "Accuracy: exposure ramps from half to full over 2 s");
        check(near(exposed, 0.6 * 0.75), "Accuracy: Grunt at 3 tiles, fully exposed = 0.6 x 0.75");
        player.speed = 0.002;
        check(near(Combat.enemyHitChance(e, player), exposed * AITuning.MOVING_ACCURACY_FACTOR), "Accuracy: a moving player is hit 40% less");
        player.speed = 0;
        player.x = 30;
        check(near(Combat.enemyHitChance(e, player), 0.6 * AITuning.ACCURACY_MIN_DISTANCE_FACTOR), "Accuracy: distance factor never drops below 0.15");
    }

    private static void testTokenPool()
    {
        Player player = new Player(0, 0, 0);
        TokenPool pool = new TokenPool(2);
        Enemy a = new Enemy(Archetype.GRUNT, 5, 0, 0);
        Enemy b = new Enemy(Archetype.GRUNT, 6, 0, 0);
        Enemy c = new Enemy(Archetype.GRUNT, 3, 0, 0);
        a.can_see_player = b.can_see_player = c.can_see_player = true;
        check(pool.tryAcquire(a, player) && pool.tryAcquire(b, player), "Tokens: the first two enemies get tokens");
        check(!pool.tryAcquire(c, player) && pool.held() == 2, "Tokens: a third enemy is refused while both holders can see");
        b.can_see_player = false;
        check(pool.tryAcquire(c, player) && !b.holds_token && c.holds_token && pool.held() == 2, "Tokens: a closer enemy with sight steals from a holder that lost sight");
        pool.release(a);
        check(!a.holds_token && pool.held() == 1, "Tokens: release frees a slot");
        pool.release(a);
        check(pool.held() == 1, "Tokens: releasing twice is harmless");
    }

    private static void testTokensLimitShooters()
    {
        // Three Grunts with the player in plain view for 20 s: never more than two winding up at once.
        int[][] map = openRoom(14, 9);
        Player player = new Player(10.5, 4.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        for (int i = 0; i < 3; i++)
            single(ctx, Archetype.GRUNT, 4.5, 2.5 + 2 * i, 0);
        player.health = 100000;
        int max_shooting = 0;
        int shots = 0;
        boolean[] was_winding = new boolean[3];
        for (ctx.time = 0; ctx.time < 20000; ctx.time += 16) {
            int shooting = 0;
            for (int i = 0; i < 3; i++) {
                Enemy e = enemies.get(i);
                e.update(16, ctx);
                if (e.winding_up) shooting++;
                if (was_winding[i] && !e.winding_up) shots++;
                was_winding[i] = e.winding_up;
            }
            max_shooting = Math.max(max_shooting, shooting);
        }
        check(max_shooting == 2, "Tokens: with 3 Grunts in view, at most 2 wind up at once (max seen " + max_shooting + ")");
        check(shots > 15, "Tokens: they still keep up the pressure (" + shots + " shots in 20 s)");
        check(ctx.tokens.held() <= 2, "Tokens: never more than 2 held");
    }

    private static void testStaggerCancelsShot()
    {
        int[][] map = openRoom(12, 5);
        Player player = new Player(7.5, 2.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 3.5, 2.5, 0);
        grunt.health = 100000; grunt.max_health = 100000; // don't die while we roll for a stagger
        ctx.time = 10000;
        boolean staggered_mid_windup = false;
        for (int attempt = 0; attempt < 50 && !staggered_mid_windup; attempt++) {
            while (grunt.winding_up == false) grunt.update(16, ctx);
            boolean held_token = grunt.holds_token;
            grunt.takeHit(1, ctx);
            if (grunt.stagger_timer > 0)
                staggered_mid_windup = held_token && !grunt.winding_up && !grunt.holds_token;
            for (int i = 0; i < 100; i++) grunt.update(16, ctx);
        }
        check(staggered_mid_windup, "Stagger: cancels the wind-up and gives back the token");
        int health_before = player.health;
        grunt.stagger_timer = AITuning.STAGGER_MS;
        double ox = grunt.x;
        for (int i = 0; i < 10; i++) grunt.update(16, ctx);
        check(grunt.x == ox && !grunt.winding_up && player.health == health_before, "Stagger: no moving or shooting while staggered");
        grunt.takeHit(1, ctx);
        check(grunt.currentTint() == AITuning.TINT_PAIN, "Pain: white flash right after a hit");
    }

    private static void testDeath()
    {
        int[][] map = openRoom(8, 5);
        Player player = new Player(6.5, 2.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 2.5, 2.5, 0);
        grunt.can_see_player = true;
        ctx.tokens.tryAcquire(grunt, player);
        grunt.takeHit(60, ctx);
        check(grunt.dead && !grunt.holds_token && ctx.tokens.held() == 0, "Death: releases the token");
        check(grunt.isDrawn() && grunt.currentTint() == AITuning.TINT_DEAD, "Death: the body stays drawn, dark red, while it fades");
        for (int i = 0; i < 40; i++) grunt.update(16, ctx);
        check(!grunt.isDrawn(), "Death: the body is gone after the fade");
        int hp = player.health;
        for (int i = 0; i < 300; i++) grunt.update(16, ctx);
        check(player.health == hp, "Death: dead enemies don't shoot");
    }

    private static void testMemory()
    {
        // Player seen, then hides behind a wall. The Grunt goes to the last known spot, looks around,
        // and gives up after 12 s.
        int[][] map = openRoom(12, 9);
        for (int y = 1; y <= 5; y++) map[y][6] = 1;
        Player player = new Player(4.5, 6.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 1.5, 6.5, 0);
        grunt.update(16, ctx);
        boolean saw = grunt.can_see_player;
        player.x = 9.5; player.y = 2.5; // jumps behind the wall, out of sight
        double last_x = grunt.last_seen_x, last_y = grunt.last_seen_y;
        for (int i = 0; i < 300; i++) grunt.update(16, ctx); // ~5 s
        boolean at_last_known = Math.hypot(grunt.x - last_x, grunt.y - last_y) < 0.6;
        check(saw && !grunt.can_see_player && at_last_known, "Memory: after losing sight it goes to the last known position");
        double a0 = grunt.angle;
        for (int i = 0; i < 60; i++) grunt.update(16, ctx);
        check(grunt.angle != a0, "Memory: it looks around there (4 to 12 s)");
        for (int i = 0; i < 600; i++) grunt.update(16, ctx);
        double a1 = grunt.angle, x1 = grunt.x;
        for (int i = 0; i < 30; i++) grunt.update(16, ctx);
        check(grunt.time_since_seen > AITuning.MEMORY_FORGET_MS && grunt.angle == a1 && grunt.x == x1 && grunt.alerted,
              "Memory: after 12 s it goes idle but stays alerted");
    }

    private static void testOffscreenRule()
    {
        int[][] map = openRoom(12, 7);
        Player player = new Player(6.5, 3.5, 0); // facing +X
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy behind = single(ctx, Archetype.AMBUSHER, 2.5, 3.5, 0); // behind the player, holds its spot
        behind.offscreen_hits = 1;
        ctx.time = 10000;
        boolean wound = false;
        for (int i = 0; i < 200; i++) {
            behind.update(16, ctx);
            if (behind.winding_up) wound = true;
        }
        check(!wound, "Fairness: after an off-screen hit, no more shots from off-screen");
        player.angle = Math.PI; // turn around: now it's on screen
        for (int i = 0; i < 200 && !wound; i++) {
            behind.update(16, ctx);
            if (behind.winding_up) wound = true;
        }
        check(wound, "Fairness: once on screen it may fire again");
    }

    private static void testGruntFight()
    {
        // A standing player against one Grunt in an open room: the Grunt closes in, warns with a miss,
        // then lands hits. 60 s is plenty; the player should be hurt and the Grunt should hold its range.
        int[][] map = openRoom(14, 7);
        Player player = new Player(11.5, 3.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 1.5, 3.5, 0);
        int first_hit_shot = -1;
        int shots = 0;
        boolean was = false;
        for (ctx.time = 0; ctx.time < 60000 && player.health > 0; ctx.time += 16) {
            int before = player.health;
            grunt.update(16, ctx);
            if (was && !grunt.winding_up) shots++;
            was = grunt.winding_up;
            if (player.health < before && first_hit_shot < 0) first_hit_shot = shots;
        }
        check(first_hit_shot >= 2, "Fight: the first shot is a warning miss (first hit on shot " + first_hit_shot + ")");
        check(player.health < 100, "Fight: a Grunt in range does damage (player health " + player.health + ")");
        double gap = Math.hypot(grunt.x - player.x, grunt.y - player.y);
        check(gap > REACHED - 0.6, "Fight: the Grunt shoots from range instead of walking into the player (" + String.format("%.1f", gap) + " tiles)");
    }

    // --- Planner and goal selection ---

    // A planning-only action with a fixed cost and a validity switch, for testing the planner by itself.
    private static class TableAction extends Action
    {
        final double fixed_cost;
        final BooleanSupplier validity;
        int cost_calls = 0, valid_calls = 0;

        TableAction(String name, long pre_true, long pre_false, long eff_set, double cost, BooleanSupplier validity)
        {
            super(name);
            this.pre_true = pre_true;
            this.pre_false = pre_false;
            this.eff_set = eff_set;
            this.fixed_cost = cost;
            this.validity = validity;
        }

        public double cost(Enemy e, AIContext ctx) { cost_calls++; return fixed_cost; }
        public boolean isValid(Enemy e, AIContext ctx) { valid_calls++; return validity.getAsBoolean(); }
    }

    // Switches for the runtime checks the bits can't express.
    private static boolean token_free, flank_allowed, cover_exists, grudge_alive;

    private static final long VIS = WorldState.PLAYER_VISIBLE, RANGE = WorldState.IN_ATTACK_RANGE,
        TOKEN = WorldState.HAS_TOKEN, COVER = WorldState.IN_COVER, LOWHP = WorldState.LOW_HEALTH,
        LOWMORALE = WorldState.LOW_MORALE, ALERT = WorldState.ALERTED, ATLAST = WorldState.AT_LAST_KNOWN_POS,
        CALLED = WorldState.ALLIES_ALERTED, PACK = WorldState.HEALTH_AVAILABLE, PINNED = WorldState.PLAYER_PINNED,
        FLANK = WorldState.IN_FLANK_POSITION;

    // The action table with fixed costs instead of path lengths.
    private static List<Action> docActions()
    {
        token_free = true; flank_allowed = false; cover_exists = true; grudge_alive = false;
        List<Action> a = new ArrayList<Action>();
        a.add(new TableAction("AcquireToken", VIS, 0, TOKEN, 0.5, () -> token_free));
        a.add(new TableAction("ShootPlayer", VIS | RANGE | TOKEN, 0, WorldState.TARGET_DOWN, 1, () -> true));
        a.add(new TableAction("MoveToAttackPosition", 0, 0, VIS | RANGE, 4, () -> true));
        a.add(new TableAction("FlankPlayer", 0, 0, FLANK | VIS | RANGE, 6, () -> flank_allowed));
        a.add(new TableAction("SuppressFire", VIS | TOKEN, 0, PINNED, 1, () -> true));
        a.add(new TableAction("TakeCover", 0, 0, COVER | WorldState.SAFE, 3, () -> cover_exists));
        a.add(new TableAction("Flee", 0, 0, WorldState.SAFE, 6, () -> true));
        a.add(new TableAction("PickUpHealth", PACK, 0, WorldState.HEALED, 3, () -> true));
        a.add(new TableAction("Investigate", ALERT, 0, ATLAST, 5, () -> true));
        a.add(new TableAction("AlertAllies", VIS, CALLED | TOKEN, CALLED, 2, () -> true));
        a.add(new TableAction("AttackGrudge", 0, 0, WorldState.GRUDGE_TARGET_DOWN, 1, () -> grudge_alive));
        a.add(new TableAction("Idle", 0, 0, 0, 1, () -> true));
        return a;
    }

    private static String names(List<Action> plan)
    {
        if (plan == null)
            return "null";
        StringBuilder b = new StringBuilder();
        for (Action a : plan) {
            if (b.length() > 0) b.append(" -> ");
            b.append(a.name);
        }
        return b.length() == 0 ? "(empty)" : b.toString();
    }

    private static AIContext planningContext()
    {
        int[][] map = openRoom(10, 10);
        // The player faces west, toward the test enemies, so they aren't already on its flank.
        return context(map, new Player(7.5, 5.5, Math.PI), new ArrayList<Enemy>());
    }

    private static void testWorldStateHelpers()
    {
        long s = WorldState.set(0, VIS | TOKEN, true);
        check(WorldState.has(s, VIS) && WorldState.has(s, VIS | TOKEN) && !WorldState.has(s, VIS | RANGE), "WorldState: has() needs every listed fact");
        s = WorldState.set(s, TOKEN, false);
        check(s == VIS, "WorldState: set(..., false) clears a fact");
        check(WorldState.toString(VIS | TOKEN).equals("PLAYER_VISIBLE | HAS_TOKEN") && WorldState.toString(0).equals("(none)"), "WorldState: readable names for the overlay");
        long[] all = { VIS, RANGE, TOKEN, COVER, LOWHP, LOWMORALE, ALERT, ATLAST, CALLED, PACK, PINNED, FLANK,
                       WorldState.TARGET_DOWN, WorldState.SAFE, WorldState.HEALED, WorldState.GRUDGE_TARGET_DOWN };
        long seen = 0;
        boolean distinct = true;
        for (long f : all) { if ((seen & f) != 0 || Long.bitCount(f) != 1) distinct = false; seen |= f; }
        check(distinct, "WorldState: all 16 facts are distinct single bits");
    }

    private static void testSense()
    {
        AIContext ctx = planningContext();
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0); // 5 tiles from the player; Grunt range 7
        e.can_see_player = true; e.alerted = true; e.time_since_seen = 0;
        e.last_seen_x = 2.6; e.last_seen_y = 5.5;
        long s = WorldState.sense(e, ctx);
        check(WorldState.has(s, VIS | RANGE | ALERT | ATLAST) && !WorldState.has(s, TOKEN) && !WorldState.has(s, LOWHP),
              "sense(): visible, in range, alerted, at last known position (" + WorldState.toString(s) + ")");
        e.health = 17; e.holds_token = true;
        e.loseMorale(0.8);                 // morale 0.2: broken
        s = WorldState.sense(e, ctx);
        check(WorldState.has(s, LOWHP | LOWMORALE | TOKEN), "sense(): low health below 35%, low morale below 0.3, token held");
        e.time_since_seen = AITuning.MEMORY_FORGET_MS + 1;
        e.can_see_player = false;
        ctx.player.x = 9.8 + 3; // out of range (and outside the map, which sense() doesn't care about)
        s = WorldState.sense(e, ctx);
        check(!WorldState.has(s, ALERT) && !WorldState.has(s, RANGE), "sense(): forgets ALERTED after 12 s; out of range clears IN_ATTACK_RANGE");
    }

    private static void testPlannerKillPlayer()
    {
        AIContext ctx = planningContext();
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0);
        List<Action> actions = docActions();
        long kill = Goal.KILL_PLAYER.desired;

        // CALLED (ALLIES_ALERTED): nobody to call, so these test the token logic alone.
        List<Action> p = Planner.plan(e, ctx, VIS | RANGE | CALLED, kill, actions);
        check(names(p).equals("AcquireToken -> ShootPlayer"), "Planner: visible + free token -> " + names(p));

        p = Planner.plan(e, ctx, CALLED, kill, actions);
        check(names(p).equals("MoveToAttackPosition -> AcquireToken -> ShootPlayer"), "Planner: not visible -> " + names(p));

        p = Planner.plan(e, ctx, VIS | RANGE | TOKEN | CALLED, kill, actions);
        check(names(p).equals("ShootPlayer"), "Planner: already holding a token -> " + names(p));

        p = Planner.plan(e, ctx, VIS | RANGE, kill, actions);
        check(names(p).equals("AlertAllies -> AcquireToken -> ShootPlayer"), "Planner: sees the player, allies not yet called -> " + names(p));
        p = Planner.plan(e, ctx, 0, kill, actions);
        check(names(p).equals("MoveToAttackPosition -> AlertAllies -> AcquireToken -> ShootPlayer"), "Planner: not visible, allies not called -> " + names(p) + " (4 actions, the depth limit)");

        token_free = false;
        p = Planner.plan(e, ctx, VIS | RANGE | CALLED, kill, actions);
        check(p == null, "Planner: no free token -> no KillPlayer plan (" + names(p) + ")");

        flank_allowed = true;
        p = Planner.plan(e, ctx, VIS | RANGE, Goal.PRESSURE.desired, actions);
        check(names(p).equals("FlankPlayer"), "Planner: Pressure with flanking allowed -> " + names(p));

        p = Planner.plan(e, ctx, VIS | CALLED, CALLED, actions);
        check(p != null && p.isEmpty(), "Planner: a goal that already holds gives an empty plan");
        p = Planner.plan(e, ctx, CALLED, CALLED | WorldState.TARGET_DOWN, actions);
        boolean no_alert = p == null || !names(p).contains("AlertAllies");
        check(no_alert, "Planner: AlertAllies is never used once ALLIES_ALERTED is set (preFalse)");

        p = Planner.plan(e, ctx, ALERT, Goal.INVESTIGATE.desired, actions);
        check(names(p).equals("Investigate"), "Planner: alerted, Investigate goal -> " + names(p));
        p = Planner.plan(e, ctx, 0, Goal.INVESTIGATE.desired, actions);
        check(p == null, "Planner: Investigate needs ALERTED");
        p = Planner.plan(e, ctx, LOWHP | PACK, Goal.HEAL.desired, actions);
        check(names(p).equals("PickUpHealth"), "Planner: Heal with a pack -> " + names(p));
        p = Planner.plan(e, ctx, VIS, Goal.SURVIVE.desired, actions);
        check(names(p).equals("TakeCover"), "Planner: Survive picks cover (3) over running (6) -> " + names(p));
        cover_exists = false;
        p = Planner.plan(e, ctx, VIS, Goal.SURVIVE.desired, actions);
        check(names(p).equals("Flee"), "Planner: Survive with no cover -> " + names(p));
    }

    private static void testPlannerLimitsAndCost()
    {
        AIContext ctx = planningContext();
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0);

        // A chain of 5 actions (A->B->C->D->E) is one too deep; 4 is fine.
        long F1 = 1L << 40, F2 = 1L << 41, F3 = 1L << 42, F4 = 1L << 43, F5 = 1L << 44;
        List<Action> chain = new ArrayList<Action>();
        chain.add(new TableAction("A", 0, 0, F1, 1, () -> true));
        chain.add(new TableAction("B", F1, 0, F2, 1, () -> true));
        chain.add(new TableAction("C", F2, 0, F3, 1, () -> true));
        chain.add(new TableAction("D", F3, 0, F4, 1, () -> true));
        chain.add(new TableAction("E", F4, 0, F5, 1, () -> true));
        check(names(Planner.plan(e, ctx, 0, F4, chain)).equals("A -> B -> C -> D"), "Planner: finds a 4-action chain");
        check(Planner.plan(e, ctx, 0, F5, chain) == null, "Planner: gives up past " + AITuning.PLANNER_MAX_DEPTH + " actions");

        // Two routes to the same goal: two cheap steps (1 + 1) beat one expensive step (5).
        List<Action> routes = new ArrayList<Action>();
        routes.add(new TableAction("Expensive", 0, 0, F2, 5, () -> true));
        routes.add(new TableAction("Step1", 0, 0, F1, 1, () -> true));
        routes.add(new TableAction("Step2", F1, 0, F2, 1, () -> true));
        check(names(Planner.plan(e, ctx, 0, F2, routes)).equals("Step1 -> Step2"), "Planner: picks the cheapest plan, not the shortest");

        // Many useless actions: the search stays inside the expansion budget and still answers.
        List<Action> noisy = docActions();
        for (int i = 0; i < 20; i++) {
            long bit = 1L << (20 + i);
            noisy.add(new TableAction("Noise" + i, 0, 0, bit, 0.6, () -> true));
        }
        List<Action> p = Planner.plan(e, ctx, VIS | RANGE | CALLED, Goal.KILL_PLAYER.desired, noisy);
        check(names(p).equals("AcquireToken -> ShootPlayer") && Planner.last_expansions <= AITuning.PLANNER_MAX_EXPANSIONS,
              "Planner: 20 distracting actions, still the right plan in " + Planner.last_expansions + " expansions");

        long t0 = System.nanoTime();
        for (int i = 0; i < 1000; i++)
            Planner.plan(e, ctx, CALLED, Goal.KILL_PLAYER.desired, docActions());
        double us = (System.nanoTime() - t0) / 1000.0 / 1000.0;
        check(us < 200, String.format("Planner: a 3-step plan takes %.1f microseconds", us));
    }

    private static void testPlannerCachesRealWorldChecks()
    {
        AIContext ctx = planningContext();
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0);
        List<Action> actions = docActions();
        Planner.plan(e, ctx, 0, Goal.KILL_PLAYER.desired, actions);
        boolean once = true;
        for (Action a : actions) {
            TableAction t = (TableAction)a;
            if (t.valid_calls > 1 || t.cost_calls > 1) once = false;
        }
        check(once, "Planner: each action's isValid() and cost() run at most once per plan (path lengths aren't recomputed per node)");

        // Brain: the checks are shared by every goal it tries in one decision, and only run for actions the
        // search actually reaches.
        AIContext ctx2 = planningContext();
        Enemy e2 = single(ctx2, Archetype.GRUNT, 2.5, 5.5, 0);
        List<Action> all = Actions.forEnemy(e2);
        Planner.RealWorld world = new Planner.RealWorld(e2, ctx2, all);
        long state = WorldState.sense(e2, ctx2);
        for (Goal g : Goal.values())
            Planner.plan(state, g.desired, all, world);
        int after_all = world.checks;
        for (Goal g : Goal.values())
            Planner.plan(state, g.desired, all, world);
        check(after_all <= all.size() && world.checks == after_all,
              "Planner: one decision checks each action at most once across all goals (" + after_all + " of " + all.size() + " checked)");
        TableAction flank = (TableAction)actions.get(3);
        check(flank.cost_calls == 0, "Planner: cost() is skipped for invalid actions");
    }

    private static Planner.Decision decide(Enemy e, AIContext ctx, List<Action> actions, Goal current)
    {
        return Planner.decide(e, ctx, WorldState.sense(e, ctx), actions, current);
    }

    private static void testGoalSelection()
    {
        AIContext ctx = planningContext();
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0);
        e.alerted = true;
        List<Action> actions = docActions();

        e.can_see_player = true; e.time_since_seen = 0; e.last_seen_x = 7.5; e.last_seen_y = 5.5;
        Planner.Decision d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.KILL_PLAYER && names(d.plan).equals("AcquireToken -> ShootPlayer"), "Goals: sees the player, token free -> " + d);

        token_free = false; flank_allowed = true;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.PRESSURE && names(d.plan).equals("FlankPlayer"), "Goals: no free token -> Pressure wins: " + d);
        token_free = true; flank_allowed = false;

        // Below 35% health, Survive and Heal both get LOW_HEALTH_BONUS, so a hurt Grunt goes for a nearby pack,
        // and takes cover when there isn't one.
        e.health = 15; e.morale = 0.8;
        long with_pack = WorldState.sense(e, ctx) | PACK;
        d = Planner.decide(e, ctx, with_pack, actions, Goal.IDLE);
        check(d.goal == Goal.HEAL, "Goals: a hurt Grunt goes for a nearby pack -> " + d);
        d = Planner.decide(e, ctx, WorldState.sense(e, ctx) & ~PACK, actions, Goal.IDLE);
        check(d.goal == Goal.SURVIVE, "Goals: a hurt Grunt with no pack takes cover -> " + d);
        e.health = 50; e.morale = 1.0;

        // Skirmisher at 30% health: morale took the low-health hit x1.5 (1 - 0.3 = 0.7).
        Enemy sk = single(ctx, Archetype.SKIRMISHER, 3.5, 5.5, 0);
        sk.alerted = true; sk.can_see_player = true; sk.time_since_seen = 0; sk.last_seen_x = 7.5; sk.last_seen_y = 5.5;
        sk.health = 10; sk.morale = 0.7;
        with_pack = WorldState.sense(sk, ctx) | PACK;
        d = Planner.decide(sk, ctx, with_pack, actions, Goal.IDLE);
        check(d.goal == Goal.HEAL && names(d.plan).equals("PickUpHealth"), "Goals: hurt Skirmisher + nearby pack -> " + d);

        sk.health = 5;  // badly hurt, no pack
        d = decide(sk, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.SURVIVE && names(d.plan).equals("TakeCover"), "Goals: badly hurt Skirmisher, no pack -> " + d);
        sk.dead = true;

        e.morale = 0.2;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.FLEE, "Goals: low morale -> " + d);
        e.morale = 1.0;

        e.can_see_player = false; e.time_since_seen = 6000; e.x = 2.5; e.last_seen_x = 7.5;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.INVESTIGATE && names(d.plan).equals("Investigate"), "Goals: lost the player 6 s ago -> " + d);

        e.time_since_seen = 2000;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.KILL_PLAYER && names(d.plan).equals("MoveToAttackPosition -> AcquireToken -> ShootPlayer"),
              "Goals: lost the player 2 s ago -> pursue: " + d);

        token_free = false;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.INVESTIGATE, "Goals: lost the player 2 s ago, tokens all busy -> falls back to " + d);
        token_free = true;

        Enemy rival = single(ctx, Archetype.SKIRMISHER, 4.5, 5.5, 0);
        e.grudge = rival; grudge_alive = true;
        e.can_see_player = true; e.time_since_seen = 0;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.REVENGE && names(d.plan).equals("AttackGrudge"), "Goals: shot by another enemy -> " + d);
        rival.dead = true;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.KILL_PLAYER, "Goals: grudge target dead -> back to the player");
        e.grudge = null; grudge_alive = false;

        e.alerted = false; e.can_see_player = false; e.time_since_seen = 1e9;
        d = decide(e, ctx, actions, Goal.IDLE);
        check(d.goal == Goal.IDLE && d.plan.isEmpty(), "Goals: nothing going on -> " + d);
    }

    private static void testGoalHysteresis()
    {
        AIContext ctx = planningContext();
        List<Action> actions = docActions();
        // A hurt Grunt that can see the player: KillPlayer = 1.0 x morale, Flee = 0.6 x (1 - morale).
        // At morale 0.36 they are 0.36 vs 0.384: Flee is ahead by less than the 0.1 hysteresis.
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0);
        e.alerted = true; e.can_see_player = true; e.time_since_seen = 0;
        e.morale = 0.36;
        check(decide(e, ctx, actions, Goal.IDLE).goal == Goal.FLEE, "Hysteresis: fresh choice at a near tie goes to the higher score (Flee)");
        check(decide(e, ctx, actions, Goal.KILL_PLAYER).goal == Goal.KILL_PLAYER, "Hysteresis: the current goal (KillPlayer) keeps a near tie");
        e.morale = 0.2; // Flee 0.48 vs KillPlayer 0.2 + 0.1
        check(decide(e, ctx, actions, Goal.KILL_PLAYER).goal == Goal.FLEE, "Hysteresis: a clear lead still switches goals");
    }

    // --- Stealth route to the pistol (real levels, real enemy sight) ---

    private static Object displayField(Object display, String name) throws Exception
    {
        java.lang.reflect.Field f = Display.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(display);
    }

    private static void displayCall(Object display, String name, Object... args) throws Exception
    {
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++)
            types[i] = args[i] instanceof Integer ? int.class : args[i].getClass();
        java.lang.reflect.Method m = Display.class.getDeclaredMethod(name, types);
        m.setAccessible(true);
        m.invoke(display, args);
    }

    // Walks the player along the waypoints at full walking speed (shifted sideways by `side` tiles),
    // ticking every enemy each 16 ms frame, past the grace period. Returns the first enemy that noticed
    // the player (or null), and picks up items on the way like the game does.
    @SuppressWarnings("unchecked")
    private static Enemy walkRoute(Display display, int level, double[][] route, double side, boolean all_face_west,
                                   boolean[] collided) throws Exception
    {
        displayCall(display, "startLevel", level);
        ArrayList<Enemy> enemies = (ArrayList<Enemy>)displayField(display, "enemies");
        AIContext ai = (AIContext)displayField(display, "ai");
        Player p = (Player)displayField(display, "player");
        if (all_face_west)
            for (Enemy e : enemies) e.angle = Math.PI;
        ai.time = 10000;
        p.x = route[0][0];
        p.y = route[0][1];
        for (int leg = 1; leg < route.length; leg++) {
            double x0 = route[leg - 1][0], y0 = route[leg - 1][1], x1 = route[leg][0], y1 = route[leg][1];
            double len = Math.hypot(x1 - x0, y1 - y0);
            double nx = -(y1 - y0) / len * side, ny = (x1 - x0) / len * side;
            int steps = (int)Math.ceil(len / (0.002 * 16));
            for (int k = 1; k <= steps; k++) {
                double t = Math.min(1.0, k / (double)steps);
                p.x = x0 + (x1 - x0) * t + (leg > 1 && leg < route.length - 1 ? nx : 0);
                p.y = y0 + (y1 - y0) * t + (leg > 1 && leg < route.length - 1 ? ny : 0);
                p.angle = Math.atan2(y1 - y0, x1 - x0);
                if (Collision.isBlocked(ai.map, p.x, p.y))
                    collided[0] = true;
                ai.time += 16;
                for (Enemy e : enemies) {
                    e.update(16, ai);
                    if (e.alerted)
                        return e;
                }
                displayCall(display, "checkItems");
            }
        }
        return null;
    }

    private static String where(Enemy e)
    {
        return e == null ? "nobody" : e.type + " at (" + e.x + ", " + e.y + ")";
    }

    private static void testStealthRoutes()
    {
        Display display;
        try {
            display = new Display();  // needs the images, so run the tests from the repo folder
        } catch (Throwable t) {
            System.out.println("SKIP  Stealth routes (couldn't build Display: " + t + ")");
            return;
        }
        try {
            // Level 3: start -> east along row 3 -> south down column 11 -> east along row 9 -> the gun nook.
            double[][] route3 = { {2.5, 2.5}, {2.5, 3.5}, {11.5, 3.5}, {11.5, 9.5}, {16.5, 9.5}, {16.5, 10.5} };
            for (double side : new double[] { 0, -0.25, 0.25 }) {
                boolean[] collided = { false };
                Enemy spotter = walkRoute(display, 3, route3, side, false, collided);
                Player p = (Player)displayField(display, "player");
                check(spotter == null && p.has_gun && !collided[0],
                      "Stealth L3: sneak route to the pistol, " + (side == 0 ? "center of the corridor" : "shifted " + side + " tiles")
                      + ": spotted by " + where(spotter) + ", has gun " + p.has_gun);
            }
            boolean[] c = { false };
            Enemy old_facing = walkRoute(display, 3, route3, 0, true, c);
            check(old_facing != null, "Stealth L3: the same route with every enemy facing west gets spotted (by " + where(old_facing) + "), so the facings matter");
            double[][] west_route = { {2.5, 2.5}, {3.5, 3.5}, {3.5, 9.5}, {2.5, 11.5}, {9.5, 11.5}, {16.5, 11.5}, {16.5, 10.5} };
            Enemy west = walkRoute(display, 3, west_route, 0, false, c);
            check(west != null, "Stealth L3: the western route through the open hall is not safe (spotted by " + where(west) + ")");

            // Level 1: the only way to the gun passes right behind the Grunt.
            double[][] route1 = { {2.5, 2.5}, {2.5, 3.5}, {9.0, 3.5}, {10.0, 5.0}, {11.5, 5.5}, {11.5, 8.5}, {12.5, 10.5} };
            boolean[] collided1 = { false };
            Enemy spotter1 = walkRoute(display, 1, route1, 0, false, collided1);
            Player p1 = (Player)displayField(display, "player");
            check(spotter1 == null && p1.has_gun && !collided1[0], "Stealth L1: sneaking behind the Grunt to the pistol: spotted by " + where(spotter1)
                  + ", has gun " + p1.has_gun + (collided1[0] ? ", ROUTE CLIPS A WALL" : ""));
            Enemy l1_old = walkRoute(display, 1, route1, 0, true, collided1);
            check(l1_old != null, "Stealth L1: with the Grunt facing west (the old default) the same route is spotted");

            // Level 2 (lab): east along row 2, down column 11, east along row 6 to the pistol.
            double[][] route2 = { {2.5, 2.5}, {9.5, 2.5}, {9.5, 3.5}, {11.5, 3.5}, {11.5, 6.5}, {16.5, 6.5}, {17.5, 7.5} };
            for (double side : new double[] { 0, -0.25, 0.25 }) {
                boolean[] collided2 = { false };
                Enemy spotter2 = walkRoute(display, 2, route2, side, false, collided2);
                Player p2 = (Player)displayField(display, "player");
                check(spotter2 == null && p2.has_gun && !collided2[0], "Stealth L2: sneak route to the pistol" + (side == 0 ? "" : ", shifted " + side + " tiles")
                      + ": spotted by " + where(spotter2) + ", has gun " + p2.has_gun + (collided2[0] ? ", ROUTE CLIPS A WALL" : ""));
            }
            boolean[] c2 = { false };
            Enemy l2_west = walkRoute(display, 2, route2, 0, true, c2);
            check(l2_west != null, "Stealth L2: with every enemy facing west the same route is spotted (by " + where(l2_west) + "), so the facings matter");

            displayCall(display, "startLevel", 3);
            Player fresh = (Player)displayField(display, "player");
            AIContext ai = (AIContext)displayField(display, "ai");
            check(!fresh.has_gun && Combat.playerFire(fresh, ai) == 0 && fresh.fire_cooldown == 0, "Unarmed start: Space does nothing until the pistol is picked up");
        } catch (Exception ex) {
            check(false, "Stealth routes threw " + ex);
            ex.printStackTrace();
        }
    }

    // --- Actions ---

    private static void testRealActionPlans()
    {
        int[][] map = openRoom(14, 9);
        for (int y = 1; y <= 7; y++) map[y][9] = 1;  // a wall splitting the room...
        map[7][9] = 0;                               // ...with a gap at the bottom
        Player player = new Player(11.5, 2.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 6.5, 2.5, 0);

        g.alerted = true; g.time_since_seen = 1000; g.last_seen_x = player.x; g.last_seen_y = player.y;
        Planner.Decision d = decide(g, ctx, Actions.forEnemy(g), Goal.IDLE);
        check(d.goal == Goal.KILL_PLAYER && names(d.plan).equals("MoveToAttackPosition -> AcquireToken -> ShootPlayer"),
              "Real actions: player behind a wall, seen 1 s ago -> " + d);

        Enemy h = single(ctx, Archetype.GRUNT, 11.5, 6.5, -Math.PI / 2); // facing north, at the player
        h.update(16, ctx);
        d = decide(h, ctx, Actions.forEnemy(h), Goal.IDLE);
        check(h.can_see_player && d.goal == Goal.KILL_PLAYER && names(d.plan).equals("AcquireToken -> ShootPlayer"),
              "Real actions: sees the player in range -> " + d);

        map[7][9] = 1; // close the gap: the player's side is now unreachable
        Planner.Decision sealed = decide(g, ctx, Actions.forEnemy(g), Goal.IDLE);
        check(sealed.goal != Goal.KILL_PLAYER && sealed.goal != Goal.INVESTIGATE,
              "Real actions: no path to the player -> no chase or investigate plan (" + sealed + ")");
    }

    private static void testGoapFightGoals()
    {
        int[][] map = openRoom(14, 7);
        Player player = new Player(9.5, 3.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 5.5, 3.5, Math.PI); // facing away: hasn't noticed
        ctx.time = 10000;
        for (int i = 0; i < 20; i++) { ctx.time += 16; g.update(16, ctx); }
        boolean idle_first = g.goal == Goal.IDLE && g.currentAction() == Actions.IDLE;
        g.angle = 0;                                     // it turns around
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        int hp = player.health;
        for (int i = 0; i < 1500; i++) {
            ctx.time += 16;
            g.update(16, ctx);
            seen.add(g.goal + ":" + g.currentAction().name);
        }
        check(idle_first, "GOAP: an enemy that hasn't noticed the player runs Idle");
        check(seen.contains("KILL_PLAYER:AcquireToken") && seen.contains("KILL_PLAYER:ShootPlayer") && player.health < hp,
              "GOAP: after spotting, KillPlayer runs AcquireToken then ShootPlayer and lands hits (" + seen + ")");
    }

    private static void testThirdGruntFlanks()
    {
        int[][] map = openRoom(16, 11);
        Player player = new Player(11.5, 5.5, Math.PI);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        for (int i = 0; i < 3; i++)
            single(ctx, Archetype.GRUNT, 5.5, 3.5 + 2 * i, 0);
        ctx.time = 10000;
        int max_winding = 0;
        boolean flanked = false;
        double flanker_moved = 0;
        double[] last_x = new double[3], last_y = new double[3];
        for (int i = 0; i < 3; i++) { last_x[i] = enemies.get(i).x; last_y[i] = enemies.get(i).y; }
        for (int f = 0; f < 1250; f++) {           // 20 s
            ctx.time += 16;
            ctx.beginFrame();
            int winding = 0;
            for (int i = 0; i < 3; i++) {
                Enemy e = enemies.get(i);
                e.update(16, ctx);
                if (e.winding_up) winding++;
                if (e.currentAction() == Actions.FLANK_PLAYER) {
                    flanked = true;
                    flanker_moved += Math.hypot(e.x - last_x[i], e.y - last_y[i]);
                }
                last_x[i] = e.x; last_y[i] = e.y;
            }
            max_winding = Math.max(max_winding, winding);
        }
        check(max_winding <= 2, "GOAP tokens: 3 Grunts in view never wind up 3 at once (max " + max_winding + ")");
        check(flanked && flanker_moved > 1.0, String.format("GOAP tokens: a Grunt without a token flanks instead of standing (moved %.1f tiles while flanking)", flanker_moved));
    }

    private static void testAmbusherWithActions()
    {
        int[][] map = openRoom(16, 7);
        map[2][8] = 1; map[3][8] = 1; map[4][8] = 1; map[5][8] = 1; // wall with a gap at row 1
        Player player = new Player(12.5, 3.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy a = single(ctx, Archetype.AMBUSHER, 4.5, 3.5, 0);
        a.alerted = true; a.time_since_seen = 500; a.last_seen_x = player.x; a.last_seen_y = player.y;
        ctx.time = 10000;
        double start_x = a.x, start_y = a.y, farthest = 0;
        for (int i = 0; i < 600; i++) {
            ctx.time += 16;
            a.update(16, ctx);
            farthest = Math.max(farthest, Math.hypot(a.x - start_x, a.y - start_y));
        }
        check(farthest <= AITuning.AMBUSH_MAX_MOVE + 0.5, String.format("GOAP Ambusher: the player is out of sight 8+ tiles away; it stays near its spot (moved at most %.1f tiles)", farthest));

        int[][] open = openRoom(14, 7);
        Player p2 = new Player(10.5, 3.5, Math.PI);
        AIContext ctx2 = context(open, p2, new ArrayList<Enemy>());
        Enemy b = single(ctx2, Archetype.AMBUSHER, 3.5, 3.5, 0);
        ctx2.time = 10000;
        int hp = p2.health;
        boolean shot = false;
        for (int i = 0; i < 800 && !shot; i++) {
            ctx2.time += 16;
            b.update(16, ctx2);
            if (b.currentAction() == Actions.SHOOT_PLAYER) shot = true;
        }
        check(shot && b.x == 3.5, "GOAP Ambusher: shoots from its spot when the player is in range (health " + hp + " -> " + p2.health + ")");
    }

    private static void testStaggerDropsPlan()
    {
        int[][] map = openRoom(12, 5);
        Player player = new Player(8.5, 2.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 3.5, 2.5, 0);
        g.health = g.max_health = 100000;
        ctx.time = 10000;
        boolean interrupted = false;
        for (int attempt = 0; attempt < 60 && !interrupted; attempt++) {
            for (int i = 0; i < 300 && g.currentAction() != Actions.SHOOT_PLAYER; i++) { ctx.time += 16; g.update(16, ctx); }
            g.takeHit(1, ctx);
            if (g.stagger_timer > 0)
                interrupted = g.currentAction() == Actions.IDLE && !g.winding_up && !g.holds_token && ctx.tokens.held() == 0;
            for (int i = 0; i < 30; i++) { ctx.time += 16; g.update(16, ctx); }
        }
        check(interrupted, "GOAP stagger: drops the plan mid wind-up and gives back the token");
        boolean resumed = false;
        for (int i = 0; i < 300 && !resumed; i++) { ctx.time += 16; g.update(16, ctx); resumed = g.currentAction() == Actions.SHOOT_PLAYER; }
        check(resumed, "GOAP stagger: replans and shoots again afterwards");
    }

    private static void testBossOwnToken()
    {
        int[][] map = openRoom(14, 9);
        Player player = new Player(10.5, 4.5, Math.PI);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g1 = single(ctx, Archetype.GRUNT, 4.5, 2.5, 0);
        Enemy g2 = single(ctx, Archetype.GRUNT, 4.5, 6.5, 0);
        g1.can_see_player = g2.can_see_player = true;
        ctx.tokens.tryAcquire(g1, player);
        ctx.tokens.tryAcquire(g2, player);
        g1.dead = g2.dead = true;                        // hold both tokens and stay out of the way
        Enemy boss = single(ctx, Archetype.BOSS, 3.5, 4.5, 0);
        ctx.time = 10000;
        boolean boss_shot = false;
        for (int i = 0; i < 400 && !boss_shot; i++) { ctx.time += 16; boss.update(16, ctx); boss_shot = boss.winding_up; }
        check(boss_shot && ctx.tokens.held() == 2, "GOAP boss: winds up while both pool tokens are taken (own token)");
    }

    private static void testReplanBudget()
    {
        int[][] map = openRoom(20, 14);
        Player player = new Player(12.5, 7.0, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        for (int i = 0; i < 10; i++)
            single(ctx, Archetype.GRUNT, 4.5, 1.5 + i * 1.2, 0); // all spot the player on the same frame
        ctx.time = 10000;
        int[] engaged_after = new int[5];
        for (int f = 0; f < 5; f++) {
            ctx.beginFrame();
            ctx.time += 16;
            for (Enemy e : enemies) e.update(16, ctx);
            for (Enemy e : enemies) if (e.goal == Goal.KILL_PLAYER) engaged_after[f]++;
        }
        check(engaged_after[0] == AITuning.REPLANS_PER_FRAME && engaged_after[3] == 10,
              "GOAP budget: 10 enemies spotting at once replan 3 per frame (" + java.util.Arrays.toString(engaged_after) + ")");
    }

    // --- Sound, calling allies, influence maps, cover, flee ---

    private static void testSoundFlood()
    {
        // Two rooms joined by a doorway at (6, 1); a wall at x = 6 otherwise.
        int[][] map = openRoom(13, 7);
        for (int y = 1; y < 6; y++) map[y][6] = 1;
        map[1][6] = 0;
        SoundMap sm = new SoundMap();
        sm.flood(map, 3, 3, 12);
        check(sm.reached(9, 3) >= 0 && sm.reached(9, 3) == 10, "Sound: bends around the wall through the doorway (10 steps, straight line is 6)");
        check(sm.reached(6, 3) == -1, "Sound: doesn't pass through walls");
        sm.flood(map, 3, 3, 8);
        check(sm.reached(9, 3) == -1 && sm.reached(7, 1) >= 0, "Sound: an enemy gun (8) reaches the doorway but not the far side of the next room");
        map[1][6] = 6; // close the doorway with a door
        sm.flood(map, 3, 3, 12);
        check(sm.reached(9, 3) == -1, "Sound: a closed door stops it");
    }

    private static void testHearingRules()
    {
        int[][] map = openRoom(14, 7);
        map[1][7] = 1; map[2][7] = 1; map[3][7] = 1; map[4][7] = 1; // wall with a gap at the bottom
        Player player = new Player(2.5, 2.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 9.5, 4.5, 0);        // behind the wall, 11 steps around it
        Enemy ambusher = single(ctx, Archetype.AMBUSHER, 9.5, 3.5, 0);  // behind the wall, deaf
        Enemy far = single(ctx, Archetype.GRUNT, 12.5, 1.5, 0);         // 17 steps around the wall
        player.has_gun = true;
        Combat.playerFire(player, ctx);
        boolean not_yet = !grunt.alerted && ctx.sound.pendingCount() == 1;
        ctx.beginFrame();
        check(not_yet && grunt.alerted && grunt.heard_x == player.x, "Hearing: the player's shot is heard next frame, around the wall");
        check(!ambusher.alerted, "Hearing: Ambushers ignore sound");
        check(!far.alerted, "Hearing: 17 steps away (around the wall) is out of the pistol's 12");

        // An enemy's own shot: others hear it, the shooter doesn't.
        AIContext ctx2 = context(openRoom(10, 5), new Player(8.5, 2.5, 0), new ArrayList<Enemy>());
        Enemy shooter = single(ctx2, Archetype.GRUNT, 1.5, 2.5, 0);
        Enemy buddy = single(ctx2, Archetype.GRUNT, 3.5, 1.5, Math.PI);
        ctx2.sound.emit(shooter.x, shooter.y, AITuning.SOUND_ENEMY_GUN, shooter);
        ctx2.beginFrame();
        check(buddy.alerted && !shooter.alerted, "Hearing: an enemy's gunshot alerts others, not the shooter");
    }

    private static void testInvestigateGunshot()
    {
        // Player shoots in one room; a Grunt in the next room comes around the wall and engages.
        int[][] map = openRoom(16, 8);
        for (int y = 1; y < 6; y++) map[y][8] = 1;     // wall, gap at row 6
        Player player = new Player(4.5, 3.5, 0);
        player.health = 100000;
        player.has_gun = true;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 10.5, 4.5, 0);  // 11 steps around the wall
        ctx.time = 10000;
        Combat.playerFire(player, ctx);
        java.util.LinkedHashSet<String> goals = new java.util.LinkedHashSet<String>();
        for (int f = 0; f < 900; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            g.update(16, ctx);
            goals.add(g.goal + ":" + g.currentAction().name);
            if (g.can_see_player && g.goal == Goal.KILL_PLAYER) break;
        }
        check(goals.contains("INVESTIGATE:Investigate") && g.can_see_player && g.goal == Goal.KILL_PLAYER,
              "Hearing: a gunshot behind a wall -> Investigate, then on sight KillPlayer (" + goals + ")");
    }

    private static void testAlertAllies()
    {
        int[][] map = openRoom(20, 9);
        for (int y = 1; y < 8; y++) map[y][10] = 1;    // a full wall: the ally can't see or reach the player
        Player player = new Player(7.5, 4.5, Math.PI);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy caller = single(ctx, Archetype.GRUNT, 2.5, 4.5, 0);
        Enemy ally = single(ctx, Archetype.GRUNT, 12.5, 4.5, 0);     // 10 tiles from the caller, behind the wall
        Enemy too_far = single(ctx, Archetype.GRUNT, 18.5, 4.5, 0);  // 16 tiles away
        ctx.time = 10000;
        java.util.ArrayList<String> caller_actions = new java.util.ArrayList<String>();
        double ally_alerted_at = -1, first_shot_at = -1;
        for (int f = 0; f < 400; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            for (Enemy e : enemies) e.update(16, ctx);
            String a = caller.currentAction().name;
            if (caller_actions.isEmpty() || !caller_actions.get(caller_actions.size() - 1).equals(a)) caller_actions.add(a);
            if (ally.alerted && ally_alerted_at < 0) ally_alerted_at = ctx.time;
            if (caller.winding_up && first_shot_at < 0) first_shot_at = ctx.time;
        }
        String seq = String.join(" > ", caller_actions);
        check(seq.contains("AlertAllies > AcquireToken") && ally_alerted_at > 0 && ally_alerted_at < first_shot_at,
              "AlertAllies: on sight the Grunt calls first, then shoots (" + seq + ")");
        check(ally.alerted && Math.abs(ally.heard_x - player.x) < 0.01 && !too_far.alerted,
              "AlertAllies: the ally within 10 tiles learns where the player is; one 16 tiles away doesn't");
        check(caller.called_allies && !caller.currentAction().name.equals("AlertAllies"), "AlertAllies: it calls once per engagement");
    }

    private static void testInfluenceMap()
    {
        // 15 x 11 room, player at (7.5, 5.5) facing east, a 1x1 pillar at (10, 5) and one at (4, 2).
        int[][] map = openRoom(15, 11);
        map[5][10] = 1;
        Player player = new Player(7.5, 5.5, 0);
        AIContext ctx = context(map, player, new ArrayList<Enemy>());
        ctx.influence.recompute(ctx);
        InfluenceMap m = ctx.influence;
        check(m.danger[5][8] > m.danger[5][9] && m.danger[5][9] > 0 && m.danger[5][11] == 0,
              "Influence: danger falls off with distance and is 0 behind the pillar");
        check(m.cover[5][11] > 0 && m.cover[5][11] == m.cover[5][11] && m.cover[3][9] == 0,
              "Influence: the tile behind the pillar is cover; open visible tiles aren't (cover " + m.cover[5][11] + ")");
        check(m.flank[5][2] > 0 && m.flank[5][12 - 0] == 0, "Influence: tiles behind the player are flank tiles, tiles ahead aren't (flank " + m.flank[5][2] + ")");
        check(m.flank[5][6] == 0 && m.cover[5][6] == 0, "Influence: nothing closer than 3 tiles counts as cover or flank");
        double t0 = System.nanoTime();
        for (int i = 0; i < 100; i++) ctx.influence.recompute(ctx);
        double ms = (System.nanoTime() - t0) / 1e6 / 100;
        check(ms < 2.0, String.format("Influence: a full recompute takes %.2f ms on a 15x11 room", ms));
    }

    private static void testTakeCover()
    {
        // A badly hurt Skirmisher in the open with a pillar nearby: it hides behind the pillar.
        int[][] map = openRoom(16, 11);
        map[4][6] = 1; map[5][6] = 1; map[6][6] = 1;   // a 3-tile wall segment
        Player player = new Player(12.5, 5.5, Math.PI);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy sk = single(ctx, Archetype.SKIRMISHER, 7.5, 2.5, 0);
        sk.health = 5;
        ctx.time = 10000;
        boolean was_survive = false;
        for (int f = 0; f < 400; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            sk.update(16, ctx);
            if (sk.goal == Goal.SURVIVE) was_survive = true;
        }
        boolean hidden = !LineOfSight.clear(map, player.x, player.y, sk.x, sk.y);
        check(was_survive && hidden, String.format("TakeCover: a badly hurt Skirmisher in view hides from the player (now at %.1f, %.1f)", sk.x, sk.y));
    }

    private static void testFleeWithoutCover()
    {
        // A long open hall: no walls to hide behind near the middle, so Survive has to run.
        int[][] map = openRoom(34, 5);
        Player player = new Player(10.5, 2.5, 0);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy sk = single(ctx, Archetype.SKIRMISHER, 15.5, 2.5, Math.PI);
        sk.health = 3;
        ctx.time = 10000;
        double start = Math.hypot(sk.x - player.x, sk.y - player.y);
        boolean fled = false;
        for (int f = 0; f < 600; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            sk.update(16, ctx);
            if (sk.currentAction() == Actions.FLEE) fled = true;
        }
        double end = Math.hypot(sk.x - player.x, sk.y - player.y);
        check(fled && end > start + 4, String.format("Flee: with no cover nearby a hurt Skirmisher runs away (%.1f -> %.1f tiles from the player)", start, end));
    }

    @SuppressWarnings("unchecked")
    private static void testLevelSounds()
    {
        Display display;
        try {
            display = new Display();
        } catch (Throwable t) {
            System.out.println("SKIP  Level sounds (couldn't build Display: " + t + ")");
            return;
        }
        try {
            // Sneak to the pistol (silent), then fire one shot from the nook: nearby enemies come.
            double[][] route3 = { {2.5, 2.5}, {2.5, 3.5}, {11.5, 3.5}, {11.5, 9.5}, {16.5, 9.5}, {16.5, 10.5} };
            Enemy spotter = walkRoute(display, 3, route3, 0, false, new boolean[1]);
            ArrayList<Enemy> enemies = (ArrayList<Enemy>)displayField(display, "enemies");
            AIContext ai = (AIContext)displayField(display, "ai");
            Player p = (Player)displayField(display, "player");
            int alerted_before = 0;
            for (Enemy e : enemies) if (e.alerted) alerted_before++;
            ai.beginFrame();
            alerted_before = 0;
            for (Enemy e : enemies) if (e.alerted) alerted_before++;
            p.fire_cooldown = 0;
            Combat.playerFire(p, ai);
            ai.beginFrame();
            int heard = 0, ambushers_heard = 0;
            for (Enemy e : enemies) { if (e.alerted) heard++; if (e.alerted && e.ambush) ambushers_heard++; }
            check(spotter == null && alerted_before == 0 && heard >= 3 && ambushers_heard == 0,
                  "Level 3: the sneak stays silent; one pistol shot from the nook alerts " + heard + " enemies (no Ambushers)");

            // Unlocking the key door makes noise: the boss room hears it.
            displayCall(display, "startLevel", 3);
            p = (Player)displayField(display, "player");
            ai = (AIContext)displayField(display, "ai");
            enemies = (ArrayList<Enemy>)displayField(display, "enemies");
            Enemy boss = (Enemy)displayField(display, "boss");
            p.keys = 1;
            p.x = 23.8; p.y = 17.5;               // touching the door at (24, 17)
            displayCall(display, "checkDoor");
            int[][] map = (int[][])displayField(display, "current_map");
            ai.beginFrame();
            check(map[17][24] == 0 && boss.alerted, "Level 3: unlocking the boss-room door alerts the boss through the sound flood");
        } catch (Exception ex) {
            check(false, "Level sounds threw " + ex);
            ex.printStackTrace();
        }
    }

    // --- Shotgun, health packs, morale, infighting ---

    private static void tickPlayer(Player p, double ms)
    {
        for (double t = 0; t < ms; t += 16)
            p.update(16, new Input(), new int[][] { {0} });
    }

    private static void testWeaponsAndSwitching()
    {
        int[][] map = openRoom(12, 5);
        Player p = new Player(1.5, 2.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        check(!p.armed() && p.ammo == 0 && Combat.playerFire(p, ctx) == 0, "Weapons: start unarmed with 0 shells");

        p.has_gun = true;
        p.switchTo(Weapon.PISTOL, false);
        tickPlayer(p, 320);
        p.pickUpShotgun();
        check(p.weapon == Weapon.SHOTGUN && p.ammo == 8, "Weapons: the shotgun pickup gives 8 shells and switches to it");
        check(Combat.playerFire(p, ctx) == 0 && p.ammo == 8, "Weapons: no firing during the 300 ms switch");
        tickPlayer(p, 320);

        Enemy g = single(ctx, Archetype.GRUNT, 4.5, 2.5, Math.PI); // 3 tiles: inside full-damage range
        g.health = g.max_health;
        Combat.playerFire(p, ctx);
        check(g.dead && p.ammo == 7, "Shotgun: a close full hit (7 x 10 = 70) kills a Grunt in one shot, 1 shell used");
        Enemy far = single(ctx, Archetype.GRUNT, 10.5, 2.5, Math.PI); // 9 tiles: pellets at 40%
        tickPlayer(p, 1000);
        Combat.playerFire(p, ctx);
        check(!far.dead && far.health >= far.max_health - 35, "Shotgun: at 9 tiles pellets fall off to 40% (Grunt left with " + far.health + ")");

        p.ammo = 1;
        tickPlayer(p, 1000);
        Combat.playerFire(p, ctx);
        boolean switched = p.weapon == Weapon.PISTOL && p.auto_switched && p.switch_timer > 0 && p.outOfShells();
        check(switched, "Weapons: the last shell switches back to the pistol automatically (300 ms)");
        tickPlayer(p, 1000);
        p.pickUpShells();
        check(p.weapon == Weapon.SHOTGUN && p.ammo == AITuning.AMMO_PICKUP_SHELLS && !p.auto_switched, "Weapons: shells picked up after running dry switch back to the shotgun");
        tickPlayer(p, 400);
        p.select(Weapon.PISTOL);
        p.ammo = 0;
        p.pickUpShells();
        check(p.weapon == Weapon.PISTOL, "Weapons: a player who chose the pistol stays on it when picking up shells");
        p.ammo = 0;
        check(!p.select(Weapon.SHOTGUN) && p.weapon == Weapon.PISTOL, "Weapons: key 2 with no shells does nothing (dry click)");

        Player no_pistol = new Player(1.5, 2.5, 0);
        no_pistol.pickUpShotgun();
        no_pistol.ammo = 1;
        tickPlayer(no_pistol, 400);
        AIContext ctx2 = context(map, no_pistol, new ArrayList<Enemy>());
        Combat.playerFire(no_pistol, ctx2);
        tickPlayer(no_pistol, 1000);
        boolean dry_click = Combat.playerFire(no_pistol, ctx2) == 0 && no_pistol.weapon == Weapon.SHOTGUN && no_pistol.ammo == 0;
        check(dry_click, "Weapons: shotgun but no pistol yet: running dry leaves the empty shotgun (dry click)");
    }

    private static void testShotgunLouder()
    {
        int[][] map = openRoom(20, 3);
        Player p = new Player(1.5, 1.5, Math.PI);               // shooting at the wall, away from the enemy
        p.has_gun = true;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        Enemy e = single(ctx, Archetype.GRUNT, 14.5, 1.5, 0); // 13 steps away, facing away
        Combat.playerFire(p, ctx);
        ctx.beginFrame();
        boolean pistol_heard = e.alerted;
        p.pickUpShotgun();
        tickPlayer(p, 1000);
        Combat.playerFire(p, ctx);
        ctx.beginFrame();
        check(!pistol_heard && e.alerted, "Sound: the shotgun (14) is heard 13 steps away, the pistol (12) isn't");
    }

    private static void testKeepAwayFromShotgun()
    {
        int[][] map = openRoom(18, 9);
        Player p = new Player(8.5, 4.5, Math.PI);
        p.health = 100000;
        p.pickUpShotgun();
        tickPlayer(p, 400);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 5.5, 4.5, 0); // 3 tiles away, facing the player
        ctx.time = 10000;
        double closest = 99, first_shot_distance = -1;
        for (int f = 0; f < 600; f++) {
            ctx.time += 16;
            g.update(16, ctx);
            if (g.winding_up && first_shot_distance < 0) first_shot_distance = Math.hypot(g.x - p.x, g.y - p.y);
        }
        check(first_shot_distance >= AITuning.SHOTGUN_KEEP_AWAY - 0.3, String.format("AI vs shotgun: a Grunt 3 tiles from a loaded shotgun backs off and shoots from %.1f tiles", first_shot_distance));

        Player p2 = new Player(8.5, 4.5, Math.PI);
        p2.has_gun = true;
        p2.health = 100000;
        AIContext ctx2 = context(openRoom(18, 9), p2, new ArrayList<Enemy>());
        Enemy g2 = single(ctx2, Archetype.GRUNT, 5.5, 4.5, 0);
        ctx2.time = 10000;
        double start_x = g2.x, moved = 0;
        boolean shot = false;
        for (int f = 0; f < 300 && !shot; f++) {
            ctx2.time += 16;
            g2.update(16, ctx2);
            moved = Math.max(moved, Math.abs(g2.x - start_x));
            shot = g2.winding_up;
        }
        check(shot && moved < 0.3, "AI vs pistol: the same Grunt just shoots from where it stands");
    }

    private static void testOutOfShellsPressure()
    {
        AIContext ctx = planningContext();
        Enemy e = single(ctx, Archetype.GRUNT, 2.5, 5.5, 0);
        e.can_see_player = true; e.alerted = true; e.time_since_seen = 0;
        long state = WorldState.sense(e, ctx);
        double normal = Goal.KILL_PLAYER.utility(e, state, ctx);
        ctx.player.has_gun = true;
        ctx.player.has_shotgun = true;
        ctx.player.switchTo(Weapon.PISTOL, true); // ran dry
        double dry = Goal.KILL_PLAYER.utility(e, state, ctx);
        check(near(dry, normal + AITuning.OUT_OF_SHELLS_KILL_BONUS), String.format("AI vs empty shotgun: KillPlayer %.1f -> %.1f when the player runs dry", normal, dry));
    }

    private static void testHealthContest()
    {
        int[][] map = openRoom(14, 7);
        Player p = new Player(12.5, 3.5, Math.PI);
        p.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        Item pack = new Item(2.5, 5.5, Item.HEALTH);
        ctx.items = new Item[] { pack };
        Enemy sk = single(ctx, Archetype.SKIRMISHER, 5.5, 3.5, 0);
        sk.health = 10; sk.morale = 0.7; // hurt (the low-health morale hit already taken)
        ctx.time = 10000;
        boolean went_for_it = false;
        for (int f = 0; f < 400 && !pack.taken; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            sk.update(16, ctx);
            if (sk.goal == Goal.HEAL) went_for_it = true;
        }
        check(went_for_it && pack.taken && sk.health == Math.min(sk.max_health, 10 + AITuning.HEAL_AMOUNT),
              "Health contest: a hurt Skirmisher runs for the pack and takes it (+30, max 35); the player can't have it now");

        Item far_pack = new Item(2.5, 5.5, Item.HEALTH);
        AIContext ctx2 = context(openRoom(30, 7), new Player(25.5, 3.5, Math.PI), new ArrayList<Enemy>());
        ctx2.items = new Item[] { far_pack };
        Enemy sk2 = single(ctx2, Archetype.SKIRMISHER, 15.5, 3.5, 0);
        sk2.health = 10;
        check(Actions.findPack(sk2, ctx2) == null, "Health contest: packs more than 8 path tiles away don't count");
    }

    private static void testMorale()
    {
        int[][] map = openRoom(24, 9);
        Player p = new Player(20.5, 4.5, Math.PI);
        p.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        Enemy victim = single(ctx, Archetype.GRUNT, 10.5, 4.5, 0);
        Enemy grunt = single(ctx, Archetype.GRUNT, 9.5, 2.5, 0);
        Enemy sk = single(ctx, Archetype.SKIRMISHER, 9.5, 6.5, 0);
        Enemy boss = single(ctx, Archetype.BOSS, 8.5, 4.5, 0);
        Enemy distant = single(ctx, Archetype.GRUNT, 1.5, 1.5, 0); // 9+ tiles from the victim
        victim.takeHit(1000, ctx);
        check(near(grunt.morale, 0.7) && near(sk.morale, 0.55) && boss.morale == 1.0 && distant.morale == 1.0,
              String.format("Morale: an ally dying within 8 tiles: Grunt 0.7, Skirmisher 0.55 (1.5x), boss %.1f, distant Grunt %.1f", boss.morale, distant.morale));

        Enemy hurt = single(ctx, Archetype.GRUNT, 4.5, 4.5, 0);
        hurt.takeHit(35, ctx);              // 15/50 = 30%: below 35%
        double once = hurt.morale;
        hurt.takeHit(1, ctx);
        check(near(once, 0.8) && near(hurt.morale, 0.8), "Morale: dropping below 35% health costs 0.2, once");

        // Break, run, recover out of sight, come back. A wall splits the room so it can get out of view.
        int[][] split = openRoom(24, 9);
        for (int y = 1; y < 7; y++) split[y][12] = 1;   // gap at row 7
        Player p2 = new Player(18.5, 4.5, Math.PI);
        p2.health = 100000;
        ArrayList<Enemy> list2 = new ArrayList<Enemy>();
        AIContext ctx2 = context(split, p2, list2);
        Enemy runner = single(ctx2, Archetype.SKIRMISHER, 14.5, 3.5, 0);
        runner.loseMorale(0.5);             // 1 - 0.75 = 0.25: broken
        runner.alerted = true;
        ctx2.time = 10000;
        boolean fled = false, rejoined = false, recovered = false;
        double broke_at = ctx2.time, rejoined_at = -1;
        for (int f = 0; f < 2500 && !rejoined; f++) {   // up to 40 s
            ctx2.time += 16;
            ctx2.beginFrame();
            runner.update(16, ctx2);
            if (runner.goal == Goal.FLEE) fled = true;
            if (fled && runner.morale > 0.6) recovered = true;
            if (recovered && !runner.broken && runner.goal != Goal.FLEE) { rejoined = true; rejoined_at = ctx2.time; }
        }
        check(fled && recovered, String.format("Morale: a broken Skirmisher flees out of sight and recovers +0.05/s (morale %.2f)", runner.morale));
        check(rejoined, String.format("Morale: once back over 0.6 it rejoins the fight (%.0f s after breaking, goal %s)", (rejoined_at - broke_at) / 1000, runner.goal));
    }

    private static void testInfighting()
    {
        int[][] map = openRoom(16, 7);
        Player p = new Player(12.5, 3.5, Math.PI);
        p.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        Enemy grunt = single(ctx, Archetype.GRUNT, 2.5, 3.5, 0);
        Enemy sk = single(ctx, Archetype.SKIRMISHER, 7.5, 3.6, Math.PI); // standing in the Grunt's line of fire
        check(grunt.enemyInLineOfFire(ctx) == sk, "Infighting: the Skirmisher is in the Grunt's line of fire");

        // Force hits until one lands on the Skirmisher.
        grunt.can_see_player = true;
        grunt.shots_this_sighting = 1;
        grunt.visible_time = 5000;
        int hp_before = p.health;
        for (int i = 0; i < 50 && sk.grudge == null; i++)
            grunt.fire(ctx);
        check(sk.grudge == grunt && sk.health < sk.max_health && p.health == hp_before, "Infighting: the shot hits the Skirmisher instead, and it holds a grudge against the Grunt");

        sk.alerted = true;
        Planner.Decision d = decide(sk, ctx, Actions.forEnemy(sk), Goal.IDLE);
        check(d.goal == Goal.REVENGE && names(d.plan).equals("AttackGrudge"), "Infighting: Revenge becomes its top goal -> " + d);

        Enemy g2 = single(ctx, Archetype.GRUNT, 5.5, 1.5, 0);
        g2.takeHitFrom(5, grunt, ctx);
        check(g2.grudge == null, "Infighting: the same archetype doesn't hold grudges");

        // Let them fight: the Skirmisher shoots back, which gives the Grunt a grudge in return.
        sk.health = 1000; sk.max_health = 1000;
        ctx.time = 10000;
        boolean grudge_back = false;
        for (int f = 0; f < 600 && !grudge_back; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            sk.update(16, ctx);
            sk.grudge_timer = AITuning.GRUDGE_MS; // keep the grudge alive for this test
            grudge_back = grunt.grudge == sk;
        }
        check(grudge_back, "Infighting: the Skirmisher fires back at the Grunt, which now holds a grudge too");
        sk.grudge_timer = 0;
        sk.update(16, ctx);
        check(sk.grudge == null, "Infighting: grudges end after 6 s");
    }

    // --- Squads, roles, suppressing fire ---

    private static AIContext squadContext(int[][] map, Player p, ArrayList<Enemy> enemies)
    {
        AIContext ctx = context(map, p, enemies);
        ctx.squads = Squad.form(enemies, ctx.nav);
        return ctx;
    }

    private static void testSquadFormation()
    {
        // A-B 4 tiles, B-C 5 tiles (A-C 9: linked through B); D far away; E close to D in a straight line
        // but behind a wall (12 walking tiles).
        int[][] map = openRoom(30, 9);
        for (int y = 1; y < 7; y++) map[y][20] = 1;      // wall with a gap at row 7
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy a = new Enemy(Archetype.SKIRMISHER, 2.5, 2.5, 0);
        Enemy b = new Enemy(Archetype.GRUNT, 6.5, 2.5, 0);
        Enemy c = new Enemy(Archetype.GRUNT, 11.5, 2.5, 0);
        Enemy d = new Enemy(Archetype.GRUNT, 18.5, 1.5, 0);
        Enemy e = new Enemy(Archetype.GRUNT, 22.5, 1.5, 0);
        enemies.add(a); enemies.add(b); enemies.add(c); enemies.add(d); enemies.add(e);
        List<Squad> squads = Squad.form(enemies, new NavGrid(map));
        check(a.squad == b.squad && b.squad == c.squad, "Squads: links chain (A-B 4 tiles, B-C 5 tiles: one squad though A-C is 9)");
        check(d.squad != c.squad && e.squad != d.squad && squads.size() == 3, "Squads: 6+ walking tiles apart, or close but behind a wall, means separate squads (" + squads.size() + " squads)");
        check(a.squad.leader == b && d.squad.leader == d, "Squads: the leader is the first Grunt in the squad");
    }

    private static void testSquadRoles()
    {
        int[][] map = openRoom(18, 11);
        Player p = new Player(13.5, 5.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy g1 = new Enemy(Archetype.GRUNT, 5.5, 3.5, 0);
        Enemy amb = new Enemy(Archetype.AMBUSHER, 5.5, 5.5, 0);
        Enemy g2 = new Enemy(Archetype.GRUNT, 5.5, 7.5, 0);
        Enemy g3 = new Enemy(Archetype.GRUNT, 3.5, 5.5, 0);
        enemies.add(g1); enemies.add(amb); enemies.add(g2); enemies.add(g3);
        AIContext ctx = squadContext(map, p, enemies);
        g1.alerted = true; g1.time_since_seen = 0;
        ctx.time = 10000;
        ctx.beginFrame();
        check(g1.role == Squad.Role.NONE, "Roles: none while fewer than 2 members are alerted");
        for (Enemy e : enemies) e.update(16, ctx);      // everyone sees the player
        ctx.time += AITuning.ROLES_INTERVAL_MS;
        ctx.beginFrame();
        int flankers = 0;
        for (Enemy e : enemies) if (e.role == Squad.Role.FLANKER) flankers++;
        check(amb.role == Squad.Role.SUPPRESSOR, "Roles: the suppressor is the most accurate member that sees the player (the Ambusher, 0.75)");
        check(flankers == 2, "Roles: two flankers (" + flankers + "), everyone else no role");
    }

    private static void testSuppressAndPin()
    {
        int[][] map = openRoom(18, 11);
        Player p = new Player(13.5, 5.5, Math.PI);
        p.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy sup = new Enemy(Archetype.GRUNT, 6.5, 5.5, 0);
        Enemy mate = new Enemy(Archetype.GRUNT, 5.5, 2.5, 0);
        enemies.add(sup); enemies.add(mate);
        AIContext ctx = squadContext(map, p, enemies);
        ctx.time = 10000;
        java.util.LinkedHashSet<String> seq = new java.util.LinkedHashSet<String>();
        int shots = 0; double burst_start = -1, burst_end = -1;
        boolean pinned_seen = false, held_during_burst = true;
        int hp = p.health;
        for (int f = 0; f < 600; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            int before = ctx.sound.pendingCount();
            sup.update(16, ctx);
            mate.update(16, ctx);
            if (sup.currentAction() == Actions.SUPPRESS_FIRE) {
                if (burst_start < 0) burst_start = ctx.time;
                if (burst_end < 0 || burst_end == ctx.time - 16) burst_end = ctx.time; // the first burst only
                if (!sup.winding_up && !sup.holds_token) held_during_burst = false;
            }
            if (sup.squad.playerPinned(ctx)) pinned_seen = true;
            seq.add(sup.goal + ":" + sup.currentAction().name);
        }
        check(seq.contains("PIN:AcquireToken") && seq.contains("PIN:SuppressFire"), "SuppressFire: the suppressor's Pin goal runs AcquireToken then SuppressFire (" + seq + ")");
        check(pinned_seen && held_during_burst, "SuppressFire: it pins the player (PLAYER_PINNED) and holds its token for the whole burst");
        double first = burst_end - burst_start + 16;
        check(first >= AITuning.WINDUP_MS + AITuning.SUPPRESS_DURATION_MS - 32 && first <= AITuning.WINDUP_MS + AITuning.SUPPRESS_DURATION_MS + 64,
              String.format("SuppressFire: one burst = 400 ms wind-up + 2 s of fire (%.0f ms)", first));
    }

    private static void testFlankersFlank()
    {
        // A squad of 3 Grunts in front of a player who faces them: flankers head for tiles beside or behind.
        int[][] map = openRoom(22, 15);
        Player p = new Player(14.5, 7.5, Math.PI);
        p.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        for (int i = 0; i < 3; i++) enemies.add(new Enemy(Archetype.GRUNT, 6.5, 5.5 + 2 * i, 0));
        AIContext ctx = squadContext(map, p, enemies);
        ctx.time = 10000;
        boolean flanked_and_shot = false;
        double best_angle = 0;
        for (int f = 0; f < 1500 && !flanked_and_shot; f++) {
            ctx.time += 16;
            ctx.beginFrame();
            for (Enemy e : enemies) {
                e.update(16, ctx);
                double ang = Math.toDegrees(Math.abs(Enemy.angleDifference(Math.atan2(e.y - p.y, e.x - p.x), p.angle)));
                if (e.role == Squad.Role.FLANKER) best_angle = Math.max(best_angle, ang);
                if (e.role == Squad.Role.FLANKER && ang > 90 && e.winding_up) flanked_and_shot = true;
            }
        }
        check(best_angle > 90, String.format("Flankers: a flanker gets more than 90 degrees off the player's facing (%.0f)", best_angle));
        check(flanked_and_shot, "Flankers: once in a flank position it shoots from there");
    }

    private static void testSquadBlackboard()
    {
        int[][] map = openRoom(20, 9);
        for (int y = 1; y < 6; y++) map[y][10] = 1;     // wall, gap at the bottom
        Player p = new Player(5.5, 2.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy spotter = new Enemy(Archetype.GRUNT, 2.5, 2.5, 0);         // sees the player
        Enemy mate = new Enemy(Archetype.GRUNT, 6.5, 6.5, Math.PI / 2);  // facing away, same squad
        enemies.add(spotter); enemies.add(mate);
        AIContext ctx = squadContext(map, p, enemies);
        check(spotter.squad == mate.squad, "Blackboard: both in one squad");
        mate.hear(9.5, 6.5);                             // alerted, but no sighting of its own
        ctx.time = 10000;
        spotter.update(16, ctx);
        mate.update(16, ctx);
        check(Math.abs(mate.last_seen_x - p.x) < 0.01 && mate.time_since_seen < 100, "Blackboard: an alerted squadmate that can't see the player uses the squad's freshest sighting");
    }

    private static void testLeaderDeath()
    {
        int[][] map = openRoom(30, 9);
        Player p = new Player(25.5, 4.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy leader = new Enemy(Archetype.GRUNT, 5.5, 4.5, 0);
        Enemy near = new Enemy(Archetype.GRUNT, 7.5, 4.5, 0);   // within 8 tiles
        Enemy sk = new Enemy(Archetype.SKIRMISHER, 9.5, 4.5, 0);
        Enemy far = new Enemy(Archetype.GRUNT, 14.5, 4.5, 0);   // same squad (chained), 9 tiles away
        enemies.add(leader); enemies.add(near); enemies.add(sk); enemies.add(far);
        AIContext ctx = squadContext(map, p, enemies);
        check(leader.squad.leader == leader && far.squad == leader.squad, "Leader: the first Grunt leads a 4-member squad");
        leader.takeHit(1000, ctx);
        check(near(near.morale, 0.3) && near(far.morale, 0.6) && sk.morale == 0.0,
              String.format("Leader: its death costs every member 0.4, plus 0.3 within 8 tiles (near %.2f, far %.2f, Skirmisher %.2f after 1.5x)", near.morale, far.morale, sk.morale));
        far.alerted = true; far.can_see_player = true; far.time_since_seen = 0;
        Planner.Decision d = Planner.decide(sk, ctx, WorldState.sense(sk, ctx), Actions.forEnemy(sk), Goal.IDLE);
        check(sk.broken && d.goal == Goal.FLEE, "Leader: the Skirmisher breaks and flees -> " + d.goal);
    }

    private static void testSquadOnlyAlerts()
    {
        int[][] map = openRoom(30, 9);
        for (int y = 1; y < 8; y++) map[y][12] = 1;     // a full wall: the other squad is out of reach
        Player p = new Player(8.5, 4.5, Math.PI);
        p.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy caller = new Enemy(Archetype.GRUNT, 3.5, 4.5, 0);
        Enemy mate = new Enemy(Archetype.GRUNT, 3.5, 7.5, Math.PI);  // same squad, facing away
        Enemy stranger = new Enemy(Archetype.GRUNT, 13.5, 4.5, 0);   // 10 tiles, other side of the wall
        enemies.add(caller); enemies.add(mate); enemies.add(stranger);
        AIContext ctx = squadContext(map, p, enemies);
        ctx.time = 10000;
        for (int f = 0; f < 200; f++) { ctx.time += 16; ctx.beginFrame(); for (Enemy e : enemies) e.update(16, ctx); }
        check(caller.called_allies && mate.alerted && !stranger.alerted, "AlertAllies: calls its own squad only (the enemy 10 tiles away in another squad stays unaware)");
    }

    @SuppressWarnings("unchecked")
    private static void testLevelSquads()
    {
        Display display;
        try {
            display = new Display();
        } catch (Throwable t) {
            System.out.println("SKIP  Level squads (couldn't build Display: " + t + ")");
            return;
        }
        try {
            displayCall(display, "startLevel", 2);
            AIContext ai2 = (AIContext)displayField(display, "ai");
            ArrayList<Enemy> l2 = (ArrayList<Enemy>)displayField(display, "enemies");
            int[] counts = new int[Archetype.values().length];
            for (Enemy e : l2) counts[e.type.ordinal()]++;
            int in_squads = 0;
            for (Squad sq : ai2.squads) in_squads += sq.members.size();
            check(l2.size() == 14 && counts[Archetype.GRUNT.ordinal()] == 10 && counts[Archetype.SKIRMISHER.ordinal()] == 3
                  && counts[Archetype.AMBUSHER.ordinal()] == 1 && displayField(display, "boss") == null && in_squads == 14,
                  "Level 2: 14 enemies (10 Grunts, 3 Skirmishers, 1 Ambusher, no boss) in " + ai2.squads.size() + " squads");
            boolean open_spawns = true;
            for (Enemy e : l2) if (ai2.map[(int)e.y][(int)e.x] != 0 || ai2.nav.findPath(2, 2, (int)e.x, (int)e.y).isEmpty()) open_spawns = false;
            check(open_spawns, "Level 2: every enemy spawns on an open tile reachable from the start");

            displayCall(display, "startLevel", 3);
            AIContext ai = (AIContext)displayField(display, "ai");
            ArrayList<Enemy> enemies = (ArrayList<Enemy>)displayField(display, "enemies");
            Enemy boss = (Enemy)displayField(display, "boss");
            boolean everyone_once = true;
            int total = 0;
            for (Squad sq : ai.squads) total += sq.members.size();
            for (Enemy e : enemies) if (e.squad == null || !e.squad.members.contains(e)) everyone_once = false;
            boolean boss_room_sealed = true;
            for (Enemy m : boss.squad.members) if (m.x < 25) boss_room_sealed = false;
            check(everyone_once && total == enemies.size(), "Level 3: every enemy is in exactly one of " + ai.squads.size() + " squads");
            check(boss_room_sealed && boss.squad.members.size() == 3, "Level 3: the boss room (behind the locked door) is its own squad: boss + 2 Grunts");
        } catch (Exception ex) {
            check(false, "Level squads threw " + ex);
            ex.printStackTrace();
        }
    }

    // --- Bug fixes ---

    private static void testOffscreenWalksIntoView()
    {
        // The player faces east; the Grunt is behind them (west) and already landed one off-screen hit.
        int[][] map = openRoom(20, 12);
        Player player = new Player(10.5, 6.0, 0);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 5.5, 6.0, 0);
        g.alerted = true;
        g.offscreen_hits = 1;
        ctx.time = 10000;
        double start_x = g.x;
        boolean held = g.heldOffscreen(ctx), came_into_view = false, fired_offscreen = false;
        for (int f = 0; f < 400 && !came_into_view; f++) {
            ctx.time += 16;
            g.update(16, ctx);
            if (g.winding_up && !Combat.isOnScreen(player, g.x, g.y)) fired_offscreen = true;
            if (Combat.isOnScreen(player, g.x, g.y)) came_into_view = true;
        }
        check(held && came_into_view && !fired_offscreen && Math.abs(g.x - start_x) > 1,
              "Off-screen rule: after a hit from behind the enemy walks into the player's view instead of waiting out of sight");
    }

    private static void testFleeNeedsARealStep()
    {
        // A broken Grunt in a dead-end pocket the player is standing at the mouth of: nowhere to run.
        int[][] map = openRoom(12, 5);
        for (int x = 1; x < 11; x++) map[2][x] = 1;
        for (int x = 4; x < 11; x++) map[1][x] = 1;
        for (int x = 4; x < 11; x++) map[3][x] = 1;     // pocket: (1..3, 1..3) opening east along row... closed
        map[2][1] = 0; map[2][2] = 0; map[2][3] = 0;
        Player player = new Player(3.5, 2.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 1.5, 2.5, 0);
        g.alerted = true;
        double[] none = Actions.fleeTile(g, ctx);
        // Open room: a real step away is found, at least 2 tiles off.
        int[][] open = openRoom(16, 9);
        AIContext ctx2 = context(open, new Player(3.5, 4.5, 0), new ArrayList<Enemy>());
        Enemy g2 = single(ctx2, Archetype.GRUNT, 6.5, 4.5, Math.PI);
        double[] t = Actions.fleeTile(g2, ctx2);
        check(none == null && t != null && Math.hypot(t[0] - g2.x, t[1] - g2.y) >= AITuning.FLEE_MIN_STEP
              && Math.hypot(t[0] - 3.5, t[1] - 4.5) >= 3 + AITuning.FLEE_MIN_STEP,
              "Flee: a target is a real step away; a cornered enemy gets none (so it fights instead of standing still)");
    }

    private static void testCoverInViewIsRejected()
    {
        int[][] map = openRoom(14, 9);
        Player player = new Player(10.5, 4.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 3.5, 4.5, 0);
        g.can_see_player = true;
        g.cover_x = 3.5; g.cover_y = 4.5;                 // "cover" right where it stands, in plain view
        ctx.time = 5000;
        Action.Status st = Actions.TAKE_COVER.update(g, ctx, 16);
        check(st == Action.Status.FAILED && g.rejected_cover_x == 3 && g.rejected_cover_y == 4 && g.rejected_cover_until > ctx.time,
              "TakeCover: arriving on a tile the player can see fails, and that tile is skipped for a while");
        g.can_see_player = false;
        g.cover_x = 3.5; g.cover_y = 4.5;
        check(Actions.TAKE_COVER.update(g, ctx, 16) == Action.Status.DONE, "TakeCover: arriving out of sight is done");
    }

    private static void testGoToWaitsForRepath()
    {
        int[][] map = openRoom(14, 9);
        for (int y = 1; y < 7; y++) map[y][7] = 1;     // a wall between, open at the bottom row
        Player player = new Player(12.5, 1.5, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 3.5, 2.5, 0);
        boolean first = g.goTo(3.5, 2.5, 16, ctx);   // already there: searches, sets the repath cooldown, path done
        boolean moved = g.goTo(10.5, 3.5, 16, ctx);  // a new goal behind the wall while the cooldown runs
        check(first && moved, "goTo: a new goal during the repath cooldown waits for the search instead of failing");
    }

    // ai_actions.pl (the logic model ai_rules.pl checks) must match the Action classes it was generated from.
    private static void testRulesExportInSync()
    {
        java.io.File file = new java.io.File("ai_actions.pl");
        if (!file.exists()) {
            System.out.println("SKIP  Rules export (no ai_actions.pl in this folder)");
            return;
        }
        try {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            AIRulesExport.export(new java.io.PrintStream(buf, true, "UTF-8"));
            String fresh = buf.toString("UTF-8").replace("\r\n", "\n");
            String saved = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
            check(fresh.equals(saved), "Rules export: ai_actions.pl matches the Action classes (else run: java AIRulesExport > ai_actions.pl)");
        } catch (java.io.IOException ex) {
            check(false, "Rules export threw " + ex);
        }
    }

    private static void testTuningFile()
    {
        try {
            java.io.File f = java.io.File.createTempFile("tuning", ".txt");
            f.deleteOnExit();
            java.nio.file.Files.write(f.toPath(), java.util.Arrays.asList(
                "# a comment",
                "TOKENS_RANGED = 3      # hard",
                "BOSS.health = 600",
                "SHOTGUN.damage = 8",
                "TINT_BOSS = 0x50A00001",
                "",
                "NOT_A_THING = 5",
                "GRUNT.accuracy = lots",
                "no equals sign here"));
            int tokens = AITuning.TOKENS_RANGED, boss = Archetype.BOSS.health, pellet = Weapon.SHOTGUN.damage;
            TuningFile.Result r = TuningFile.load(f);
            boolean set = AITuning.TOKENS_RANGED == 3 && Archetype.BOSS.health == 600 && Weapon.SHOTGUN.damage == 8
                       && AITuning.TINT_BOSS == 0x50A00001 && Archetype.GRUNT.accuracy == 0.6;
            check(r.file_found && r.applied == 4 && r.errors.size() == 3 && set,
                  "Tuning file: overrides AITuning, archetype and weapon numbers; reports the 3 bad lines (" + r.summary() + ")");
            Enemy e = new Enemy(Archetype.BOSS, 1.5, 1.5, 0);
            check(e.max_health == 600, "Tuning file: enemies spawned after a reload use the new health");
            java.nio.file.Files.write(f.toPath(), java.util.Arrays.asList("TOKENS_RANGED = 1"));
            TuningFile.load(f);
            boolean reverted = AITuning.TOKENS_RANGED == 1 && Archetype.BOSS.health == boss && Weapon.SHOTGUN.damage == pellet;
            TuningFile.load(new java.io.File("no-such-tuning-file.txt"));
            check(reverted && AITuning.TOKENS_RANGED == tokens, "Tuning file: each reload starts from the defaults, so a removed line is undone");
        } catch (java.io.IOException ex) {
            check(false, "Tuning file test threw " + ex);
        }
    }

    private static void testPlaytestLog()
    {
        try {
            int[][] map = openRoom(10, 6);
            Player player = new Player(7.5, 3.0, Math.PI);
            ArrayList<Enemy> enemies = new ArrayList<Enemy>();
            AIContext ctx = context(map, player, enemies);
            Enemy g = single(ctx, Archetype.GRUNT, 2.5, 3.0, 0);
            PlaytestLog.event(ctx, "sample", 1, 1, "health=1");      // closed: nothing happens
            java.io.File dir = java.nio.file.Files.createTempDirectory("plog").toFile();
            PlaytestLog.open(dir);
            PlaytestLog.level(3);
            ctx.time = 2000;
            for (int f = 0; f < 200; f++) { ctx.time += 16; g.update(16, ctx); }  // alert, goals, shots
            g.takeHit(1000, ctx);                                                 // killed by the player
            java.io.File file = PlaytestLog.file;
            PlaytestLog.close();
            java.util.List<String> rows = java.nio.file.Files.readAllLines(file.toPath());
            java.util.Set<String> events = new java.util.HashSet<String>();
            boolean well_formed = rows.get(0).equals("session_ms,level,level_ms,event,x,y,detail");
            for (String r : rows.subList(1, rows.size())) {
                String[] cols = r.split(",", -1);
                well_formed &= cols.length == 7 && cols[1].equals("3");
                events.add(cols[3]);
            }
            check(well_formed && events.contains("enemy_alerted") && events.contains("goal") && events.contains("enemy_shot")
                  && events.contains("enemy_killed") && !events.contains("sample"),
                  "Playtest log: one 7-column row per event (" + events + "); nothing is written while closed");
            for (java.io.File f : dir.listFiles()) f.delete();
            dir.delete();
        } catch (java.io.IOException ex) {
            check(false, "Playtest log test threw " + ex);
        }
    }

    // --- Bullet holes and impact puffs ---

    private static Renderer.Texture flatTexture(int rgb)
    {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) img.setRGB(x, y, 0xFF000000 | rgb);
        return new Renderer.Texture(img);
    }

    private static int brightness(int rgb)
    {
        return ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
    }

    private static void testShotEffects()
    {
        int[][] map = openRoom(12, 7);
        Player p = new Player(2.5, 3.5, 0);
        p.has_gun = true;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, p, enemies);
        ctx.time = 5000;
        Combat.playerFire(p, ctx);                                     // nothing in the way: the far wall
        boolean wall_shot = ctx.effects.puffs.size() == 1 && !ctx.effects.puffs.get(0).blood
                           && ctx.effects.puffs.get(0).x < 11 && ctx.effects.puffs.get(0).x > 10.5;
        Enemy g = single(ctx, Archetype.GRUNT, 6.5, 3.5, Math.PI);
        g.health = 1000;
        p.fire_cooldown = 0;
        Combat.playerFire(p, ctx);
        Effects.Puff blood = ctx.effects.puffs.get(ctx.effects.puffs.size() - 1);
        boolean enemy_shot = ctx.effects.puffs.size() == 2 && blood.blood && blood.x < g.x && blood.x > g.x - 0.5;
        check(wall_shot, "Shots: a miss makes a smoke puff just in front of the wall");
        check(enemy_shot, "Shots: a hit makes a blood puff in front of the enemy and no smoke puff");

        p.weapon = Weapon.SHOTGUN; p.has_shotgun = true; p.ammo = 5; p.fire_cooldown = 0;
        g.dead = true;
        Combat.playerFire(p, ctx);
        int smoke = ctx.effects.puffs.size() - 2;
        check(smoke == Weapon.SHOTGUN.pellets, "Shots: a shotgun blast at a wall makes one smoke puff per pellet (" + smoke + ")");

        Effects.Puff any = ctx.effects.puffs.get(0);
        int f0 = any.frame(any.born), f1 = any.frame(any.born + AITuning.PUFF_MS * 0.5), f2 = any.frame(any.born + AITuning.PUFF_MS * 0.9);
        ctx.effects.update(ctx.time + AITuning.PUFF_MS);
        check(f0 == 0 && f1 == 1 && f2 == 2 && ctx.effects.puffs.isEmpty(), "Shots: puffs step through 3 frames and are gone after " + (int)AITuning.PUFF_MS + " ms");
        for (int i = 0; i < AITuning.PUFF_MAX + 10; i++) ctx.effects.add(1, 1, false, ctx.time);
        check(ctx.effects.puffs.size() == AITuning.PUFF_MAX, "Shots: at most " + AITuning.PUFF_MAX + " puffs at once");
    }

    private static void testFloodMatchesAStar()
    {
        int[][] map = openRoom(20, 14);
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 40; i++) map[1 + r.nextInt(12)][1 + r.nextInt(18)] = 1;
        float[][] danger = new float[14][20];
        for (int y = 0; y < 14; y++) for (int x = 0; x < 20; x++) danger[y][x] = r.nextFloat();
        NavGrid nav = new NavGrid(map);
        boolean same = true;
        int compared = 0;
        for (int trial = 0; trial < 30; trial++) {
            int sx = 1 + r.nextInt(18), sy = 1 + r.nextInt(12);
            if (map[sy][sx] != 0) continue;
            for (int k = 0; k < 2; k++) {
                float[][] d = k == 0 ? null : danger;
                double w = k == 0 ? 0 : AITuning.DANGER_PATH_WEIGHT;
                double[] expect = new double[280];
                for (int t = 0; t < 280; t++) {
                    int gx = t % 20, gy = t / 20;
                    expect[t] = nav.findPath(sx, sy, gx, gy, d, w).isEmpty() ? Double.POSITIVE_INFINITY : nav.last_path_cost;
                }
                nav.floodFrom(sx, sy, d, w);
                for (int t = 0; t < 280; t++) {
                    double got = nav.costTo(t % 20, t / 20);
                    if (!(Math.abs(got - expect[t]) < 1e-9 || (Double.isInfinite(got) && Double.isInfinite(expect[t])))) same = false;
                    compared++;
                }
            }
        }
        check(same, "NavGrid: one Dijkstra flood gives the same costs as A* to every tile (" + compared + " pairs, with and without danger)");
    }

    private static void testShakenSquadmate()
    {
        int[][] map = openRoom(18, 11);
        Player p = new Player(13.5, 5.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy g1 = new Enemy(Archetype.GRUNT, 5.5, 3.5, 0);
        Enemy amb = new Enemy(Archetype.AMBUSHER, 5.5, 5.5, 0);
        Enemy g2 = new Enemy(Archetype.GRUNT, 5.5, 7.5, 0);
        enemies.add(g1); enemies.add(amb); enemies.add(g2);
        AIContext ctx = squadContext(map, p, enemies);
        ctx.time = 10000;
        for (Enemy e : enemies) e.update(16, ctx);  // everyone sees the player
        amb.loseMorale(0.75);                       // shaken: broken
        ctx.time += AITuning.ROLES_INTERVAL_MS;
        ctx.beginFrame();
        check(amb.broken && amb.role == Squad.Role.NONE && g1.role == Squad.Role.SUPPRESSOR,
              "Roles: a broken member gets no role; the next most accurate member suppresses");
        amb.role = Squad.Role.SUPPRESSOR;               // as if it broke right after being picked
        long state = WorldState.sense(amb, ctx);
        check(Goal.FLEE.utility(amb, state, ctx) > Goal.PIN.utility(amb, state, ctx) + AITuning.GOAL_HYSTERESIS,
              "Pin: scaled by morale like KillPlayer, so a broken suppressor flees instead of pinning");
    }

    private static void testBossPhases()
    {
        int[][] map = openRoom(14, 9);
        Player player = new Player(10.5, 4.5, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy boss = single(ctx, Archetype.BOSS, 3.5, 4.5, 0);
        int[] phase_at = new int[5];
        int[] hp = { 400, 201, 200, 81, 80 };
        for (int i = 0; i < hp.length; i++) { boss.health = hp[i]; phase_at[i] = boss.phase(); }
        check(java.util.Arrays.equals(phase_at, new int[] { 1, 1, 2, 2, 3 }),
              "Boss: phase 1 above 50%, 2 at 50% or below, 3 at 20% or below " + java.util.Arrays.toString(phase_at));
        check(new Enemy(Archetype.GRUNT, 1.5, 1.5, 0).phase() == 0, "Boss: non-boss enemies have no phase");

        double[] speed = new double[3], survive = new double[3], cooldown = new double[3];
        int[] phase_hp = { 400, 200, 80 };
        for (int i = 0; i < 3; i++) {
            boss.health = phase_hp[i];
            speed[i] = boss.speed();
            survive[i] = boss.surviveWeight();
            boss.can_see_player = false;     // fire() cools down without a shot
            boss.fire(ctx);
            cooldown[i] = boss.attack_cooldown;
        }
        check(near(speed[0], Archetype.BOSS.speed) && near(speed[1], Archetype.BOSS.speed) && near(speed[2], Archetype.BOSS.speed * 1.3),
              "Boss: enrage (phase 3) is 30% faster");
        check(near(survive[0], 0.3) && near(survive[1], 0.8) && near(survive[2], 0.0),
              "Boss: TakeCover (Survive) weight 0.3, then 0.8 in phase 2, 0 (ignores cover) in phase 3");
        check(near(cooldown[0], 700) && near(cooldown[1], 700) && near(cooldown[2], 500),
              "Boss: shot cooldown 700 ms, 500 ms when enraged " + java.util.Arrays.toString(cooldown));

        long state = WorldState.sense(boss, ctx);
        boss.health = 400;
        double u1 = Goal.REINFORCE.utility(boss, state, ctx);
        boss.health = 200;
        double u2 = Goal.REINFORCE.utility(boss, state, ctx);
        boss.summoned = true;
        double u3 = Goal.REINFORCE.utility(boss, state, ctx);
        check(u1 == 0 && u2 == AITuning.SUMMON_UTILITY && u3 == 0, "Boss: Reinforce wins once phase 2 starts, never after the Summon");

        boss.health = 80;
        java.util.HashSet<Integer> tints = new java.util.HashSet<Integer>();
        for (int i = 0; i < 40; i++) { boss.update(16, ctx); if (!boss.winding_up && boss.flash_timer <= 0) tints.add(boss.currentTint()); }
        check(tints.size() > 3, "Boss: enraged tint pulses (" + tints.size() + " shades in 0.64 s)");
    }

    // A 16x10 "boss room" with three designer spawn points. The player is near the west one.
    private static AIContext bossRoom(Player player, ArrayList<Enemy> enemies, Enemy[] boss_out)
    {
        int[][] map = openRoom(16, 10);
        AIContext ctx = context(map, player, enemies);
        Enemy boss = single(ctx, Archetype.BOSS, 8.5, 5.0, Math.PI);
        ctx.squads = Squad.form(enemies, ctx.nav);
        ctx.setBossRoom(boss.x, boss.y, new double[][] { { 13.5, 2.5 }, { 13.5, 7.5 }, { 2.5, 3.5 } });
        boss_out[0] = boss;
        return ctx;
    }

    private static void testBossSummon()
    {
        Player player = new Player(3.5, 5.0, 0);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy[] b = new Enemy[1];
        AIContext ctx = bossRoom(player, enemies, b);
        Enemy boss = b[0];
        check(ctx.summon_points.size() > 3 && ctx.summon_points.get(0)[2] == 0, "Summon: boss room tiles found, designer spawn points listed first");

        ctx.time = 10000;
        boss.health = 200;                        // phase 2
        boolean saw_cast = false, saw_goal = false;
        int frames_to_summon = -1;
        for (int f = 0; f < 200; f++) {
            ctx.beginFrame();
            ctx.time += 16;
            for (Enemy e : new ArrayList<Enemy>(enemies)) e.update(16, ctx);
            if (boss.summoning && boss.currentTint() == AITuning.TINT_SUMMON) saw_cast = true;
            if (boss.goal == Goal.REINFORCE) saw_goal = true;
            if (boss.summoned && frames_to_summon < 0) frames_to_summon = f;
        }
        ArrayList<Enemy> grunts = new ArrayList<Enemy>();
        for (Enemy e : enemies) if (e != boss) grunts.add(e);
        boolean placed = grunts.size() == 2;
        for (Enemy g : grunts) {
            boolean at_spawn = false;
            for (double[] sp : new double[][] { { 13.5, 2.5 }, { 13.5, 7.5 } })
                if (Math.hypot(g.x - sp[0], g.y - sp[1]) < 3.5) at_spawn = true; // started there (they move once alerted)
            placed &= at_spawn && g.type == Archetype.GRUNT && g.squad == boss.squad && boss.squad.members.contains(g) && g.alerted;
        }
        check(saw_goal && saw_cast && boss.summoned, "Summon: at 50% the boss picks Reinforce and casts (yellow tint)");
        check(placed, "Summon: two alerted Grunts appear at the far spawn points (not the one by the player) and join the boss's squad");
        check(frames_to_summon > 0 && (frames_to_summon + 1) * 16 >= AITuning.SUMMON_CAST_MS,
              "Summon: the cast takes " + (int)AITuning.SUMMON_CAST_MS + " ms before anyone appears (" + (frames_to_summon + 1) * 16 + " ms after phase 2)");

        boss.health = 60;                         // phase 3: no second summon
        for (int f = 0; f < 200; f++) {
            ctx.beginFrame();
            ctx.time += 16;
            for (Enemy e : new ArrayList<Enemy>(enemies)) e.update(16, ctx);
        }
        check(enemies.size() == 3 && boss.goal != Goal.REINFORCE, "Summon: once only (no new Grunts in phase 3)");
    }

    private static void testSummonInterrupted()
    {
        Player player = new Player(3.5, 5.0, 0);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        Enemy[] b = new Enemy[1];
        AIContext ctx = bossRoom(player, enemies, b);
        Enemy boss = b[0];
        ctx.time = 10000;
        boss.health = 200;
        boolean interrupted = false;
        for (int f = 0; f < 300; f++) {
            ctx.beginFrame();
            ctx.time += 16;
            for (Enemy e : new ArrayList<Enemy>(enemies)) e.update(16, ctx);
            if (boss.summoning && !interrupted && boss.action_timer < 300) {
                boss.abandonPlan(ctx);            // what a stagger does
                interrupted = !boss.summoning && !boss.summoned;
            }
        }
        check(interrupted && boss.summoned && enemies.size() == 3, "Summon: a stagger cancels the cast; the boss tries again and summons once");
    }

    private static void testBossWithoutRoom()
    {
        int[][] map = openRoom(14, 9);
        Player player = new Player(10.5, 4.5, Math.PI);
        player.health = 100000;
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);   // no setBossRoom: no summon points
        Enemy boss = single(ctx, Archetype.BOSS, 3.5, 4.5, 0);
        boss.health = 200;
        ctx.time = 10000;
        boolean shot = false;
        for (int i = 0; i < 300 && !shot; i++) { ctx.time += 16; boss.update(16, ctx); shot = boss.winding_up; }
        check(shot && !boss.summoned && enemies.size() == 1, "Summon: with no boss room the boss just keeps fighting");
    }

    @SuppressWarnings("unchecked")
    private static void testLevelBossFight()
    {
        Display display;
        try {
            display = new Display();
        } catch (Throwable t) {
            System.out.println("SKIP  Level boss fight (couldn't build Display: " + t + ")");
            return;
        }
        try {
            displayCall(display, "startLevel", 3);
            AIContext ai = (AIContext)displayField(display, "ai");
            ArrayList<Enemy> enemies = (ArrayList<Enemy>)displayField(display, "enemies");
            Enemy boss = (Enemy)displayField(display, "boss");
            int[][] map = (int[][])displayField(display, "current_map");
            Player p = (Player)displayField(display, "player");

            // The sealed wing: the boss room (rows 12-21) plus the small room above it (rows 9-10) by the exit door.
            boolean in_room = !ai.summon_points.isEmpty();
            for (double[] pt : ai.summon_points) if (pt[0] < 25 || pt[0] > 32 || pt[1] < 9 || pt[1] > 22) in_room = false;
            double[] first = ai.summon_points.get(0), second = ai.summon_points.get(1);
            boolean spawns_first = first[2] == 0 && second[2] == 0 && ai.summon_points.get(2)[2] == 1;
            check(in_room && spawns_first, "Level 3: Summon points are the sealed boss wing's tiles (" + ai.summon_points.size() + "), its two spawn points first");

            // The player opened the boss door and stands just inside; the room's Grunts are dead.
            map[17][24] = 0;
            p.x = 25.5; p.y = 17.5; p.angle = 0; p.health = 100000;
            for (Enemy e : enemies) if (e != boss) e.dead = true;
            ai.time = 10000;
            boss.health = 199;
            for (int f = 0; f < 150; f++) {
                ai.beginFrame();
                ai.time += 16;
                for (Enemy e : new ArrayList<Enemy>(enemies)) e.update(16, ai);
            }
            int fresh = 0;
            for (Enemy e : enemies) if (!e.dead && e != boss && e.x >= 25) fresh++;
            check(boss.summoned && fresh == 2, "Level 3: at 50% the boss summons two Grunts inside its room");

            boss.takeHit(1000, ai);
            displayCall(display, "openBossDoor");
            boolean door_open = map[8][28] == 0;
            ai.nav = new NavGrid(map);
            boolean exit_reachable = !ai.nav.findPath(25, 17, 28, 2).isEmpty();
            check(boss.dead && door_open && exit_reachable, "Level 3: the boss's death opens the exit door and the exit is reachable");
        } catch (Exception ex) {
            check(false, "Level boss fight threw " + ex);
            ex.printStackTrace();
        }
    }

    private static void testAudioPlacement()
    {
        // Two rooms split by a wall at x = 10, joined by a doorway at (10, 3). The player faces east (+x).
        // Turning left raises the angle, so north (-y) is on the player's right in the game's view, and the
        // doorway is ahead and to the right.
        int[][] map = openRoom(20, 11);
        for (int y = 1; y < 10; y++) map[y][10] = 1;
        map[3][10] = 0;
        Player player = new Player(8.5, 5.5, 0);
        AudioTracer audio = new AudioTracer();

        AudioTracer.Placement corner = audio.place(map, player, 13.5, 7.5);             // behind the wall, ahead and to the left
        AudioTracer.Placement view = audio.place(openRoom(20, 11), player, 13.5, 7.5);  // the same shot with the wall gone
        check(corner.audible && corner.occluded && corner.pan > 0.3,
              "Audio: a shot around the corner pans toward the doorway on the right (" + corner + ")");
        check(view.audible && !view.occluded && view.gain_db > corner.gain_db + 6 && view.pan < -0.3,
              "Audio: the same shot in plain view is louder and pans toward the shooter on the left (" + view + ")");
        AudioTracer.Placement ahead = audio.place(map, player, 9.5, 5.5);
        check(Math.abs(ahead.pan) < 1e-9, "Audio: a sound straight ahead is centered");

        AudioTracer.Placement right = audio.place(map, player, 8.5, 1.5);
        AudioTracer.Placement left = audio.place(map, player, 8.5, 9.5);
        check(right.pan > 0.99 && left.pan < -0.99, "Audio: pan +1 to the player's right (north when facing east), -1 to the left");
        check(Math.abs(right.gain_db - (-20 * Math.log10(4))) < 1e-6, "Audio: gain falls 20 log10(distance) (4 tiles: -12 dB)");

        int[][] sealed = openRoom(20, 11);
        for (int y = 1; y < 10; y++) sealed[y][10] = 1;
        check(!audio.place(sealed, player, 13.5, 7.5).audible, "Audio: no line of sight and no walking path: silent");

        int[][] far = openRoom(40, 11);
        for (int y = 1; y < 10; y++) far[y][10] = 1;
        for (int y = 1; y < 10; y++) far[y][20] = 1;
        far[9][10] = 0; far[1][20] = 0;                  // a long detour
        Player p2 = new Player(9.5, 1.5, 0);
        check(!audio.place(far, p2, 21.5, 9.5).audible, "Audio: an occluded sound more than 16 walking tiles away is silent");
    }

    private static void testAudioEcho()
    {
        AudioTracer audio = new AudioTracer();
        Player p = new Player(10.5, 10.5, 0);
        audio.update(openRoom(21, 21), p, 0);
        double big_delay = audio.echoDelayMs();
        double big_size = audio.room_size;
        AudioTracer corridor = new AudioTracer();
        corridor.update(openRoom(31, 3), new Player(15.5, 1.5, 0), 0);
        check(big_size > 4 && Math.abs(big_delay - 2 * big_size * 2 / 343.0 * 1000) < 1e-6,
              String.format("Audio: a big room echoes (size %.1f tiles, delay %.0f ms)", big_size, big_delay));
        check(corridor.room_size <= 4 && corridor.echoDelayMs() == 0,
              String.format("Audio: a corridor doesn't (size %.1f tiles)", corridor.room_size));
        audio.update(openRoom(31, 3), new Player(15.5, 1.5, 0), 200);
        boolean throttled = audio.room_size == big_size;
        audio.update(openRoom(31, 3), new Player(15.5, 1.5, 0), 500);
        check(throttled && audio.room_size < 4, "Audio: the room is re-measured every 500 ms, not every frame");
    }

    private static void testDebugOverlay()
    {
        int[][] map = openRoom(20, 12);
        Player player = new Player(3.5, 6.0, 0);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        Enemy g = single(ctx, Archetype.GRUNT, 9.5, 6.0, Math.PI);
        single(ctx, Archetype.BOSS, 15.5, 3.0, Math.PI);
        ctx.squads = Squad.form(enemies, ctx.nav);
        ctx.time = 10000;
        for (int f = 0; f < 30; f++) { ctx.beginFrame(); ctx.time += 16; for (Enemy e : enemies) e.update(16, ctx); }

        DebugOverlay overlay = new DebugOverlay();
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(960, 720, java.awt.image.BufferedImage.TYPE_INT_RGB);
        overlay.draw(img, ctx, player, enemies);
        check(lit(img, 0, 0, 960, 720) == 0, "Debug: nothing drawn while F3 and F4 are off");

        overlay.toggleText();
        overlay.draw(img, ctx, player, enemies);
        // The Grunt is straight ahead, so its label sits around the screen center, above the sprite.
        check(lit(img, 8, 72, 300, 60) > 200 && lit(img, 380, 100, 200, 240) > 200,
              "Debug F3: timing panel at the top left and a label over the enemy ahead");

        boolean all_modes = true;
        for (int m = 0; m < 4; m++) {
            overlay.cycleHeat();
            java.awt.image.BufferedImage frame = new java.awt.image.BufferedImage(960, 720, java.awt.image.BufferedImage.TYPE_INT_RGB);
            overlay.draw(frame, ctx, player, enemies);
            all_modes &= lit(frame, 960 - 20 * 8 - 12, 720 - 12 * 8 - 32, 20 * 8 + 8, 12 * 8 + 32) > 500;
        }
        overlay.cycleHeat();
        check(all_modes && overlay.heat == DebugOverlay.Heat.OFF, "Debug F4: minimap draws for danger, cover, flank and sound, then turns off");
    }

    private static int lit(java.awt.image.BufferedImage img, int x0, int y0, int w, int h)
    {
        int n = 0;
        for (int y = y0; y < Math.min(img.getHeight(), y0 + h); y++)
            for (int x = x0; x < Math.min(img.getWidth(), x0 + w); x++)
                if ((img.getRGB(x, y) & 0xFFFFFF) != 0)
                    n++;
        return n;
    }

    private static void testStats()
    {
        int[][] map = openRoom(20, 12);
        Player player = new Player(12.5, 6.0, Math.PI);
        ArrayList<Enemy> enemies = new ArrayList<Enemy>();
        AIContext ctx = context(map, player, enemies);
        for (int i = 0; i < 4; i++) single(ctx, Archetype.GRUNT, 4.5, 2.5 + i * 2, 0);
        ctx.time = 10000;
        int searches = 0;
        for (int f = 0; f < 80; f++) {
            long t = System.nanoTime();
            ctx.stats.frameStart(ctx);
            ctx.beginFrame();
            ctx.time += 16;
            for (Enemy e : enemies) e.update(16, ctx);
            ctx.stats.frameEnd(ctx, System.nanoTime() - t);
            searches += ctx.stats.searches_per_frame;
        }
        AIStats st = ctx.stats;
        check(st.replans_per_second > 0 && st.worst_frame_ms > 0 && st.worst_frame_ms >= st.average_frame_ms && st.longest_plan_ms > 0 && searches > 0,
              String.format("Debug timers: replans/s %d, worst %.2f ms, avg %.3f ms, longest plan %.3f ms, %d A* searches",
                            st.replans_per_second, st.worst_frame_ms, st.average_frame_ms, st.longest_plan_ms, searches));
    }
}

/*
 * Shooting for the player and the enemies. Player shots are hitscan: each pellet is a ray, and the
 * closest enemy within HIT_HALF_WIDTH of it (and in front of the wall) gets hit.
 */
public class Combat
{
    // Fires the player's current weapon if it's ready. Returns how many enemies were hit.
    // The player starts unarmed and has to find the pistol.
    public static int playerFire(Player player, AIContext ctx)
    {
        Weapon weapon = player.weapon;
        if (!player.hasWeapon(weapon) || player.fire_cooldown > 0 || player.switch_timer > 0)
            return 0;
        if (weapon.uses_ammo && player.ammo <= 0) {
            Sound.play(AITuning.SOUND_DRY_CLICK, ctx.volume);
            player.fire_cooldown = weapon.cooldown_ms;
            PlaytestLog.event(ctx, "dry_click", player.x, player.y, "weapon=" + weapon.name);
            return 0;
        }
        if (weapon.uses_ammo)
            player.ammo--;
        player.fire_cooldown = weapon.cooldown_ms;
        player.fire_flash = AITuning.FIRE_FLASH_MS;
        player.since_shot = 0;
        ctx.audio.playOwnGunshot(weapon == Weapon.SHOTGUN ? AITuning.SOUND_SHOTGUN : AITuning.SOUND_PISTOL, ctx);
        ctx.sound.emit(player.x, player.y, weapon.sound_radius, null); // once per shot, not per pellet

        // Add up pellet damage per enemy first, so one shot means one pain roll per enemy.
        // Hits make one blood puff per enemy, misses make a smoke puff on the wall.
        int[] damage = new int[ctx.enemies.size()];
        for (int i = 0; i < weapon.pellets; i++) {
            double offset = pelletOffset(i, weapon, ctx);
            int target = hitScan(player, ctx, offset);
            if (target >= 0) {
                Enemy e = ctx.enemies.get(target);
                if (damage[target] == 0) {
                    double d = Math.max(0.01, Math.hypot(e.x - player.x, e.y - player.y));
                    ctx.effects.add(e.x - (e.x - player.x) / d * 0.3, e.y - (e.y - player.y) / d * 0.3, true, ctx.time);
                }
                damage[target] += weapon.damageAt(Math.hypot(e.x - player.x, e.y - player.y));
            } else {
                double[] wall = Effects.wallPoint(ctx.map, player.x, player.y, player.angle + offset);
                if (wall != null) {
                    double back = AITuning.PUFF_WALL_OFFSET;
                    ctx.effects.add(wall[0] - Math.cos(player.angle + offset) * back,
                                    wall[1] - Math.sin(player.angle + offset) * back, false, ctx.time);
                }
            }
        }

        int hits = 0;
        for (int i = 0; i < damage.length; i++) {
            if (damage[i] > 0) {
                ctx.enemies.get(i).takeHit(damage[i], ctx);
                hits++;
            }
        }
        PlaytestLog.event(ctx, "player_shot", player.x, player.y, "weapon=" + weapon.name + ";hits=" + hits);
        // The last shell: back to the pistol after the shot (if the player has it).
        if (weapon.uses_ammo && player.ammo == 0 && player.has_gun)
            player.switchTo(Weapon.PISTOL, true);
        return hits;
    }

    // Pellets are evenly spaced across the spread with a small random jitter. Positive = to the left.
    public static double pelletOffset(int index, Weapon weapon, AIContext ctx)
    {
        if (weapon.pellets <= 1)
            return 0;
        double spacing = 2 * weapon.spread_rad / (weapon.pellets - 1);
        double jitter = (ctx.random.nextDouble() - 0.5) * 0.5 * spacing;
        return -weapon.spread_rad + index * spacing + jitter;
    }

    // Index of the nearest living enemy on the ray at `offset` radians from the view direction, or -1.
    public static int hitScan(Player player, AIContext ctx, double offset)
    {
        double cos = Math.cos(-player.angle);
        double sin = Math.sin(-player.angle);
        double tan_offset = Math.tan(offset);
        double wall = wallDepth(ctx.map, player.x, player.y, player.angle, offset);

        int best = -1;
        double best_depth = wall;
        for (int i = 0; i < ctx.enemies.size(); i++) {
            Enemy e = ctx.enemies.get(i);
            if (e.dead)
                continue;
            double dx = e.x - player.x;
            double dy = e.y - player.y;
            double vx = dx * cos - dy * sin;  // depth
            double vy = dx * sin + dy * cos;  // sideways, positive = left
            if (vx <= 0.1)
                continue;
            if (Math.abs(vy - vx * tan_offset) >= AITuning.HIT_HALF_WIDTH)
                continue;
            if (vx < best_depth) {
                best_depth = vx;
                best = i;
            }
        }
        return best;
    }

    // Distance to the first wall along a ray, like the renderer's depth buffer. Done here so it works
    // without a renderer (tests).
    public static double wallDepth(int[][] walls, double x, double y, double angle, double offset)
    {
        double dir_x = Math.cos(angle + offset);
        double dir_y = Math.sin(angle + offset);
        int tx = (int)Math.floor(x);
        int ty = (int)Math.floor(y);
        int step_x = dir_x > 0 ? 1 : -1;
        int step_y = dir_y > 0 ? 1 : -1;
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
            if (ty < 0 || ty >= walls.length || tx < 0 || tx >= walls[ty].length || walls[ty][tx] != 0)
                return t * Math.cos(offset);
        }
        return 1e9;
    }

    // Is a world point inside the player's 90 degree view?
    public static boolean isOnScreen(Player player, double x, double y)
    {
        double dx = x - player.x;
        double dy = y - player.y;
        double vx = dx * Math.cos(-player.angle) - dy * Math.sin(-player.angle);
        double vy = dx * Math.sin(-player.angle) + dy * Math.cos(-player.angle);
        return vx > 0 && Math.abs(vy) < vx;
    }

    // Chance that an enemy's shot hits.
    public static double enemyHitChance(Enemy e, Player player)
    {
        double distance = Math.hypot(e.x - player.x, e.y - player.y);
        double distance_factor = Math.max(AITuning.ACCURACY_MIN_DISTANCE_FACTOR,
                                Math.min(1.0, 1.0 - distance / AITuning.ACCURACY_FALLOFF_DISTANCE));
        double movement_factor = player.speed > AITuning.MOVING_SPEED_THRESHOLD ? AITuning.MOVING_ACCURACY_FACTOR : 1.0;
        double exposure_factor;
        if (e.shots_this_sighting == 0)
            exposure_factor = 0; // the first shot after spotting always misses, as a warning
        else
            exposure_factor = 0.5 + 0.5 * Math.min(1.0, e.visible_time / AITuning.EXPOSURE_RAMP_MS);
        return e.type.accuracy * distance_factor * movement_factor * exposure_factor;
    }
}

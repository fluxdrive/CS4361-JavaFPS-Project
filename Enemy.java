import java.util.ArrayList;
import java.util.List;

/*
 * One enemy. Each tick: timers, sight, separation, then thinking. It replans when the plan ends or fails,
 * or when something important changes (sees/loses the player, low health, morale, a grudge), at most
 * every 250 ms. The current action is checked with isValid() before each update().
 */
public class Enemy
{
    private static int next_id = 0;
    public final int id = next_id++;     // stable identity, used to break ties

    // Body
    public double x, y, angle;          // tiles, radians (0 = +X, matches Renderer and Player)
    public int health, max_health;
    public Archetype type;
    public boolean dead;
    public double death_timer;  // ms left of the death fade
    public boolean ambush;      // deaf, and holds its spot instead of chasing

    // What it knows
    public boolean can_see_player;
    public double last_seen_x, last_seen_y;  // last known player position
    public double time_since_seen = 1e9;     // ms; huge if never seen
    public double visible_time;              // ms of continuous sight (exposure ramp)
    public double reaction_timer;            // ms left before it may fire after spotting
    public boolean alerted;                  // has engaged the player at least once
    public double heard_x, heard_y;          // where the last sound it heard came from
    public double time_since_heard = 1e9;    // ms; huge if it never heard anything
    public boolean called_allies;            // ran AlertAllies this engagement
    public double morale = 1.0;              // 0..1; drops when allies die nearby or it gets badly hurt
    public boolean broken;                   // morale fell below 0.3 and hasn't recovered above 0.6 (LOW_MORALE)
    private boolean low_health_morale_hit;   // the "health below 35%" morale hit happens once
    public Enemy grudge;                     // infighting target: the other-archetype enemy that shot it
    public double grudge_timer;              // ms left of the grudge
    public Item health_target;               // the pack PickUpHealth is going for

    // Boss
    public boolean summoned;   // Summon has run (once per fight)
    public boolean summoning;  // casting Summon right now (yellow tint)
    private int last_phase;    // a phase change forces a replan
    private double clock;      // ms alive, for the enrage pulse

    // Squad (null only in tests that build enemies by hand)
    public Squad squad;
    public Squad.Role role = Squad.Role.NONE;

    // Combat and feedback timers, all in ms
    public double attack_cooldown, windup_timer, stagger_timer, flash_timer;
    public boolean winding_up;
    public boolean holds_token;
    public int shots_this_sighting;  // the first shot after spotting is a warning miss
    public int offscreen_hits;       // hits in a row from outside the player's view
    public double view_x, view_y;    // where AcquireToken walks to get into the player's view
    public double view_picked_at = Double.NEGATIVE_INFINITY;
    public int rejected_cover_x = -1, rejected_cover_y = -1;  // a cover tile that turned out to be in view
    public double rejected_cover_until = Double.NEGATIVE_INFINITY;
    private String last_hit_by = "player"; // for the log

    // Decision making
    public Goal goal = Goal.IDLE;
    public List<Action> plan = new ArrayList<Action>();
    public int plan_index;
    private boolean action_started;
    public double replan_cooldown;  // ms
    private long key_facts = -1;    // last seen values of the facts that force a replan
    private Enemy last_grudge;
    private Squad.Role last_role = Squad.Role.NONE;
    public double flank_x, flank_y;       // target tiles picked by the actions' cost()
    public double cover_x, cover_y;
    public double flee_x, flee_y;
    public double action_timer;         // ms, for actions with a pause (AlertAllies) or a burst (SuppressFire)
    public double suppress_shot_timer;  // ms until SuppressFire's next shot
    public double attack_x, attack_y;   // MoveToAttackPosition's target tile
    public double attack_min_range;     // and the closest it wants to be (5 vs a loaded shotgun, else 0)
    public double scan_timer;           // ms spent looking around (Idle while alerted)

    // Navigation
    public ArrayList<double[]> path = new ArrayList<double[]>();
    public int path_index;
    public int target_tile_x = -1, target_tile_y = -1;
    private double repath_cooldown;  // ms until the next A* search is allowed
    private boolean moving;          // moved this tick

    public Enemy(Archetype type, double x, double y, double angle)
    {
        this.type = type;
        this.x = x;
        this.y = y;
        this.angle = angle;
        this.max_health = type.health;
        this.health = type.health;
        this.ambush = type.starts_in_ambush;
    }

    public void update(double dt, AIContext ctx)
    {
        dt = Math.min(dt, AITuning.MAX_DT_MS);
        if (dead) {
            death_timer = Math.max(0, death_timer - dt);
            return;
        }

        clock += dt;
        tickTimers(dt);
        perceive(dt, ctx);
        if (PlaytestLog.isOpen())
            logChanges(ctx);
        recoverMorale(dt, ctx);
        moving = false;
        separate(dt, ctx);

        // Staggered: no moving, no shooting, no thinking. takeHit() already dropped the plan.
        if (stagger_timer > 0)
            return;

        think(ctx);
        act(dt, ctx);
    }

    // Logs the first alert (and what caused it) and boss phase changes.
    private boolean logged_alert;
    private int logged_phase = 1;

    private void logChanges(AIContext ctx)
    {
        if (alerted && !logged_alert) {
            logged_alert = true;
            String by = can_see_player ? "sight" : time_since_heard < AITuning.MEMORY_FORGET_MS ? "sound" : "shot";
            PlaytestLog.event(ctx, "enemy_alerted", x, y, "who=" + PlaytestLog.who(this) + ";by=" + by);
        }
        if (type == Archetype.BOSS && phase() > logged_phase) {
            logged_phase = phase();
            PlaytestLog.event(ctx, "boss_phase", x, y, "who=" + PlaytestLog.who(this) + ";phase=" + logged_phase);
        }
    }

    private void think(AIContext ctx)
    {
        long key = WorldState.keyFacts(this);
        boolean finished = plan_index >= plan.size();
        boolean changed = key != key_facts || grudge != last_grudge || role != last_role || phase() != last_phase;
        if (!(finished || changed) || replan_cooldown > 0 || ctx.replans_left <= 0)
            return;
        long state = WorldState.sense(this, ctx); // the full (more expensive) sense only when replanning

        ctx.replans_left--;
        replan_cooldown = AITuning.REPLAN_INTERVAL_MS;
        key_facts = key;
        last_grudge = grudge;
        last_role = role;
        last_phase = phase();

        Action running = finished ? null : plan.get(plan_index);
        long started = System.nanoTime();
        Planner.Decision d = Planner.decide(this, ctx, state, Actions.forEnemy(this), goal);
        ctx.stats.planned(System.nanoTime() - started);
        if (d.goal != goal) {
            scan_timer = 0;
            if (PlaytestLog.isOpen()) {
                StringBuilder names = new StringBuilder();
                for (Action a : d.plan)
                    names.append(names.length() > 0 ? ">" : "").append(a.name);
                PlaytestLog.event(ctx, "goal", x, y, "who=" + PlaytestLog.who(this) + ";from=" + goal + ";to=" + d.goal + ";plan=" + names);
            }
        }
        goal = d.goal;

        // Keep the running action if the new plan starts with it (no restarting a wind-up mid-way).
        if (running != null && !d.plan.isEmpty() && d.plan.get(0) == running) {
            plan = d.plan;
            plan_index = 0;
            return;
        }
        if (running != null && action_started)
            running.stop(this, ctx);
        plan = d.plan;
        plan_index = 0;
        action_started = false;
    }

    private void act(double dt, AIContext ctx)
    {
        if (plan_index >= plan.size()) {
            Actions.IDLE.update(this, ctx, dt);
            return;
        }
        Action a = plan.get(plan_index);
        if (action_started == false) {
            a.start(this, ctx);
            action_started = true;
        }
        Action.Status status = a.isValid(this, ctx) ? a.update(this, ctx, dt) : Action.Status.FAILED;
        if (status == Action.Status.RUNNING)
            return;
        a.stop(this, ctx);
        action_started = false;
        if (status == Action.Status.DONE) {
            plan_index++;
        } else {
            plan = new ArrayList<Action>(); // failed: replan as soon as allowed
            plan_index = 0;
            key_facts = -1;
        }
    }

    // Drop the current plan (stagger, death). The next think() replans.
    public void abandonPlan(AIContext ctx)
    {
        if (plan_index < plan.size() && action_started)
            plan.get(plan_index).stop(this, ctx);
        plan = new ArrayList<Action>();
        plan_index = 0;
        action_started = false;
        key_facts = -1;
    }

    // The action running right now (Idle when there is no plan), for tests and the F3 overlay.
    public Action currentAction()
    {
        return plan_index < plan.size() ? plan.get(plan_index) : Actions.IDLE;
    }

    private void tickTimers(double dt)
    {
        repath_cooldown -= dt;
        replan_cooldown -= dt;
        attack_cooldown = Math.max(0, attack_cooldown - dt);
        windup_timer = Math.max(0, windup_timer - dt);
        stagger_timer = Math.max(0, stagger_timer - dt);
        flash_timer = Math.max(0, flash_timer - dt);
        reaction_timer = Math.max(0, reaction_timer - dt);
        time_since_heard += dt;
        grudge_timer -= dt;
        if (grudge != null && (grudge_timer <= 0 || grudge.dead))
            grudge = null;
    }

    // Sight: range, then field of view, then line of sight (cheapest test first). Plus memory.
    private void perceive(double dt, AIContext ctx)
    {
        double dx = ctx.player.x - x;
        double dy = ctx.player.y - y;
        double distance_sq = dx * dx + dy * dy;

        boolean was_visible = can_see_player;
        can_see_player = false;
        if (distance_sq <= type.sight_range * type.sight_range) {
            double half_fov = Math.toRadians(alerted ? AITuning.FOV_HALF_DEGREES_ALERTED : AITuning.FOV_HALF_DEGREES);
            if (Math.abs(angleDifference(Math.atan2(dy, dx), angle)) <= half_fov)
                can_see_player = LineOfSight.clear(ctx.map, x, y, ctx.player.x, ctx.player.y);
        }

        if (can_see_player) {
            if (was_visible == false) {
                // A new sighting: fresh reaction delay (shorter once it has engaged before),
                // and the next shot is a warning miss.
                reaction_timer = type.reaction_ms * (alerted ? AITuning.ALERTED_REACTION_FACTOR : 1.0);
                shots_this_sighting = 0;
                visible_time = 0;
                if (alerted == false)
                    ctx.audio.play(AITuning.SOUND_ENEMY_ALERT, x, y, ctx);
            }
            alerted = true;
            visible_time += dt;
            last_seen_x = ctx.player.x;
            last_seen_y = ctx.player.y;
            time_since_seen = 0;
            ctx.playerSeen(last_seen_x, last_seen_y);
            if (squad != null)
                squad.playerSeen(last_seen_x, last_seen_y, ctx.time);
        } else {
            visible_time = 0;
            time_since_seen += dt;
            if (holds_token && time_since_seen > AITuning.TOKEN_LOST_SIGHT_MS)
                ctx.tokens.release(this);
            if (!isAlertedNow())
                called_allies = false;   // the engagement is over; call again next time
            // An alerted member that can't see the player uses the squad's freshest sighting.
            if (squad != null && isAlertedNow() && squad.hasSighting() && squad.seen_at > ctx.time - time_since_seen) {
                last_seen_x = squad.last_known_x;
                last_seen_y = squad.last_known_y;
                time_since_seen = ctx.time - squad.seen_at;
            }
        }
    }

    // Ready to wind up: reaction delay over, cooled down, past the level-start grace period, and back on
    // the player's screen if its last hit came from off-screen.
    public boolean heldOffscreen(AIContext ctx)
    {
        return offscreen_hits >= 1 && !Combat.isOnScreen(ctx.player, x, y);
    }

    public boolean readyToFire(AIContext ctx)
    {
        if (reaction_timer > 0 || attack_cooldown > 0 || ctx.time < AITuning.GRACE_PERIOD_MS)
            return false;
        return offscreen_hits < 1 || Combat.isOnScreen(ctx.player, x, y);
    }

    // Boss phase from health: 1 Assault (above 50%), 2 Reinforce (50% or below), 3 Enrage (20% or below).
    // 0 for everyone else.
    public int phase()
    {
        if (type != Archetype.BOSS)
            return 0;
        if (health <= AITuning.BOSS_ENRAGE_FRACTION * max_health)
            return 3;
        if (health <= AITuning.BOSS_REINFORCE_FRACTION * max_health)
            return 2;
        return 1;
    }

    // Survive (TakeCover) weight: the archetype's, except the boss takes cover more in phase 2 and never in phase 3.
    public double surviveWeight()
    {
        int p = phase();
        if (p == 2)
            return AITuning.BOSS_REINFORCE_SURVIVE_WEIGHT;
        if (p == 3)
            return 0;
        return type.survive_weight;
    }

    // Tiles per ms: +30% for the enraged boss.
    public double speed()
    {
        return phase() == 3 ? type.speed * AITuning.BOSS_ENRAGE_SPEED : type.speed;
    }

    public void startWindup()
    {
        winding_up = true;
        windup_timer = type == Archetype.BOSS ? AITuning.WINDUP_MS_BOSS : AITuning.WINDUP_MS;
    }

    // End of the wind-up: hitscan if the player is still in sight, then cool down and give back the token.
    public void fire(AIContext ctx)
    {
        winding_up = false;
        if (type == Archetype.BOSS)
            attack_cooldown = phase() == 3 ? AITuning.BOSS_ENRAGE_COOLDOWN_MS : AITuning.BOSS_COOLDOWN_MS;
        else
            attack_cooldown = AITuning.COOLDOWN_MIN_MS
                           + ctx.random.nextDouble() * (AITuning.COOLDOWN_MAX_MS - AITuning.COOLDOWN_MIN_MS);
        ctx.tokens.release(this);
        shootAtPlayer(ctx, 1.0);
    }

    // One hitscan shot at the player: sound, hit roll (x accuracy_factor), infighting, damage. No-op without
    // line of sight. Shared by ShootPlayer and SuppressFire (which fires at half accuracy).
    public void shootAtPlayer(AIContext ctx, double accuracy_factor)
    {
        if (!can_see_player || !LineOfSight.clear(ctx.map, x, y, ctx.player.x, ctx.player.y))
            return;                     // lost the shot

        ctx.audio.playGunshot(AITuning.SOUND_ENEMY_SHOT, x, y, ctx);
        ctx.sound.emit(x, y, AITuning.SOUND_ENEMY_GUN, this); // hit or miss, other enemies hear it
        boolean on_screen = Combat.isOnScreen(ctx.player, x, y);
        if (on_screen)
            offscreen_hits = 0;
        // After one hit from outside the player's view, nothing more lands from there (fairness).
        boolean allowed = on_screen || offscreen_hits < 1;
        boolean hit = allowed && ctx.random.nextDouble() < Combat.enemyHitChance(this, ctx.player) * accuracy_factor;
        shots_this_sighting++;
        if (hit == false)
            PlaytestLog.event(ctx, "enemy_shot", x, y, "who=" + PlaytestLog.who(this) + ";hit=0;dmg=0;onscreen=" + (on_screen ? 1 : 0)
                              + ";action=" + currentAction().name);
        if (hit) {
            int damage = rollDamage(ctx);
            Enemy blocker = enemyInLineOfFire(ctx);
            if (blocker != null) {
                PlaytestLog.event(ctx, "enemy_shot", x, y, "who=" + PlaytestLog.who(this) + ";hit=0;dmg=0;onscreen=" + (on_screen ? 1 : 0)
                                  + ";action=" + currentAction().name + ";blocked=" + PlaytestLog.who(blocker));
                blocker.takeHitFrom(damage, this, ctx); // infighting: it was in the way
                return;
            }
            PlaytestLog.event(ctx, "enemy_shot", x, y, "who=" + PlaytestLog.who(this) + ";hit=1;dmg=" + damage + ";onscreen=" + (on_screen ? 1 : 0)
                              + ";action=" + currentAction().name
                              + String.format(java.util.Locale.ROOT, ";px=%.2f;py=%.2f", ctx.player.x, ctx.player.y));
            ctx.player.takeDamage(damage, x, y);
            Sound.play(AITuning.SOUND_PLAYER_HURT, ctx.volume);
            if (on_screen == false)
                offscreen_hits++;
        }
    }

    // A sound reached this enemy (SoundMap), or an ally told it where the player is (AlertAllies).
    public void hear(double sx, double sy)
    {
        heard_x = sx;
        heard_y = sy;
        time_since_heard = 0;
        alerted = true;
    }

    // Heard or saw the player recently enough to still be thinking about them (the ALERTED fact).
    public boolean isAlertedNow()
    {
        return (alerted && time_since_seen < AITuning.MEMORY_FORGET_MS) || time_since_heard < AITuning.MEMORY_FORGET_MS;
    }

    // The most recent clue: a heard sound if it is newer than the last sighting, else the last sighting.
    public double knownX()
    {
        return time_since_heard < time_since_seen ? heard_x : last_seen_x;
    }

    public double knownY()
    {
        return time_since_heard < time_since_seen ? heard_y : last_seen_y;
    }

    // Called when the player's shot lands. Alerts it, may stagger it, may kill it.
    public void takeHit(int damage, AIContext ctx)
    {
        if (dead)
            return;
        alerted = true;
        last_hit_by = "player";
        last_seen_x = ctx.player.x;     // it knows where the shot came from
        last_seen_y = ctx.player.y;
        time_since_seen = 0;
        applyDamage(damage, ctx);
    }

    // Called when another enemy's shot lands (infighting). A different archetype holds a grudge for 6 s,
    // which makes Revenge its top goal.
    public void takeHitFrom(int damage, Enemy attacker, AIContext ctx)
    {
        if (dead)
            return;
        last_hit_by = attacker != null ? PlaytestLog.who(attacker) : "?";
        applyDamage(damage, ctx);
        if (!dead && attacker != null && attacker != this && attacker.type != type) {
            grudge = attacker;
            grudge_timer = AITuning.GRUDGE_MS;
        }
    }

    private void applyDamage(int damage, AIContext ctx)
    {
        health -= damage;
        flash_timer = AITuning.PAIN_FLASH_MS;
        if (health <= 0) {
            die(ctx);
            return;
        }
        if (!low_health_morale_hit && health < AITuning.LOW_HEALTH_FRACTION * max_health) {
            low_health_morale_hit = true;
            loseMorale(AITuning.MORALE_LOW_HEALTH);
        }
        if (ctx.random.nextDouble() < type.pain_chance) {
            stagger_timer = AITuning.STAGGER_MS;
            abandonPlan(ctx);           // a stagger cancels the shot and the plan
            winding_up = false;
            windup_timer = 0;
            ctx.tokens.release(this);
            ctx.audio.play(AITuning.SOUND_ENEMY_PAIN, x, y, ctx);
        }
    }

    private void die(AIContext ctx)
    {
        health = 0;
        dead = true;
        death_timer = AITuning.DEATH_FADE_MS;
        PlaytestLog.event(ctx, "enemy_killed", x, y, "who=" + PlaytestLog.who(this) + ";by=" + last_hit_by);
        abandonPlan(ctx);
        winding_up = false;
        summoning = false;
        ctx.tokens.release(this);
        ctx.audio.play(AITuning.SOUND_ENEMY_DEATH, x, y, ctx);
        // Morale: squadmates within 8 tiles are shaken; if this was the squad leader, every member is.
        boolean leader_died = squad != null && squad.leader == this;
        for (Enemy ally : ctx.enemies) {
            if (ally == this || ally.dead || !Actions.sameSquad(this, ally))
                continue;
            double dx = ally.x - x, dy = ally.y - y;
            if (dx * dx + dy * dy <= AITuning.MORALE_ALLY_RANGE * AITuning.MORALE_ALLY_RANGE)
                ally.loseMorale(AITuning.MORALE_ALLY_DEATH);
            if (leader_died)
                ally.loseMorale(AITuning.MORALE_LEADER_DEATH);
        }
        role = Squad.Role.NONE;
    }

    // Skirmishers take 1.5x losses; the boss ignores morale.
    public void loseMorale(double amount)
    {
        if (type == Archetype.BOSS)
            return;
        if (type == Archetype.SKIRMISHER)
            amount *= AITuning.SKIRMISHER_MORALE_LOSS;
        morale = Math.max(0, morale - amount);
        updateBroken();
    }

    // Broken below MORALE_FLEE; back in the fight only above MORALE_RETURN (so it doesn't flicker).
    private void updateBroken()
    {
        if (morale < AITuning.MORALE_FLEE)
            broken = true;
        else if (morale > AITuning.MORALE_RETURN)
            broken = false;
    }

    // Morale comes back while the player has no line of sight to it.
    private void recoverMorale(double dt, AIContext ctx)
    {
        if (type == Archetype.BOSS || morale >= 1.0)
            return;
        if (!LineOfSight.clear(ctx.map, ctx.player.x, ctx.player.y, x, y)) {
            morale = Math.min(1.0, morale + AITuning.MORALE_RECOVERY_PER_MS * dt);
            updateBroken();
        }
    }

    // Infighting shot at another enemy (AttackGrudge): distance-based accuracy, no tokens.
    public void fireAt(Enemy target, AIContext ctx)
    {
        winding_up = false;
        attack_cooldown = AITuning.COOLDOWN_MIN_MS
                       + ctx.random.nextDouble() * (AITuning.COOLDOWN_MAX_MS - AITuning.COOLDOWN_MIN_MS);
        if (target.dead || !LineOfSight.clear(ctx.map, x, y, target.x, target.y))
            return;
        ctx.audio.playGunshot(AITuning.SOUND_ENEMY_SHOT, x, y, ctx);
        ctx.sound.emit(x, y, AITuning.SOUND_ENEMY_GUN, this);
        double distance = Math.hypot(target.x - x, target.y - y);
        double distance_factor = Math.max(AITuning.ACCURACY_MIN_DISTANCE_FACTOR,
                                Math.min(1.0, 1.0 - distance / AITuning.ACCURACY_FALLOFF_DISTANCE));
        if (ctx.random.nextDouble() < type.accuracy * distance_factor)
            target.takeHitFrom(rollDamage(ctx), this, ctx);
    }

    private int rollDamage(AIContext ctx)
    {
        return type.damage_min + ctx.random.nextInt(type.damage_max - type.damage_min + 1);
    }

    // The closest living enemy within INFIGHT_LINE_DISTANCE of the line from this enemy to the player,
    // and nearer than the player: it is in the way and takes the shot instead. Null if none.
    public Enemy enemyInLineOfFire(AIContext ctx)
    {
        double dx = ctx.player.x - x, dy = ctx.player.y - y;
        double length_sq = dx * dx + dy * dy;
        if (length_sq < 1e-9)
            return null;
        Enemy best = null;
        double best_t = 2;
        for (Enemy other : ctx.enemies) {
            if (other == this || other.dead)
                continue;
            double t = ((other.x - x) * dx + (other.y - y) * dy) / length_sq;
            if (t <= 0 || t >= 1)
                continue;
            double cx = x + t * dx - other.x, cy = y + t * dy - other.y;
            if (cx * cx + cy * cy <= AITuning.INFIGHT_LINE_DISTANCE * AITuning.INFIGHT_LINE_DISTANCE && t < best_t) {
                best_t = t;
                best = other;
            }
        }
        return best;
    }

    // Separation runs every tick, moving or not, so a group that reaches the player doesn't stay
    // stacked into one sprite.
    private void separate(double dt, AIContext ctx)
    {
        double push_x = 0;
        double push_y = 0;
        for (Enemy other : ctx.enemies) {
            if (other == this || other.dead)
                continue;
            double ox = x - other.x;
            double oy = y - other.y;
            double d = Math.sqrt(ox * ox + oy * oy);
            if (d >= AITuning.SEPARATION_RADIUS)
                continue;
            if (d < 1e-3) {
                // Exactly on top of each other: each enemy picks its own direction from its id
                // (golden-angle spacing), so a stacked group fans out instead of moving as one.
                ox = Math.cos(id * 2.39996);
                oy = Math.sin(id * 2.39996);
                d = 1e-3;
            }
            double strength = AITuning.SEPARATION_STRENGTH * dt * (1 - d / AITuning.SEPARATION_RADIUS);
            double length = Math.sqrt(ox * ox + oy * oy);
            push_x += ox / length * strength;
            push_y += oy / length * strength;
        }
        if (push_x == 0 && push_y == 0)
            return;
        if (!Collision.isBlocked(ctx.map, x + push_x, y))
            x += push_x;
        if (!Collision.isBlocked(ctx.map, x, y + push_y))
            y += push_y;
    }

    // Follow an A* path to a goal point, re-searching when the goal changes tile (rate limited)
    // or when the current path runs out.
    // Returns false when the goal can't be reached (no path and no straight line).
    public boolean goTo(double goal_x, double goal_y, double dt, AIContext ctx)
    {
        return goTo(goal_x, goal_y, dt, ctx, false);
    }

    // avoid_danger: path around tiles the player can see (cover, flee and flank moves).
    public boolean goTo(double goal_x, double goal_y, double dt, AIContext ctx, boolean avoid_danger)
    {
        int goal_tile_x = (int)goal_x;
        int goal_tile_y = (int)goal_y;

        boolean goal_moved = goal_tile_x != target_tile_x || goal_tile_y != target_tile_y;
        boolean path_done = path_index >= path.size();
        boolean searched = false;
        if ((goal_moved || path_done) && repath_cooldown <= 0) {
            searched = true;
            path = avoid_danger
                ? ctx.nav.findPath((int)x, (int)y, goal_tile_x, goal_tile_y, Actions.influence(this, ctx).danger, AITuning.DANGER_PATH_WEIGHT)
                : ctx.nav.findPath((int)x, (int)y, goal_tile_x, goal_tile_y);
            path_index = 0;
            target_tile_x = goal_tile_x;
            target_tile_y = goal_tile_y;
            repath_cooldown = AITuning.REPATH_INTERVAL_MS + ctx.random.nextDouble() * AITuning.REPATH_JITTER_MS;
        }

        if (path_index >= path.size()) {
            // On the goal tile (or unreachable): step straight at the goal point if nothing is in the way.
            if (LineOfSight.clear(ctx.map, x, y, goal_x, goal_y)) {
                moveToward(goal_x, goal_y, dt, ctx);
                return true;
            }
            if ((int)x == goal_tile_x && (int)y == goal_tile_y)
                return true;
            // New goal but the repath is still on cooldown: wait instead of failing. Otherwise a target that
            // moves every replan (fleeing) keeps failing and the enemy just stands there.
            return !searched && goal_moved;
        }

        double[] node = path.get(path_index);
        double ndx = node[0] - x;
        double ndy = node[1] - y;
        if (ndx * ndx + ndy * ndy < AITuning.ARRIVE_DISTANCE * AITuning.ARRIVE_DISTANCE) {
            path_index++;
            if (path_index >= path.size())
                return true;
            node = path.get(path_index);
        }
        moveToward(node[0], node[1], dt, ctx);
        return true;
    }

    private void moveToward(double tx, double ty, double dt, AIContext ctx)
    {
        double dx = tx - x;
        double dy = ty - y;
        double distance = Math.sqrt(dx * dx + dy * dy);
        if (distance < 1e-6)
            return;

        double step = Math.min(speed() * dt, distance);
        double move_x = dx / distance * step;
        double move_y = dy / distance * step;

        // Same per-axis collision as Player.update(), so enemies slide along walls instead of sticking.
        if (!Collision.isBlocked(ctx.map, x + move_x, y))
            x += move_x;
        if (!Collision.isBlocked(ctx.map, x, y + move_y))
            y += move_y;

        moving = true;
        turnToward(Math.atan2(dy, dx), dt);
    }

    public void facePlayer(AIContext ctx, double dt)
    {
        turnToward(Math.atan2(ctx.player.y - y, ctx.player.x - x), dt);
    }

    // Rotate toward a heading at a capped rate.
    public void turnToward(double target, double dt)
    {
        double diff = angleDifference(target, angle);
        double max_turn = AITuning.TURN_RATE * dt;
        if (Math.abs(diff) <= max_turn)
            angle = target;
        else
            angle += Math.signum(diff) * max_turn;
    }

    // Signed difference a - b, wrapped to [-PI, PI].
    public static double angleDifference(double a, double b)
    {
        double diff = a - b;
        while (diff > Math.PI) diff -= 2 * Math.PI;
        while (diff < -Math.PI) diff += 2 * Math.PI;
        return diff;
    }

    public boolean isMoving()
    {
        return moving;
    }

    // Still drawn: alive, or dead and fading.
    public boolean isDrawn()
    {
        return !dead || death_timer > 0;
    }

    // The ARGB tint to draw this frame: death beats pain flash beats wind-up beats archetype identity.
    public int currentTint()
    {
        if (dead)
            return AITuning.TINT_DEAD;
        if (flash_timer > 0)
            return AITuning.TINT_PAIN;
        if (winding_up) {
            // Ramps from faint to strong red as the shot gets closer.
            double windup_ms = type == Archetype.BOSS ? AITuning.WINDUP_MS_BOSS : AITuning.WINDUP_MS;
            double progress = 1.0 - Math.min(1.0, windup_timer / windup_ms);
            int alpha = (int)(60 + 160 * progress);
            return (alpha << 24) | (AITuning.TINT_WINDUP & 0x00FFFFFF);
        }
        if (summoning)
            return AITuning.TINT_SUMMON;
        if (phase() == 3) {
            // Enraged: pulses between faint and strong red.
            double wave = 0.5 + 0.5 * Math.sin(clock * 2 * Math.PI / AITuning.BOSS_ENRAGE_PULSE_MS);
            int alpha = (int)(60 + 140 * wave);
            return (alpha << 24) | (AITuning.TINT_WINDUP & 0x00FFFFFF);
        }
        return type.tint;
    }
}

/*
 * What an enemy wants: a set of facts for the planner to reach and a utility score.
 * Goals are tried from highest utility down, so Pressure only wins when KillPlayer has no plan.
 */
public enum Goal
{
    // KillPlayer also wants allies alerted, so the first thing an enemy does on sight is call for help.
    // Lone enemies count as already alerted.
    KILL_PLAYER(WorldState.TARGET_DOWN | WorldState.ALLIES_ALERTED),
    PRESSURE(WorldState.IN_FLANK_POSITION),
    SURVIVE(WorldState.SAFE),
    HEAL(WorldState.HEALED),
    FLEE(WorldState.SAFE),
    INVESTIGATE(WorldState.AT_LAST_KNOWN_POS),
    REVENGE(WorldState.GRUDGE_TARGET_DOWN),
    PIN(WorldState.PLAYER_PINNED),
    REINFORCE(WorldState.REINFORCED),   // the boss, once, when phase 2 starts
    IDLE(0);

    public final long desired;

    Goal(long desired)
    {
        this.desired = desired;
    }

    // Raw utility, before hysteresis. `state` is the sensed world state.
    public double utility(Enemy e, long state, AIContext ctx)
    {
        Archetype t = e.type;
        boolean visible = WorldState.has(state, WorldState.PLAYER_VISIBLE);
        switch (this) {
            case KILL_PLAYER:
                return killUtility(e, visible, ctx);
            case PRESSURE: {
                // Satisfied once in a flank position: then KillPlayer takes over and it shoots from there.
                if (WorldState.has(state, WorldState.IN_FLANK_POSITION))
                    return 0;
                double factor = e.role == Squad.Role.FLANKER ? AITuning.FLANKER_PRESSURE_FACTOR : AITuning.PRESSURE_FACTOR;
                return factor * killUtility(e, visible, ctx);
            }
            case SURVIVE: {
                // Full weight while seen or seen in the last 4 s. With 0.5 when out of sight, a hurt enemy
                // stepped back out the moment it broke line of sight and never actually reached cover.
                // Below LOW_HEALTH_FRACTION it gets a flat bonus so a badly hurt enemy goes for cover instead of
                // trading shots. If there's no cover the plan fails and it fights anyway. The boss doesn't back off.
                double hurt = 1.0 - e.health / (double)e.max_health;
                boolean exposed = visible || e.time_since_seen < AITuning.MEMORY_PURSUE_MS;
                double bonus = WorldState.has(state, WorldState.LOW_HEALTH) && e.type != Archetype.BOSS
                    ? AITuning.LOW_HEALTH_BONUS : 0;
                return (e.surviveWeight() * hurt * hurt + bonus) * (exposed ? 1.0 : AITuning.SURVIVE_UNSEEN_FACTOR);
            }
            case HEAL:
                // Gets the same low-health bonus as Survive, so a hurt enemy with a pack nearby goes for the pack.
                return WorldState.has(state, WorldState.LOW_HEALTH | WorldState.HEALTH_AVAILABLE)
                    ? t.heal_weight + AITuning.LOW_HEALTH_BONUS : 0;
            case FLEE:
                // Bonus while broken, so a broken enemy keeps running until morale is back over 0.6.
                return t.flee_weight * (1.0 - e.morale) + (e.broken ? AITuning.BROKEN_FLEE_BONUS : 0);
            case INVESTIGATE: {
                if (!WorldState.has(state, WorldState.ALERTED) || visible)
                    return 0;
                // Halved in the first 4 s after losing sight, so KillPlayer chases first.
                boolean recent = e.time_since_seen < AITuning.MEMORY_PURSUE_MS;
                return t.investigate_weight * (recent ? AITuning.INVESTIGATE_EARLY_FACTOR : 1.0);
            }
            case REVENGE: {
                if (e.grudge == null || e.grudge.dead)
                    return 0;
                double gx = e.grudge.x - e.x;
                double gy = e.grudge.y - e.y;
                boolean close = gx * gx + gy * gy <= AITuning.REVENGE_RANGE * AITuning.REVENGE_RANGE;
                return close ? AITuning.REVENGE_FACTOR * t.kill_weight : 0;
            }
            case PIN:
                // The squad's suppressor while it sees the player. Has to beat KillPlayer + hysteresis or it
                // never wins. Scaled by morale so a shaken suppressor gives up.
                return e.role == Squad.Role.SUPPRESSOR && visible ? AITuning.PIN_FACTOR * killUtility(e, true, ctx) : 0;
            case REINFORCE:
                return e.phase() >= 2 && !e.summoned ? AITuning.SUMMON_UTILITY : 0;
            case IDLE:
            default:
                return AITuning.IDLE_UTILITY;
        }
    }

    private static double killUtility(Enemy e, boolean visible, AIContext ctx)
    {
        double awareness;
        if (visible)
            awareness = 1.0;
        else if (e.time_since_seen < AITuning.MEMORY_PURSUE_MS)
            awareness = AITuning.KILL_REMEMBERED_FACTOR;
        else
            awareness = 0;
        // The player ran out of shells and is back on the pistol: everyone pushes in (+0.2).
        double weight = e.type.kill_weight + (ctx.player.outOfShells() ? AITuning.OUT_OF_SHELLS_KILL_BONUS : 0);
        return weight * e.morale * awareness;
    }
}

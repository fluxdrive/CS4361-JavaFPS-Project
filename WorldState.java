/*
 * Planner facts, one bit each in a long. sense() turns an enemy's current knowledge into these bits.
 */
public final class WorldState
{
    // Facts that can be true in the real world
    public static final long PLAYER_VISIBLE     = 1L << 0;
    public static final long IN_ATTACK_RANGE    = 1L << 1;
    public static final long HAS_TOKEN          = 1L << 2;
    public static final long IN_COVER           = 1L << 3;  // InfluenceMap cover score at its tile
    public static final long LOW_HEALTH         = 1L << 4;
    public static final long LOW_MORALE         = 1L << 5;
    public static final long ALERTED            = 1L << 6;
    public static final long AT_LAST_KNOWN_POS  = 1L << 7;
    public static final long ALLIES_ALERTED     = 1L << 8;   // called, or nobody nearby to call
    public static final long HEALTH_AVAILABLE   = 1L << 9;   // an untaken pack within 8 path tiles (checked when hurt)
    public static final long PLAYER_PINNED      = 1L << 10;  // the squad's suppressor fired in the last 1.5 s
    public static final long IN_FLANK_POSITION  = 1L << 11;  // InfluenceMap flank score at its tile

    // Goal-only facts: actions produce them in the planner, but they are never true in the real state
    public static final long TARGET_DOWN        = 1L << 12;
    public static final long SAFE               = 1L << 13;
    public static final long HEALED             = 1L << 14;
    public static final long GRUDGE_TARGET_DOWN = 1L << 15;
    public static final long REINFORCED         = 1L << 16; // the boss's Summon has run

    private static final String[] NAMES = {
        "PLAYER_VISIBLE", "IN_ATTACK_RANGE", "HAS_TOKEN", "IN_COVER", "LOW_HEALTH", "LOW_MORALE",
        "ALERTED", "AT_LAST_KNOWN_POS", "ALLIES_ALERTED", "HEALTH_AVAILABLE", "PLAYER_PINNED",
        "IN_FLANK_POSITION", "TARGET_DOWN", "SAFE", "HEALED", "GRUDGE_TARGET_DOWN",
        "REINFORCED"
    };

    private WorldState()
    {
    }

    public static boolean has(long state, long facts)
    {
        return (state & facts) == facts;
    }

    public static long set(long state, long facts, boolean on)
    {
        return on ? state | facts : state & ~facts;
    }

    // Condense the blackboard into facts. Call once per replan, not per planner node.
    public static long sense(Enemy e, AIContext ctx)
    {
        long s = 0;
        double dx = ctx.player.x - e.x;
        double dy = ctx.player.y - e.y;
        double distance_sq = dx * dx + dy * dy;
        double lx = e.knownX() - e.x;
        double ly = e.knownY() - e.y;

        s = set(s, PLAYER_VISIBLE, e.can_see_player);
        // In range, and not closer than it wants to be (Grunts and Skirmishers keep 5 tiles from a loaded shotgun).
        s = set(s, IN_ATTACK_RANGE, Actions.inGoodRange(e, ctx));
        s = set(s, HAS_TOKEN, e.holds_token);
        s = set(s, LOW_HEALTH, e.health < AITuning.LOW_HEALTH_FRACTION * e.max_health);
        s = set(s, LOW_MORALE, e.broken);
        // "Alerted" for planning: saw or heard something in the last 12 s, not just "has ever seen them".
        s = set(s, ALERTED, e.isAlertedNow());
        s = set(s, AT_LAST_KNOWN_POS, lx * lx + ly * ly <= AITuning.ARRIVED_DISTANCE * AITuning.ARRIVED_DISTANCE);
        // Already called, or nobody nearby to call.
        s = set(s, ALLIES_ALERTED, e.called_allies || !Actions.anyoneToCall(e, ctx));
        s = set(s, PLAYER_PINNED, Actions.pinned(e, ctx));
        if (WorldState.has(s, LOW_HEALTH))
            s = set(s, HEALTH_AVAILABLE, Actions.findPack(e, ctx) != null);
        if (e.isAlertedNow()) {
            InfluenceMap map = Actions.influence(e, ctx);
            s = set(s, IN_FLANK_POSITION, map.at(map.flank, e.x, e.y) >= AITuning.FLANK_GOOD_SCORE);
            s = set(s, IN_COVER, !e.can_see_player && map.at(map.cover, e.x, e.y) >= AITuning.COVER_GOOD_SCORE);
        }
        return s;
    }

    // The facts whose change forces a replan, computed cheaply every tick (sense() runs only on replans).
    public static long keyFacts(Enemy e)
    {
        long s = 0;
        s = set(s, PLAYER_VISIBLE, e.can_see_player);
        s = set(s, LOW_HEALTH, e.health < AITuning.LOW_HEALTH_FRACTION * e.max_health);
        s = set(s, LOW_MORALE, e.broken);
        s = set(s, ALERTED, e.isAlertedNow());
        return s;
    }
    
    // "PLAYER_VISIBLE | HAS_TOKEN", for tests and the F3 overlay.
    // The name of a single fact bit, or null past the last fact.
    public static String factName(long fact)
    {
        int bit = Long.numberOfTrailingZeros(fact);
        return bit < NAMES.length ? NAMES[bit] : null;
    }

    public static String toString(long state)
    {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < NAMES.length; i++) {
            if ((state & (1L << i)) != 0) {
                if (b.length() > 0)
                    b.append(" | ");
                b.append(NAMES[i]);
            }
        }
        return b.length() == 0 ? "(none)" : b.toString();
    }
}

/*
 * All the enemy AI and combat numbers. Times in ms, distances in tiles, angles in radians unless the
 * name says otherwise. ai_tuning.txt can override any of these (F5 reloads it in game).
 */
public class AITuning
{
    // Movement
    public static double TURN_RATE = 0.004;            // rad per ms, so the 8 sprite directions rotate smoothly
    public static double SCAN_TURN_RATE = 0.0015;      // rad per ms while looking around a last known position
    public static double ARRIVE_DISTANCE = 0.1;        // advance to the next path node within this distance
    public static double SEPARATION_RADIUS = 0.5;      // enemies closer than this push apart
    public static double SEPARATION_STRENGTH = 0.002;  // tiles per ms at full overlap (above walking speed, so crowds spread)
    public static double MAX_DT_MS = 50;               // clamp so a hitch can't teleport enemies through walls

    // Pathing
    public static double REPATH_INTERVAL_MS = 250;  // minimum time between A* searches per enemy
    public static double REPATH_JITTER_MS = 100;    // random extra delay so enemies don't search on the same frame
    public static double DIAGONAL_COST = Math.sqrt(2.0);

    // Perception
    public static double FOV_HALF_DEGREES = 75;           // unalerted enemies; sneaking happens outside this
    public static double FOV_HALF_DEGREES_ALERTED = 180;  // alerted enemies look all around
    public static double MEMORY_PURSUE_MS = 4000;         // under this: chase the last known position
    public static double MEMORY_FORGET_MS = 12000;        // under this: look around there; over it: idle (still alerted)
    public static double ALERTED_REACTION_FACTOR = 0.6;   // reaction delay multiplier on later sightings
    public static double ARRIVED_DISTANCE = 0.5;          // "at the last known position"

    // Decision making (GOAP)
    public static double REPLAN_INTERVAL_MS = 250;    // at most this often per enemy
    public static int REPLANS_PER_FRAME = 3;          // spreads alert spikes over frames
    public static double GOAL_HYSTERESIS = 0.1;       // bonus for the current goal, stops flip-flopping
    public static int PLANNER_MAX_DEPTH = 4;          // actions per plan
    public static int PLANNER_MAX_EXPANSIONS = 200;   // search nodes per plan
    public static double LOW_HEALTH_FRACTION = 0.35;  // LOW_HEALTH below this share of max health
    public static double MORALE_FLEE = 0.3;           // LOW_MORALE below this
    public static double MORALE_RETURN = 0.6;         // rejoins the fight above this

    // Sound (flood-fill steps through open tiles)
    public static int SOUND_PLAYER_GUN = 12;
    public static int SOUND_ENEMY_GUN = 8;
    public static int SOUND_DOOR = 6;

    // Influence maps
    public static double INFLUENCE_INTERVAL_MS = 500;
    public static double DANGER_RANGE = 12;       // danger = 1 - distance / this, where the player can see
    public static double COVER_MIN_DISTANCE = 3;  // cover and flank tiles are 3..8 tiles from the player
    public static double COVER_MAX_DISTANCE = 8;
    public static double COVER_IDEAL_DISTANCE = 5;
    public static double COVER_GOOD_SCORE = 0.2;  // IN_COVER when the enemy's own tile scores this
    public static double DANGER_PATH_WEIGHT = 4;  // extra path cost per unit of danger on a tile

    // Actions
    public static double ALERT_RADIUS = 10;          // AlertAllies reaches enemies this close
    public static double ALERT_PAUSE_MS = 400;
    public static double COVER_SEARCH_RADIUS = 6;    // TakeCover looks this far from the enemy
    public static double FLEE_SEARCH_RADIUS = 10;
    public static double FLEE_MAX_DANGER = 0.1;  // "low-danger" for a flee tile
    public static double FLEE_MIN_STEP = 2;      // a flee tile is at least this far from the enemy and this much farther from the player
    public static double VIEW_TILE_RADIUS = 10;  // AcquireToken looks this far from the enemy for a tile in the player's view
    public static double VIEW_TILE_INTERVAL_MS = 500;
    public static double COVER_REJECT_MS = 3000;     // a cover tile the player could still see is skipped this long
    public static double FLEE_COST_FACTOR = 1.5;
    public static int TILE_CANDIDATES = 5;          // best-scoring tiles tried for a path
    public static double AMBUSH_MAX_MOVE = 3;       // tiles an Ambusher will walk from its spot
    public static double ATTACK_TILE_MARGIN = 0.3;  // attack tiles sit at least this far inside the range (both ends)
    public static double FLANK_MAX_DISTANCE = 8;    // flank targets within this of the player
    public static double FLANK_GOOD_SCORE = 0.25;   // IN_FLANK_POSITION when the enemy's own spot scores this

    // Squads
    public static double SQUAD_LINK_DISTANCE = 6;    // spawns this many walking tiles apart join one squad
    public static double ROLES_INTERVAL_MS = 500;
    public static double MORALE_LEADER_DEATH = 0.4;  // every member, when the squad leader dies
    public static double SUPPRESS_DURATION_MS = 2000;
    public static double SUPPRESS_SHOT_MS = 350;   // time between suppressing shots (normal: ~1.5 s)
    public static double SUPPRESS_ACCURACY = 0.3;  // hit chance multiplier while suppressing
    public static double PIN_MS = 1500;            // PLAYER_PINNED lasts this long after a suppressing shot

    // Goal utility factors
    public static double KILL_REMEMBERED_FACTOR = 0.7;    // KillPlayer when the player was seen < 4 s ago
    public static double LOW_HEALTH_BONUS = 1.5;      // added to Survive and Heal below LOW_HEALTH_FRACTION
    public static double SURVIVE_UNSEEN_FACTOR = 0.5;     // Survive when the player can't see it
    public static double PRESSURE_FACTOR = 0.9;           // Pressure = this x KillPlayer
    public static double FLANKER_PRESSURE_FACTOR = 1.15;  // flankers: flanking beats shooting, even with the 0.1 hysteresis
    public static double PIN_FACTOR = 1.25;               // Pin = this x kill weight for the suppressor (beats KillPlayer + hysteresis)
    public static double INVESTIGATE_EARLY_FACTOR = 0.5;  // Investigate in the first 4 s after losing sight
    public static double REVENGE_FACTOR = 1.2;            // Revenge = this x kill weight
    public static double REVENGE_RANGE = 8;               // tiles to the grudge target
    public static double IDLE_UTILITY = 0.05;

    // Attack tokens
    public static int TOKENS_RANGED = 2;              // normal difficulty (1 easy, 3 hard)
    public static double TOKEN_LOST_SIGHT_MS = 1000;  // a holder that can't see the player this long gives it back

    // Shot sequence
    public static double GRACE_PERIOD_MS = 2000;     // no enemy fires this soon after the level starts or restarts
    public static double WINDUP_MS = 400;
    public static double WINDUP_MS_BOSS = 600;
    public static double COOLDOWN_MIN_MS = 900;      // randomized per shot so groups don't fire in sync
    public static double COOLDOWN_MAX_MS = 1400;

    // Accuracy
    public static double ACCURACY_FALLOFF_DISTANCE = 12;   // distance factor = clamp(1 - d / this, min, 1)
    public static double ACCURACY_MIN_DISTANCE_FACTOR = 0.15;
    public static double MOVING_SPEED_THRESHOLD = 0.0015;  // player tiles per ms that count as moving
    public static double MOVING_ACCURACY_FACTOR = 0.6;     // reward for strafing
    public static double EXPOSURE_RAMP_MS = 2000;          // continuous sight before full accuracy

    // Damage reactions
    public static double STAGGER_MS = 300;
    public static double PAIN_FLASH_MS = 120;
    public static double DEATH_FADE_MS = 400;        // a dead enemy stays drawn (dark red) this long
    public static double PLAYER_HURT_FLASH_MS = 150;
    public static double PLAYER_HURT_ARROW_MS = 800;

    // Player weapons
    public static double WEAPON_SWITCH_MS = 300;
    public static int SHOTGUN_PICKUP_SHELLS = 8;
    public static int AMMO_PICKUP_SHELLS = 4;             // shells per ammo pickup
    public static double SHOTGUN_KEEP_AWAY = 5;           // Grunts and Skirmishers stay beyond this vs a loaded shotgun
    public static double OUT_OF_SHELLS_KILL_BONUS = 0.2;  // KillPlayer weight when the player ran dry

    // Health packs, morale, infighting
    public static int HEAL_AMOUNT = 30;
    public static double HEALTH_SEARCH_PATH = 8;   // HEALTH_AVAILABLE: an untaken pack this many path tiles away
    public static double MORALE_ALLY_DEATH = 0.3;  // an ally within MORALE_ALLY_RANGE dies
    public static double MORALE_ALLY_RANGE = 8;
    public static double MORALE_LOW_HEALTH = 0.2;               // own health drops below 35% (once)
    public static double MORALE_RECOVERY_PER_MS = 0.05 / 1000;  // while the player has no line of sight to it
    public static double SKIRMISHER_MORALE_LOSS = 1.5;
    public static double BROKEN_FLEE_BONUS = 0.5;    // Flee utility bonus while broken (morale fell below 0.3, not yet back over 0.6)
    public static double GRUDGE_MS = 6000;
    public static double INFIGHT_LINE_DISTANCE = 0.3; // an enemy this close to a shot's line takes the hit

    // Boss phases (health-triggered): 1 Assault above 50%, 2 Reinforce at 50% or below, 3 Enrage at 20% or below
    public static double BOSS_REINFORCE_FRACTION = 0.5;
    public static double BOSS_ENRAGE_FRACTION = 0.2;
    public static double BOSS_COOLDOWN_MS = 700;         // phases 1 and 2
    public static double BOSS_ENRAGE_COOLDOWN_MS = 500;
    public static double BOSS_REINFORCE_SURVIVE_WEIGHT = 0.8;  // TakeCover (Survive) weight in phase 2
    public static double BOSS_ENRAGE_SPEED = 1.3;              // speed multiplier in phase 3
    public static double BOSS_ENRAGE_PULSE_MS = 500;           // pulsing red tint period in phase 3
    public static int SUMMON_COUNT = 2;                        // Grunts called in, once
    public static double SUMMON_CAST_MS = 800;                 // the boss stands and roars this long first
    public static double SUMMON_UTILITY = 3.0;                 // beats every other goal once phase 2 starts
    public static double SUMMON_MIN_PLAYER_DISTANCE = 3;       // never spawn on top of the player
    public static int TINT_SUMMON = 0xA0FFD040;                // yellow while casting Summon

    // Player gun
    public static double HIT_HALF_WIDTH = 0.35;  // how far from a ray an enemy can be and still be hit
    public static double FIRE_FLASH_MS = 80;     // first-person muzzle flash

    // Shot effects (Effects)
    public static double PUFF_MS = 300;            // how long a smoke or blood puff lasts
    public static int PUFF_MAX = 48;               // puffs alive at once
    public static double PUFF_WALL_OFFSET = 0.08;  // tiles a wall puff sits in front of the wall

    // Session logs in playtest_logs/ (PlaytestLog)
    public static boolean PLAYTEST_LOG = true;          // false: no playtest_logs/ files

    // Player hearing (AudioTracer). Enemies hear through SoundMap; these only shape what the player hears.
    public static int AUDIO_MAX_STEPS = 16;       // an occluded sound farther than this many walking tiles is silent
    public static double AUDIO_OCCLUSION_DB = 6;  // extra loss when there is no line of sight
    public static double AUDIO_MIN_DB = -45;      // quieter than this (after the menu volume) isn't played
    public static double ECHO_INTERVAL_MS = 500;  // how often the room size is measured
    public static int ECHO_RAYS = 64;
    public static double ECHO_MIN_ROOM = 4;  // tiles; smaller rooms (corridors) get no echo
    public static double ECHO_DB = 9;        // the echo copy is this much quieter
    public static double TILE_METERS = 2;
    public static double SPEED_OF_SOUND = 343;       // m/s

    // Sounds. gunshot, empty and hurt are the team's; the rest are placeholder tones (replace the files, keep the names)
    public static final String SOUND_PISTOL = "gunshot.wav";
    public static final String SOUND_SHOTGUN = "shotgun.wav";
    public static final String SOUND_DRY_CLICK = "empty.wav";
    public static final String SOUND_ENEMY_SHOT = "enemy_shot.wav";
    public static final String SOUND_ENEMY_ALERT = "enemy_alert.wav";
    public static final String SOUND_ENEMY_PAIN = "enemy_pain.wav";
    public static final String SOUND_ENEMY_DEATH = "enemy_death.wav";
    public static final String SOUND_PLAYER_HURT = "hurt.wav";

    // Archetype identity tints (ARGB, alpha = blend strength). Grunt keeps the imp's own colors.
    public static int TINT_NONE = 0x00000000;
    public static int TINT_SKIRMISHER = 0x703070FF;  // blue (stronger alpha: blue barely shows on the brown imp)
    public static int TINT_AMBUSHER = 0x4040FF60;    // slightly green
    public static int TINT_BOSS = 0x50A00000;        // dark red

    // Feedback tints
    public static int TINT_WINDUP = 0xFFFF2020;  // alpha ramps up over the wind-up
    public static int TINT_PAIN = 0xC0FFFFFF;    // white flash
    public static int TINT_DEAD = 0xC0400000;    // dark red while the body fades
}

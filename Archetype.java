/*
 * Enemy types. They all run the same AI, just with different numbers.
 * Fields aren't final so ai_tuning.txt can change them. Health only changes on the next level start.
 */
public enum Archetype
{
    //          health speed   sight attack reactMs accuracy dmgMin dmgMax pain
    //          kill  survive heal flee investigate  move_cost alert_cost flee_cost cover_cost  ambush tint
    GRUNT(      50,    0.0012, 10,   7,     450,    0.60,    8,     12,    0.50,
                1.0,  0.5,    0.6, 0.6, 0.8,         0.8,     1.0,      1.0,     1.0,       false, AITuning.TINT_NONE),
    SKIRMISHER( 35,    0.0016, 12,   6,     350,    0.50,    6,     10,    0.70,
                0.7,  1.0,    0.9, 1.2, 1.0,         1.0,     0.5,      0.6,     1.0,       false, AITuning.TINT_SKIRMISHER),
    AMBUSHER(   60,    0.0010, 10,   9,     300,    0.75,    12,    16,    0.40,
                1.0,  0.4,    0.3, 0.3, 0.2,         3.0,     1.0,      1.0,     1.0,       true,  AITuning.TINT_AMBUSHER),
    BOSS(       400,   0.0009, 14,   10,    500,    0.70,    20,    20,    0.15,
                1.5,  0.3,    0.0, 0.0, 0.5,         1.0,     1.0,      1.0,     2.0,       false, AITuning.TINT_BOSS);

    // Body
    public int health;
    public double speed;         // tiles per ms (the player moves at 0.002)
    public double sight_range;   // tiles
    public double attack_range;  // tiles

    // Combat
    public double reaction_ms;  // delay between first spotting the player and the first shot
    public double accuracy;     // base hit chance, before movement and exposure modifiers
    public int damage_min;
    public int damage_max;
    public double pain_chance;     // chance a hit staggers this enemy

    // Goal weights (utility multipliers)
    public double kill_weight;
    public double survive_weight;
    public double heal_weight;
    public double flee_weight;
    public double investigate_weight;

    // Action cost multipliers
    public double move_cost;
    public double alert_cost;
    public double flee_cost;
    public double cover_cost;

    // Special
    public final boolean starts_in_ambush;  // deaf and holds its spot until it sees the player
    public int tint;                        // faint ARGB identity tint, alpha = strength

    Archetype(int health, double speed, double sight_range, double attack_range,
              double reaction_ms, double accuracy, int damage_min, int damage_max, double pain_chance,
              double kill_weight, double survive_weight, double heal_weight, double flee_weight, double investigate_weight,
              double move_cost, double alert_cost, double flee_cost, double cover_cost,
              boolean starts_in_ambush, int tint)
    {
        this.health = health;
        this.speed = speed;
        this.sight_range = sight_range;
        this.attack_range = attack_range;
        this.reaction_ms = reaction_ms;
        this.accuracy = accuracy;
        this.damage_min = damage_min;
        this.damage_max = damage_max;
        this.pain_chance = pain_chance;
        this.kill_weight = kill_weight;
        this.survive_weight = survive_weight;
        this.heal_weight = heal_weight;
        this.flee_weight = flee_weight;
        this.investigate_weight = investigate_weight;
        this.move_cost = move_cost;
        this.alert_cost = alert_cost;
        this.flee_cost = flee_cost;
        this.cover_cost = cover_cost;
        this.starts_in_ambush = starts_in_ambush;
        this.tint = tint;
    }
}

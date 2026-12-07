/*
 * Gun stats. Both guns are hitscan.
 */
public class Weapon
{
    public final String name;
    public int damage;            // per pellet
    public int pellets;
    public int sound_radius;      // tiles, how far enemies can hear it
    public boolean uses_ammo;
    public double cooldown_ms;
    public double spread_rad;     // half-angle of the pellet spread
    public double falloff_start;  // tiles; damage drops linearly to 40% at twice this

    public static final Weapon PISTOL = new Weapon("PISTOL", 15, 1, AITuning.SOUND_PLAYER_GUN, false, 400, 0.0, 99);
    // Used to be 12 damage, 900 ms, 0.105 spread. That killed everything within 3 tiles in one shot.
    public static final Weapon SHOTGUN = new Weapon("SHOTGUN", 10, 7, 14, true, 1000, 0.13, 3);

    public Weapon(String name, int damage, int pellets, int sound_radius, boolean uses_ammo,
                  double cooldown_ms, double spread_rad, double falloff_start)
    {
        this.name = name;
        this.damage = damage;
        this.pellets = pellets;
        this.sound_radius = sound_radius;
        this.uses_ammo = uses_ammo;
        this.cooldown_ms = cooldown_ms;
        this.spread_rad = spread_rad;
        this.falloff_start = falloff_start;
    }

    // Full damage up to falloff_start, then down to 40% at twice that distance.
    public int damageAt(double distance)
    {
        if (distance <= falloff_start)
            return damage;
        double t = Math.min(1.0, (distance - falloff_start) / falloff_start);
        return (int)Math.round(damage * (1.0 - 0.6 * t));
    }
}

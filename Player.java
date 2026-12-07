import java.awt.event.KeyEvent;

public class Player
{
    public double x;
    public double y;
    public double angle;
    
    public int max_health = 100;
    public int health = 100;
    public int ammo = 0;                // shotgun shells (only the shotgun uses ammo)
    public int keys = 0;
    public boolean has_gun = false;     // has picked up the pistol
    public boolean has_shotgun = false;
    
    // Combat (enemies and combat code read these)
    public Weapon weapon = Weapon.PISTOL;         // the weapon in hand (only usable if owned, see hasWeapon)
    public double switch_timer = 0;               // ms left of a weapon switch; no firing meanwhile
    public boolean auto_switched = false;         // on the pistol because the shells ran out (not the player's choice)
    public double fire_cooldown = 0;              // ms until the gun can fire again
    public double fire_flash = 0;                 // ms left of the first-person muzzle flash
    public double since_shot = Double.MAX_VALUE;  // ms since the last shot, for the gun animation
    public double speed = 0;                      // tiles per ms moved this tick; strafing lowers enemy accuracy
    public double bob_phase = 0;                  // walking bob for the first-person gun
    public double hurt_timer = 0;                 // ms left of the red damage flash
    public double hurt_arrow_timer = 0;           // ms left of the arrow pointing at the shooter
    public double hurt_from_x, hurt_from_y;       // where the last hit came from, for the HUD arrow
    
    public Player(double x, double y, double angle)
    {
        this.x = x;
        this.y = y;
        this.angle = angle;
    }
    
    public void takeDamage(int amount)
    {
        health -= amount;
        if (health < 0)
            health = 0;
    }
    
    // Damage from a known source: also starts the damage flash and points the HUD arrow at the shooter.
    public void takeDamage(int amount, double from_x, double from_y)
    {
        takeDamage(amount);
        hurt_timer = AITuning.PLAYER_HURT_FLASH_MS;
        hurt_arrow_timer = AITuning.PLAYER_HURT_ARROW_MS;
        hurt_from_x = from_x;
        hurt_from_y = from_y;
    }
    
    public boolean hasWeapon(Weapon w)
    {
        return w == Weapon.SHOTGUN ? has_shotgun : has_gun;
    }
    
    // Armed with something that can fire right now (the HUD and the first-person gun use this).
    public boolean armed()
    {
        return hasWeapon(weapon);
    }
    
    // Out of shells and pushed back to the pistol: enemies press harder (KillPlayer +0.2).
    public boolean outOfShells()
    {
        return auto_switched && weapon == Weapon.PISTOL;
    }
    
    // Put a weapon in hand (with the switch delay). automatic = the game did it because the shells ran out.
    public void switchTo(Weapon w, boolean automatic)
    {
        if (weapon == w && !automatic)
            return;
        weapon = w;
        switch_timer = AITuning.WEAPON_SWITCH_MS;
        auto_switched = automatic;
    }
    
    // Keys 1 and 2. Returns false for a dry click (shotgun with no shells) or a gun not owned.
    public boolean select(Weapon w)
    {
        if (!hasWeapon(w))
            return false;
        if (w == Weapon.SHOTGUN && ammo <= 0)
            return false;
        if (weapon != w)
            switchTo(w, false);
        auto_switched = false; // the player chose
        return true;
    }
    
    public void pickUpShotgun()
    {
        has_shotgun = true;
        ammo += AITuning.SHOTGUN_PICKUP_SHELLS;
        switchTo(Weapon.SHOTGUN, false);
    }
    
    // Shells while on the pistol switch back to the shotgun only if the earlier switch was automatic.
    public void pickUpShells()
    {
        ammo += AITuning.AMMO_PICKUP_SHELLS;
        if (has_shotgun && outOfShells())
            switchTo(Weapon.SHOTGUN, false);
    }
    
    public void update(double time_delta, Input input, int[][] walls)
    {
        fire_cooldown = Math.max(0, fire_cooldown - time_delta);
        switch_timer = Math.max(0, switch_timer - time_delta);
        fire_flash = Math.max(0, fire_flash - time_delta);
        since_shot += time_delta;
        hurt_timer = Math.max(0, hurt_timer - time_delta);
        hurt_arrow_timer = Math.max(0, hurt_arrow_timer - time_delta);
        double start_x = x;
        double start_y = y;
        
        double motion_x = 0;
        double motion_y = 0;
        if (input.keyboard[KeyEvent.VK_W])
            motion_x += 0.002 * time_delta;
        if (input.keyboard[KeyEvent.VK_S])
            motion_x -= 0.002 * time_delta;
        if (input.keyboard[KeyEvent.VK_A])
            motion_y += 0.002 * time_delta;
        if (input.keyboard[KeyEvent.VK_D])
            motion_y -= 0.002 * time_delta;
        if (input.keyboard[KeyEvent.VK_LEFT])
            angle += 0.00157 * time_delta;
        if (input.keyboard[KeyEvent.VK_RIGHT])
            angle -= 0.00157 * time_delta;
        
        double move_x = motion_x * Math.cos(angle) - motion_y * Math.sin(angle);
        double move_y = motion_x * Math.sin(angle) + motion_y * Math.cos(angle);
        
        if (Collision.isBlocked(walls, x + move_x, y) == false)
            x = x + move_x;
        if (Collision.isBlocked(walls, x, y + move_y) == false)
            y = y + move_y;
        
        double moved = Math.hypot(x - start_x, y - start_y);
        if (time_delta > 0)
            speed = moved / time_delta;
        bob_phase += moved * 6.0;
    }
}

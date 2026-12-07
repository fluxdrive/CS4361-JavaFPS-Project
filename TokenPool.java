import java.util.ArrayList;

/*
 * Attack tokens: only `capacity` enemies can wind up or shoot at once, so a crowd can't all fire together
 * (same trick DOOM uses). If every token is taken, an enemy that sees the player can steal one from a
 * farther holder that doesn't. The boss doesn't use tokens.
 */
public class TokenPool
{
    private final int capacity;
    private final ArrayList<Enemy> holders = new ArrayList<Enemy>();

    public TokenPool(int capacity)
    {
        this.capacity = capacity;
    }

    public int capacity()
    {
        return capacity;
    }

    public int held()
    {
        return holders.size();
    }

    // Would tryAcquire() succeed right now? Same rules, nothing changes.
    public boolean canAcquire(Enemy e, Player player)
    {
        if (e.holds_token || holders.size() < capacity)
            return true;
        if (e.can_see_player == false)
            return false;
        double my_distance = distanceSq(e, player);
        for (Enemy holder : holders)
            if (!holder.can_see_player && distanceSq(holder, player) > my_distance)
                return true;
        return false;
    }
    
    // Returns true if the enemy holds a token after the call.
    public boolean tryAcquire(Enemy e, Player player)
    {
        if (e.holds_token)
            return true;
        if (holders.size() < capacity) {
            grant(e);
            return true;
        }
        if (e.can_see_player == false)
            return false;
        double my_distance = distanceSq(e, player);
        for (Enemy holder : holders) {
            if (!holder.can_see_player && distanceSq(holder, player) > my_distance) {
                release(holder);
                grant(e);
                return true;
            }
        }
        return false;
    }

    public void release(Enemy e)
    {
        if (holders.remove(e))
            e.holds_token = false;
    }

    public void clear()
    {
        for (Enemy e : holders)
            e.holds_token = false;
        holders.clear();
    }

    private void grant(Enemy e)
    {
        holders.add(e);
        e.holds_token = true;
    }

    private static double distanceSq(Enemy e, Player p)
    {
        double dx = e.x - p.x;
        double dy = e.y - p.y;
        return dx * dx + dy * dy;
    }
}

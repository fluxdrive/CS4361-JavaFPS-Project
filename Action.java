/*
 * A planner action. pre_true/pre_false are the facts it needs, eff_set/eff_clear are the facts it changes.
 * start() runs once, update() runs every tick until DONE or FAILED, stop() cleans up (tokens, paths).
 */
public abstract class Action
{
    public enum Status { RUNNING, DONE, FAILED }

    public final String name;
    public long pre_true, pre_false, eff_set, eff_clear;

    protected Action(String name)
    {
        this.name = name;
    }

    public boolean applicable(long state)
    {
        return (state & pre_true) == pre_true && (state & pre_false) == 0;
    }

    public long apply(long state)
    {
        return (state | eff_set) & ~eff_clear;
    }

    public abstract double cost(Enemy e, AIContext ctx);

    public abstract boolean isValid(Enemy e, AIContext ctx);

    public void start(Enemy e, AIContext ctx)
    {
    }

    public Status update(Enemy e, AIContext ctx, double dt)
    {
        return Status.DONE;
    }

    public void stop(Enemy e, AIContext ctx)
    {
    }

    @Override
    public String toString()
    {
        return name;
    }
}

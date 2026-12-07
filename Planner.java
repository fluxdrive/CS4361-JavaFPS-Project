import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;

/*
 * GOAP planner: A* over world states (bit sets) until all the goal's facts are true.
 * The heuristic is (unmet facts x cheapest action cost), which never overestimates.
 * cost() and isValid() read the real world, so they're computed once per decision and shared by every
 * goal tried (RealWorld). Returns null if nothing is found within the depth/expansion limits.
 */
public class Planner
{
    public static final double CHEAPEST_ACTION_COST = 0.5; // AcquireToken's cost

    // Expansions used by the last plan() call, for tests and the F3 overlay.
    public static int last_expansions = 0;

    private static class Node implements Comparable<Node>
    {
        final long state;
        final double g, f;
        final Node parent;
        final Action action;
        final int depth;

        Node(long state, double g, double f, Node parent, Action action, int depth)
        {
            this.state = state;
            this.g = g;
            this.f = f;
            this.parent = parent;
            this.action = action;
            this.depth = depth;
        }

        public int compareTo(Node o)
        {
            return Double.compare(f, o.f);
        }
    }

    // Each action's isValid() and cost() for one decision, computed on first use.
    public static class RealWorld
    {
        private final Enemy e;
        private final AIContext ctx;
        private final List<Action> actions;
        private final byte[] known;     // 0 not yet checked, 1 valid, 2 invalid
        private final double[] cost;
        public int checks = 0;          // actions actually evaluated, for tests

        public RealWorld(Enemy e, AIContext ctx, List<Action> actions)
        {
            this.e = e;
            this.ctx = ctx;
            this.actions = actions;
            known = new byte[actions.size()];
            cost = new double[actions.size()];
        }

        boolean valid(int i)
        {
            if (known[i] == 0) {
                checks++;
                Action a = actions.get(i);
                boolean ok = a.isValid(e, ctx);
                cost[i] = ok ? a.cost(e, ctx) : 0;
                if (Double.isInfinite(cost[i]) || Double.isNaN(cost[i]))
                    ok = false;   // e.g. no path: infinite cost means "can't do it right now"
                known[i] = (byte)(ok ? 1 : 2);
            }
            return known[i] == 1;
        }

        double cost(int i)
        {
            return cost[i];
        }
    }

    public static List<Action> plan(Enemy e, AIContext ctx, long start, long goal, List<Action> actions)
    {
        return plan(start, goal, actions, new RealWorld(e, ctx, actions));
    }

    public static List<Action> plan(long start, long goal, List<Action> actions, RealWorld world)
    {
        last_expansions = 0;
        if ((start & goal) == goal)
            return new ArrayList<Action>();
        int n = actions.size();

        PriorityQueue<Node> open = new PriorityQueue<Node>();
        HashMap<Long, Double> best_g = new HashMap<Long, Double>();
        open.add(new Node(start, 0, h(start, goal), null, null, 0));
        best_g.put(start, 0.0);

        while (!open.isEmpty() && last_expansions < AITuning.PLANNER_MAX_EXPANSIONS) {
            Node node = open.poll();
            if (node.g > best_g.get(node.state))
                continue;               // a cheaper way here was found after this was queued
            last_expansions++;
            if ((node.state & goal) == goal)
                return unwind(node);
            if (node.depth == AITuning.PLANNER_MAX_DEPTH)
                continue;

            for (int i = 0; i < n; i++) {
                Action a = actions.get(i);
                if (!a.applicable(node.state))
                    continue;
                long next = a.apply(node.state);
                if (next == node.state)
                    continue;           // changes nothing: never useful in a plan
                if (!world.valid(i))
                    continue;
                double g = node.g + world.cost(i);
                Double known = best_g.get(next);
                if (known != null && known <= g)
                    continue;
                best_g.put(next, g);
                open.add(new Node(next, g, g + h(next, goal), node, a, node.depth + 1));
            }
        }
        return null;
    }

    // Unmet goal facts, each needing at least one action of at least the cheapest cost.
    static double h(long state, long goal)
    {
        return Long.bitCount(goal & ~state) * CHEAPEST_ACTION_COST;
    }

    private static List<Action> unwind(Node node)
    {
        ArrayList<Action> plan = new ArrayList<Action>();
        for (Node n = node; n.action != null; n = n.parent)
            plan.add(n.action);
        Collections.reverse(plan);
        return plan;
    }

    /*
     * Picks the goal: scores them all, adds hysteresis to the current one, and keeps the best goal the
     * planner can actually solve. So if KillPlayer has no plan (no free token), Pressure flanks instead.
     */
    public static class Decision
    {
        public final Goal goal;
        public final List<Action> plan;
        public final double score;

        Decision(Goal goal, List<Action> plan, double score)
        {
            this.goal = goal;
            this.plan = plan;
            this.score = score;
        }

        @Override
        public String toString()
        {
            return goal + " " + plan + String.format(" (%.2f)", score);
        }
    }

    public static Decision decide(Enemy e, AIContext ctx, long state, List<Action> actions, Goal current)
    {
        Goal[] goals = Goal.values();
        final double[] score = new double[goals.length];
        Integer[] order = new Integer[goals.length];
        for (int i = 0; i < goals.length; i++) {
            score[i] = goals[i].utility(e, state, ctx);
            if (goals[i] == current && score[i] > 0)
                score[i] += AITuning.GOAL_HYSTERESIS;
            order[i] = i;
        }
        // Best first; ties keep the declaration order in Goal.
        Arrays.sort(order, (a, b) -> Double.compare(score[b], score[a]));

        Planner.RealWorld world = new Planner.RealWorld(e, ctx, actions); // shared by every goal tried
        for (int i : order) {
            if (score[i] <= 0)
                break;
            List<Action> plan = Planner.plan(state, goals[i].desired, actions, world);
            if (plan != null)
                return new Decision(goals[i], plan, score[i]);
        }
        return new Decision(Goal.IDLE, new ArrayList<Action>(), AITuning.IDLE_UTILITY);
    }
}

/*
 * AI timing numbers for the F3 overlay, reset every second.
 */
public class AIStats
{
    // Shown values
    public double frame_ms;        // AI time last frame
    public double worst_frame_ms;  // worst AI frame in the last second
    public int replans_per_second;
    public double longest_plan_ms;   // longest single replan (goal choice + planning) in the last second
    public int searches_per_frame;   // A* searches last frame
    public double average_frame_ms;  // average AI time over the last second

    // Running totals for this second
    private double second_start = 0;
    private double worst_this_second, longest_this_second, total_this_second;
    private int replans_this_second, frames_this_second;
    private int searches_at_frame_start;

    public void planned(long nanos)
    {
        replans_this_second++;
        longest_this_second = Math.max(longest_this_second, nanos / 1e6);
    }

    // Call frameStart before beginFrame() and frameEnd after the last enemy update.
    public void frameStart(AIContext ctx)
    {
        searches_at_frame_start = ctx.nav.searches;
    }

    public void frameEnd(AIContext ctx, long nanos)
    {
        frame_ms = nanos / 1e6;
        searches_per_frame = ctx.nav.searches - searches_at_frame_start;
        worst_this_second = Math.max(worst_this_second, frame_ms);
        total_this_second += frame_ms;
        frames_this_second++;
        if (ctx.time - second_start >= 1000) {
            worst_frame_ms = worst_this_second;
            longest_plan_ms = longest_this_second;
            replans_per_second = replans_this_second;
            average_frame_ms = total_this_second / frames_this_second;
            second_start = ctx.time;
            worst_this_second = longest_this_second = total_this_second = 0;
            replans_this_second = frames_this_second = 0;
        }
    }
}

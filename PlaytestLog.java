import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;

/*
 * Writes a CSV per play session to playtest_logs/ (read it with tools/analyze_playtest.py).
 * Columns: session_ms, level, level_ms, event, x, y, detail
 * detail is key=value pairs split by ';' so nothing needs quoting.
 * Events: level_start, sample (every 500 ms), player_shot, dry_click, enemy_alerted, goal, enemy_shot,
 * enemy_killed, boss_phase, summon, pickup, player_died, level_won, door_unlocked.
 * Only Display.start opens a log, so tests never write one. PLAYTEST_LOG = false turns it off.
 */
public class PlaytestLog
{
    private static PrintWriter out;
    private static long start_nanos;
    private static int level;
    public static File file;

    public static void open()
    {
        open(new File("playtest_logs"));
    }

    public static synchronized void open(File dir)
    {
        if (out != null || !AITuning.PLAYTEST_LOG)
            return;
        try {
            dir.mkdirs();
            file = new File(dir, "session-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".csv");
            out = new PrintWriter(new FileWriter(file));
            out.println("session_ms,level,level_ms,event,x,y,detail");
            start_nanos = System.nanoTime();
            Runtime.getRuntime().addShutdownHook(new Thread(PlaytestLog::close));
            System.out.println("Playtest log: " + file.getPath());
        } catch (java.io.IOException e) {
            System.out.println("Couldn't open the playtest log: " + e.getMessage());
            out = null;
        }
    }

    public static boolean isOpen()
    {
        return out != null;
    }

    public static synchronized void close()
    {
        if (out != null) {
            out.flush();
            out.close();
            out = null;
        }
    }

    public static void level(int number)
    {
        level = number;
    }

    // One row. Does nothing (and costs nothing) when no log is open.
    public static void event(AIContext ctx, String event, double x, double y, String detail)
    {
        if (out == null)
            return;
        write(ctx == null ? 0 : ctx.time, event, x, y, detail);
    }

    private static synchronized void write(double level_ms, String event, double x, double y, String detail)
    {
        if (out == null)
            return;
        out.printf(java.util.Locale.ROOT, "%d,%d,%.0f,%s,%.2f,%.2f,%s%n",
            (System.nanoTime() - start_nanos) / 1_000_000, level, level_ms, event, x, y, detail == null ? "" : detail.replace(',', ' '));
        if (event.equals("sample") || event.equals("player_died") || event.equals("level_won"))
            out.flush();
    }

    public static String who(Enemy e)
    {
        return e.type + "#" + e.id;
    }
}

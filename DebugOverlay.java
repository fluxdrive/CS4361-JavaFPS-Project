import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;

/*
 * Debug overlays.
 * F3: labels over visible enemies (health, morale, token, role, goal, plan) plus an AI timing panel.
 * F4: minimap that cycles through danger, cover, flank and the last sound flood for the nearest squad.
 */
public class DebugOverlay
{
    public enum Heat { OFF, DANGER, COVER, FLANK, SOUND }

    public boolean show_text = false;
    public Heat heat = Heat.OFF;

    private static final Font FONT = new Font("Monospaced", Font.BOLD, 13);
    private static final int TOP = 72;  // below the HUD bar
    private static final int TILE = 8;  // minimap pixels per tile

    public void toggleText()
    {
        show_text = !show_text;
    }

    public void cycleHeat()
    {
        heat = Heat.values()[(heat.ordinal() + 1) % Heat.values().length];
    }

    public void draw(BufferedImage screen, AIContext ctx, Player player, List<Enemy> enemies)
    {
        if (ctx == null || (!show_text && heat == Heat.OFF))
            return;
        Graphics2D g = screen.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(FONT);
        if (show_text) {
            drawLabels(g, screen.getWidth(), screen.getHeight(), ctx, player, enemies);
            drawPanel(g, ctx, enemies);
        }
        if (heat != Heat.OFF)
            drawHeat(g, screen.getWidth(), screen.getHeight(), ctx, player, enemies);
        g.dispose();
    }

    private void drawPanel(Graphics2D g, AIContext ctx, List<Enemy> enemies)
    {
        AIStats st = ctx.stats;
        int alive = 0;
        for (Enemy e : enemies)
            if (e.dead == false)
                alive++;
        String[] lines = {
            String.format("AI %.2f ms  avg %.2f  worst(1s) %.2f", st.frame_ms, st.average_frame_ms, st.worst_frame_ms),
            String.format("replans/s %d  longest plan %.2f ms", st.replans_per_second, st.longest_plan_ms),
            String.format("A*/frame %d  tokens %d/%d  alive %d", st.searches_per_frame, ctx.tokens.held(), ctx.tokens.capacity(), alive),
            "F3 labels  F4 heat: " + heat
        };
        box(g, 8, TOP, lines, new Color(170, 255, 170));
    }

    private void drawLabels(Graphics2D g, int width, int height, AIContext ctx, Player player, List<Enemy> enemies)
    {
        double half_w = width / 2.0, half_h = height / 2.0;
        double cos = Math.cos(-player.angle), sin = Math.sin(-player.angle);
        java.util.ArrayList<java.awt.Rectangle> drawn = new java.util.ArrayList<java.awt.Rectangle>();
        for (Enemy e : enemies) {
            if (e.dead)
                continue;
            double dx = e.x - player.x, dy = e.y - player.y;
            double vx = dx * cos - dy * sin;  // depth
            double vy = dx * sin + dy * cos;  // sideways, positive = left
            if (vx < 0.3 || Math.abs(vy) > vx || !LineOfSight.clear(ctx.map, player.x, player.y, e.x, e.y))
                continue;
            // Same projection as Renderer.drawSprite.
            int sx = (int)(half_w + (-vy / vx) * half_w);
            int top = (int)(half_h - (0.5 / vx) * half_w);

            StringBuilder head = new StringBuilder();
            head.append(e.type).append('#').append(e.id).append(' ').append(e.health).append('/').append(e.max_health);
            if (e.type == Archetype.BOSS)
                head.append(" P").append(e.phase());
            else
                head.append(String.format(" m%.2f", e.morale));
            if (e.holds_token)
                head.append(" TOK");
            if (e.role != Squad.Role.NONE)
                head.append(e.role == Squad.Role.SUPPRESSOR ? " SUP" : " FLK");
            if (e.broken)
                head.append(" BROKEN");
            if (e.grudge != null)
                head.append(" GRUDGE#").append(e.grudge.id);

            StringBuilder plan = new StringBuilder(e.goal.toString()).append(':');
            if (e.plan.isEmpty())
                plan.append(" (Idle)");
            for (int i = 0; i < e.plan.size(); i++) {
                plan.append(i == 0 ? " " : ">");
                String name = e.plan.get(i).name;
                plan.append(i == e.plan_index ? "[" + name + "]" : name);
            }
            String[] lines = { head.toString(), plan.toString() };
            FontMetrics m = g.getFontMetrics();
            int w = Math.max(m.stringWidth(lines[0]), m.stringWidth(lines[1])) + 8;
            int h = lines.length * m.getHeight() + 4;
            int x = Math.max(0, Math.min(width - w, sx - w / 2));
            int y = Math.max(TOP, Math.min(height - h, top - h - 4));
            // Stacked enemies: move the label up until it clears the ones already drawn.
            java.awt.Rectangle r = new java.awt.Rectangle(x, y, w, h);
            for (int tries = 0; tries < 8; tries++) {
                boolean clear = true;
                for (java.awt.Rectangle other : drawn)
                    if (other.intersects(r)) {
                        r.y = other.y - h - 2;
                        clear = false;
                    }
                if (clear)
                    break;
            }
            drawn.add(r);
            box(g, r.x, r.y, lines, colorFor(e.type));
        }
    }

    private void drawHeat(Graphics2D g, int width, int height, AIContext ctx, Player player, List<Enemy> enemies)
    {
        int[][] map = ctx.map;
        int rows = map.length, cols = map[0].length;
        // Bottom right, clear of the HUD bar, the timing panel and the boss health bar.
        int left = width - cols * TILE - 8;
        int top = height - rows * TILE - 28;

        // The squad of the nearest living enemy: its influence maps and its last known player position.
        Squad squad = null;
        double best = Double.POSITIVE_INFINITY;
        for (Enemy e : enemies) {
            if (e.dead || e.squad == null)
                continue;
            double d = Math.hypot(e.x - player.x, e.y - player.y);
            if (d < best) {
                best = d;
                squad = e.squad;
            }
        }
        InfluenceMap im = null;
        if (heat != Heat.SOUND)
        {
            if (squad != null) {
                im = squad.influence(ctx);
            } else {
                ctx.influence.refresh(ctx, ctx.knownPlayerX(), ctx.knownPlayerY());
                im = ctx.influence;
            }
        }

        g.setColor(new Color(0, 0, 0, 200));
        g.fillRect(left - 4, top - 4, cols * TILE + 8, rows * TILE + 24);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < map[y].length; x++) {
                Color c;
                if (map[y][x] == 6)
                    c = new Color(120, 80, 40);
                else if (map[y][x] != 0)
                    c = new Color(70, 70, 80);
                else
                    c = heatColor(ctx, im, x, y);
                g.setColor(c);
                g.fillRect(left + x * TILE, top + y * TILE, TILE, TILE);
            }
        }

        // The squad's last known player position (yellow X).
        if (squad != null && squad.hasSighting() && heat != Heat.SOUND) {
            int kx = left + (int)(squad.last_known_x * TILE), ky = top + (int)(squad.last_known_y * TILE);
            g.setColor(Color.YELLOW);
            g.drawLine(kx - 3, ky - 3, kx + 3, ky + 3);
            g.drawLine(kx - 3, ky + 3, kx + 3, ky - 3);
        }
        for (Enemy e : enemies) {
            if (e.dead)
                continue;
            int r = e.type == Archetype.BOSS ? 4 : 3;
            g.setColor(colorFor(e.type));
            g.fillOval(left + (int)(e.x * TILE) - r, top + (int)(e.y * TILE) - r, 2 * r, 2 * r);
        }
        int px = left + (int)(player.x * TILE), py = top + (int)(player.y * TILE);
        g.setColor(Color.WHITE);
        g.fillOval(px - 3, py - 3, 6, 6);
        g.setStroke(new BasicStroke(2));
        g.drawLine(px, py, px + (int)(Math.cos(player.angle) * 10), py + (int)(Math.sin(player.angle) * 10));

        String title = heat == Heat.SOUND
            ? String.format("SOUND flood (loudness %d)", ctx.sound.last_loudness)
            : heat + (squad != null ? " (squad " + squad.id + ")" : "");
        g.setColor(Color.WHITE);
        g.drawString(title, left, top + rows * TILE + 14);
    }

    private Color heatColor(AIContext ctx, InfluenceMap im, int x, int y)
    {
        double v;
        int r, gr, b;
        switch (heat) {
            case DANGER: v = value(im.danger, x, y); r = 255; gr = 40;  b = 40;  break;
            case COVER:  v = value(im.cover, x, y);  r = 40;  gr = 255; b = 80;  break;
            case FLANK:  v = value(im.flank, x, y);  r = 80;  gr = 140; b = 255; break;
            default: {
                int steps = ctx.sound.reached(x, y);
                int loud = Math.max(1, ctx.sound.last_loudness);
                v = steps < 0 ? 0 : 1.0 - steps / (double)(loud + 1);
                r = 40; gr = 230; b = 255;
            }
        }
        v = Math.max(0, Math.min(1, v));
        int base = 18;
        return new Color(base + (int)((r - base) * v), base + (int)((gr - base) * v), base + (int)((b - base) * v));
    }

    private static double value(float[][] grid, int x, int y)
    {
        if (grid == null || y >= grid.length || x >= grid[y].length)
            return 0;
        return grid[y][x];
    }

    private static Color colorFor(Archetype t)
    {
        switch (t) {
            case SKIRMISHER: return new Color(130, 160, 255);
            case AMBUSHER:   return new Color(120, 255, 140);
            case BOSS:       return new Color(255, 80, 80);
            default:         return new Color(255, 190, 90);
        }
    }

    private static void box(Graphics2D g, int x, int y, String[] lines, Color text)
    {
        FontMetrics m = g.getFontMetrics();
        int w = 0;
        for (String l : lines)
            w = Math.max(w, m.stringWidth(l));
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(x, y, w + 8, lines.length * m.getHeight() + 4);
        g.setColor(text);
        for (int i = 0; i < lines.length; i++)
            g.drawString(lines[i], x + 4, y + 2 + m.getAscent() + i * m.getHeight());
    }
}

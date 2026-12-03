import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

public class Hud
{
    private double scale = 0;
    private Font font = new Font("Monospaced", Font.BOLD, 12);

    private String[] heart = {
        ".XX...XX.",
        "XXXX.XXXX",
        "XXXXXXXXX",
        "XXXXXXXXX",
        ".XXXXXXX.",
        "..XXXXX..",
        "...XXX...",
        "....X...."
    };

    private boolean[][] seen;
    private long shot_time = -10000;
    private long hurt_time = -10000;
    private int last_health = -1;

    private int s(int n)
    {
        return (int)(n * scale);
    }

    private void setScale(int width)
    {
        if (scale == width / 320.0)
            return;
        scale = width / 320.0;
        font = new Font("Monospaced", Font.BOLD, s(12));
    }

    public void draw(BufferedImage screen, Player player)
    {
        int width = screen.getWidth();
        setScale(width);

        Graphics2D g = screen.createGraphics();
        g.setFont(font);

        int bar_top = 0;

        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, bar_top, width, s(22));

        drawHearts(g, player, s(6), bar_top + s(7));

        g.setColor(Color.WHITE);
        g.drawString("AMMO " + player.ammo, s(180), bar_top + s(15));
        g.drawString("KEYS " + player.keys, s(255), bar_top + s(15));

        g.dispose();
    }

    public void shoot()
    {
        shot_time = System.currentTimeMillis();
    }

    // Gun, crosshair and the red flash when health goes down.
    public void drawEffects(BufferedImage screen, Player player)
    {
        int width = screen.getWidth();
        int height = screen.getHeight();
        setScale(width);
        long now = System.currentTimeMillis();

        if (last_health >= 0 && player.health < last_health)
            hurt_time = now;
        last_health = player.health;

        Graphics2D g = screen.createGraphics();

        if (player.has_gun) {
            drawGun(g, width, height, now);
            drawCrosshair(g, width, height);
        }

        long since_hurt = now - hurt_time;
        if (since_hurt < 400) {
            int alpha = (int)(90 * (400 - since_hurt) / 400);
            g.setColor(new Color(255, 0, 0, alpha));
            g.fillRect(0, 0, width, height);
        }

        g.dispose();
    }

    private void drawGun(Graphics2D g, int width, int height, long now)
    {
        long since_shot = now - shot_time;
        int recoil = 0;
        if (since_shot < 100)
            recoil = s(8);

        int cx = width / 2 + s(40);
        int bottom = height + recoil;

        drawBox(g, cx - s(8), bottom - s(34), s(16), s(40), new Color(120, 75, 35));
        drawBox(g, cx - s(11), bottom - s(66), s(22), s(36), new Color(70, 75, 85));
        drawBox(g, cx - s(6), bottom - s(82), s(12), s(18), new Color(110, 115, 125));
        drawBox(g, cx - s(1), bottom - s(86), s(2), s(5), new Color(200, 200, 200));

        if (since_shot < 80) {
            int y = bottom - s(86);
            g.setColor(new Color(255, 160, 40, 220));
            g.fillOval(cx - s(14), y - s(14), s(28), s(28));
            g.setColor(new Color(255, 240, 120, 255));
            g.fillOval(cx - s(8), y - s(8), s(16), s(16));
        }
    }

    private void drawBox(Graphics2D g, int x, int y, int w, int h, Color color)
    {
        g.setColor(Color.BLACK);
        g.fillRect(x - s(1), y - s(1), w + s(2), h + s(2));
        g.setColor(color);
        g.fillRect(x, y, w, h);
    }

    private void drawCrosshair(Graphics2D g, int width, int height)
    {
        int cx = width / 2;
        int cy = height / 2;
        int gap = s(2);
        int length = s(5);
        int thick = Math.max(2, s(1));

        g.setColor(Color.BLACK);
        g.fillRect(cx - length - gap - 1, cy - thick / 2 - 1, length + 2, thick + 2);
        g.fillRect(cx + gap - 1, cy - thick / 2 - 1, length + 2, thick + 2);
        g.fillRect(cx - thick / 2 - 1, cy - length - gap - 1, thick + 2, length + 2);
        g.fillRect(cx - thick / 2 - 1, cy + gap - 1, thick + 2, length + 2);

        g.setColor(Color.WHITE);
        g.fillRect(cx - length - gap, cy - thick / 2, length, thick);
        g.fillRect(cx + gap, cy - thick / 2, length, thick);
        g.fillRect(cx - thick / 2, cy - length - gap, thick, length);
        g.fillRect(cx - thick / 2, cy + gap, thick, length);
    }

    public void forgetMap()
    {
        seen = null;
    }

    // Marks the tiles around the player as discovered, but only the ones with a clear line of sight.
    public void explore(int[][] map, Player player)
    {
        if (seen == null)
            seen = new boolean[map.length][map[0].length];

        int range = 5;
        for (int row = (int) player.y - range; row <= (int) player.y + range; row++) {
            for (int col = (int) player.x - range; col <= (int) player.x + range; col++) {
                if (row < 0 || col < 0 || row >= map.length || col >= map[0].length)
                    continue;

                double dx = col + 0.5 - player.x;
                double dy = row + 0.5 - player.y;
                if (dx * dx + dy * dy > range * range)
                    continue;

                if (canSee(map, player.x, player.y, col + 0.5, row + 0.5))
                    seen[row][col] = true;
            }
        }
    }

    private boolean canSee(int[][] map, double x0, double y0, double x1, double y1)
    {
        double dx = x1 - x0;
        double dy = y1 - y0;
        int steps = (int)(Math.sqrt(dx * dx + dy * dy) / 0.2);

        for (int i = 1; i < steps; i++) {
            double x = x0 + dx * i / steps;
            double y = y0 + dy * i / steps;
            if ((int) x == (int) x1 && (int) y == (int) y1)
                return true;
            if (map[(int) y][(int) x] != 0)
                return false;
        }
        return true;
    }

    // Small map in the bottom right corner. Only discovered tiles show up.
    // The level arrays are upside down, so row 0 is drawn at the bottom.
    public void drawMinimap(BufferedImage screen, int[][] map, Player player, double exit_x, double exit_y)
    {
        int width = screen.getWidth();
        int height = screen.getHeight();
        setScale(width);

        int cell = s(2);
        int rows = map.length;
        int cols = map[0].length;
        int left = width - cols * cell - s(6);
        int top = height - rows * cell - s(6);

        Graphics2D g = screen.createGraphics();

        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(left - s(2), top - s(2), cols * cell + s(4), rows * cell + s(4));
        g.setClip(left, top, cols * cell, rows * cell);

        if (seen != null) {
            for (int row = 0; row < rows; row++) {
                for (int col = 0; col < cols; col++) {
                    if (seen[row][col] == false)
                        continue;

                    if (map[row][col] == 0)
                        g.setColor(new Color(60, 70, 95));
                    else if (map[row][col] == 6)
                        g.setColor(Color.ORANGE);
                    else
                        g.setColor(new Color(170, 170, 170));
                    g.fillRect(left + col * cell, top + (rows - 1 - row) * cell, cell, cell);
                }
            }

            if (seen[(int) exit_y][(int) exit_x]) {
                g.setColor(Color.GREEN);
                g.fillRect(left + (int)(exit_x * cell) - cell, top + (int)((rows - exit_y) * cell) - cell, cell * 2, cell * 2);
            }
        }

        int px = left + (int)(player.x * cell);
        int py = top + (int)((rows - player.y) * cell);

        drawComet(g, px, py, player.angle, cell);

        g.dispose();
    }

    // The player is a little comet. The trail points the way you are looking and fades out in front of you.
    private void drawComet(Graphics2D g, int px, int py, double angle, int cell)
    {
        int tail_length = cell * 6;
        int half_width = cell;
        double side = Math.PI / 2;

        int[] xs = new int[3];
        int[] ys = new int[3];
        xs[0] = px + (int)(Math.cos(angle + side) * half_width);
        ys[0] = py - (int)(Math.sin(angle + side) * half_width);
        xs[1] = px + (int)(Math.cos(angle - side) * half_width);
        ys[1] = py - (int)(Math.sin(angle - side) * half_width);
        xs[2] = px + (int)(Math.cos(angle) * tail_length);
        ys[2] = py - (int)(Math.sin(angle) * tail_length);

        g.setPaint(new GradientPaint(px, py, new Color(255, 140, 0, 230), xs[2], ys[2], new Color(255, 140, 0, 0)));
        g.fillPolygon(xs, ys, 3);

        double pulse = (Math.sin(System.currentTimeMillis() / 200.0) + 1) / 2;
        int ring = cell + (int)(pulse * cell);
        g.setColor(new Color(255, 160, 40, 120));
        g.drawOval(px - ring, py - ring, ring * 2, ring * 2);

        g.setColor(Color.WHITE);
        g.fillOval(px - cell, py - cell, cell * 2, cell * 2);
        g.setColor(new Color(255, 120, 0));
        g.fillOval(px - cell * 3 / 5, py - cell * 3 / 5, cell * 6 / 5, cell * 6 / 5);
    }

    private void drawHearts(Graphics2D g, Player player, int start_x, int start_y)
    {
        int hearts = player.max_health / 10;
        for (int i = 0; i < hearts; i++) {
            int heart_health = player.health - i * 10;
            int fill = 0;
            if (heart_health >= 10)
                fill = 2;
            else if (heart_health > 0)
                fill = 1;
            drawHeart(g, start_x + i * s(10), start_y, fill);
        }
    }

    private void drawHeart(Graphics2D g, int x, int y, int fill)
    {
        int pixel = s(1);

        for (int row = 0; row < heart.length; row++) {
            for (int col = 0; col < heart[row].length(); col++) {
                if (heart[row].charAt(col) != 'X')
                    continue;

                boolean whole_heart = fill == 2;
                boolean left_half = fill == 1 && col < 5;
                if (whole_heart || left_half)
                    g.setColor(Color.RED);
                else
                    g.setColor(Color.DARK_GRAY);
                g.fillRect(x + col * pixel, y + row * pixel, pixel, pixel);
            }
        }
    }

    public void drawPause(BufferedImage screen, int choice)
    {
        int width = screen.getWidth();
        int height = screen.getHeight();
        setScale(width);

        Graphics2D g = screen.createGraphics();
        g.setFont(font);

        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, 0, width, height);

        g.setColor(Color.WHITE);
        drawCentered(g, "GAME PAUSED", width, height / 2 - s(25));

        String[] options = {"RESUME", "MAIN MENU"};
        for (int i = 0; i < options.length; i++) {
            String text = options[i];
            if (i == choice) {
                g.setColor(Color.YELLOW);
                text = "> " + text + " <";
            } else {
                g.setColor(Color.WHITE);
            }
            drawCentered(g, text, width, height / 2 + i * s(16));
        }

        g.setColor(Color.LIGHT_GRAY);
        drawCentered(g, "ENTER: select   ESC: resume", width, height / 2 + s(60));

        g.dispose();
    }

    public void drawMessage(BufferedImage screen, String text)
    {
        int width = screen.getWidth();
        setScale(width);

        Graphics2D g = screen.createGraphics();
        g.setFont(font);

        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, s(28), width, s(18));

        g.setColor(Color.WHITE);
        drawCentered(g, text, width, s(41));

        g.dispose();
    }

    public void drawEnd(BufferedImage screen, String title, String hint)
    {
        int width = screen.getWidth();
        int height = screen.getHeight();
        setScale(width);

        Graphics2D g = screen.createGraphics();
        g.setFont(font);

        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, width, height);

        g.setColor(Color.WHITE);
        drawCentered(g, title, width, height / 2 - s(10));
        drawCentered(g, hint, width, height / 2 + s(12));

        g.dispose();
    }

    private void drawCentered(Graphics2D g, String text, int width, int y)
    {
        FontMetrics metrics = g.getFontMetrics();
        int x = (width - metrics.stringWidth(text)) / 2;
        g.drawString(text, x, y);
    }
}

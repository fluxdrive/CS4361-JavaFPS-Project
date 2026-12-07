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
        String gun;
        if (!player.armed())
            gun = "NO GUN";
        else if (player.weapon.uses_ammo)
            gun = player.weapon.name + " " + player.ammo;
        else
            gun = player.weapon.name + " \u221E";
        g.drawString(gun, s(160), bar_top + s(15));
        g.drawString("KEYS " + player.keys, s(255), bar_top + s(15));

        g.dispose();
    }

    // First-person gun, crosshair, damage flash and the arrow toward the last shooter.
    // Call before draw() so the top bar stays on top.
    public void drawEffects(BufferedImage screen, Player player)
    {
        int width = screen.getWidth();
        int height = screen.getHeight();
        setScale(width);
        Graphics2D g = screen.createGraphics();
        
        if (player.armed())
            drawGun(g, player, width, height);
        
        drawCrosshair(g, width, height); // the hit test uses the center column
        
        // Damage flash
        if (player.hurt_timer > 0) {
            int alpha = (int)(110 * player.hurt_timer / AITuning.PLAYER_HURT_FLASH_MS);
            g.setColor(new Color(255, 0, 0, Math.max(0, Math.min(255, alpha))));
            g.fillRect(0, 0, width, height);
        }
        
        // Arrow around the crosshair pointing toward the shooter (up = in front, left = to the left)
        if (player.hurt_arrow_timer > 0) {
            int cx = width / 2;
            int cy = height / 2;
            double relative = Math.atan2(player.hurt_from_y - player.y, player.hurt_from_x - player.x) - player.angle;
            double ux = -Math.sin(relative);
            double uy = -Math.cos(relative);
            double r = s(26);
            double tip_x = cx + ux * (r + s(7));
            double tip_y = cy + uy * (r + s(7));
            double base_x = cx + ux * r;
            double base_y = cy + uy * r;
            double px = -uy * s(5);
            double py = ux * s(5);
            int alpha = (int)(230 * Math.min(1.0, player.hurt_arrow_timer / 300.0));
            g.setColor(new Color(255, 40, 40, alpha));
            g.fillPolygon(new int[] { (int)tip_x, (int)(base_x + px), (int)(base_x - px) },
                          new int[] { (int)tip_y, (int)(base_y + py), (int)(base_y - py) }, 3);
        }
        
        g.dispose();
    }
    
    // The gun in hand: DOOM's pistol and shotgun frames (WeaponSprites), or rectangle placeholders if the
    // image files are missing. A weapon switch lowers the gun out of view and raises the new one.
    private void drawGun(Graphics2D g, Player player, int width, int height)
    {
        int bob_x = (int)(Math.sin(player.bob_phase) * s(4));
        int bob_y = (int)(Math.abs(Math.cos(player.bob_phase)) * s(3));
        if (WeaponSprites.load()) {
            double switching = player.switch_timer / AITuning.WEAPON_SWITCH_MS; // 1 -> 0
            int lower = (int)(Math.sin(switching * Math.PI) * height * 0.6);
            WeaponSprites.draw(g, player, width, height, bob_x, bob_y + lower);
            return;
        }
        drawPlaceholderGun(g, player, width, height, bob_x, bob_y);
    }

    private void drawPlaceholderGun(Graphics2D g, Player player, int width, int height, int bob_x, int bob_y)
    {
        int kick = player.fire_flash > 0 ? s(6) : 0;
        double switching = player.switch_timer / AITuning.WEAPON_SWITCH_MS; // 1 -> 0
        int lower = (int)(Math.sin(switching * Math.PI) * s(90));
        int x = width / 2 + bob_x;
        int bottom = height + bob_y + kick + lower;
        boolean firing = player.fire_flash > 0;
        boolean shotgun = player.weapon == Weapon.SHOTGUN;
        
        int muzzle_y = shotgun ? s(108) : s(118);
        if (firing) {
            int size = shotgun ? s(40) : s(28);
            g.setColor(new Color(255, 220, 90));
            g.fillOval(x - size / 2, bottom - muzzle_y, size, size - s(2));
            g.setColor(new Color(255, 255, 220));
            g.fillOval(x - size / 4, bottom - muzzle_y + s(8), size / 2, size / 2 - s(2));
        }
        
        Color body = firing ? new Color(120, 120, 130) : new Color(70, 70, 78);
        Color edge = firing ? new Color(170, 170, 180) : new Color(110, 110, 120);
        if (shotgun) {
            Color wood = firing ? new Color(150, 95, 55) : new Color(110, 70, 40);
            g.setColor(body);
            g.fillRect(x - s(13), bottom - s(88), s(12), s(70));  // left barrel
            g.fillRect(x + s(1), bottom - s(88), s(12), s(70));   // right barrel
            g.setColor(edge);
            g.fillRect(x - s(13), bottom - s(88), s(26), s(4));
            g.setColor(new Color(20, 20, 24));
            g.fillOval(x - s(10), bottom - s(87), s(6), s(4));    // muzzles
            g.fillOval(x + s(4), bottom - s(87), s(6), s(4));
            g.setColor(wood);
            g.fillRect(x - s(20), bottom - s(30), s(40), s(30));  // forestock
        } else {
            g.setColor(body);
            g.fillRect(x - s(9), bottom - s(96), s(18), s(56));   // slide and barrel
            g.fillRect(x - s(16), bottom - s(44), s(32), s(44));  // grip
            g.setColor(edge);
            g.fillRect(x - s(9), bottom - s(96), s(18), s(4));    // top edge
            g.fillRect(x - s(2), bottom - s(100), s(4), s(4));    // front sight
        }
        g.setColor(new Color(150, 105, 80));
        g.fillRect(x - s(18), bottom - s(26), s(36), s(26));      // hand
    }
    
    // Boss health bar, drawn while the boss is engaged.
    public void drawBossBar(BufferedImage screen, int health, int max_health)
    {
        int width = screen.getWidth();
        setScale(width);
        Graphics2D g = screen.createGraphics();
        g.setFont(font);
        int bar_width = s(180);
        int x = (width - bar_width) / 2;
        int y = s(52);
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(x - s(2), y - s(2), bar_width + s(4), s(10));
        g.setColor(new Color(90, 0, 0));
        g.fillRect(x, y, bar_width, s(6));
        g.setColor(new Color(220, 30, 30));
        g.fillRect(x, y, (int)(bar_width * Math.max(0, health) / (double)max_health), s(6));
        g.dispose();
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

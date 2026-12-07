import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/*
 * Pistol and shotgun sprites from DOOM (id Software, 1993), from a sprite sheet ripped by Dolphman.
 * The sheet asks that id Software be credited wherever the sprites are used.
 * Drawn 3x wide and 3.6x tall to keep DOOM's tall pixels, with the muzzle at the screen center.
 * The fire animation is timed off Player.since_shot.
 */
public class WeaponSprites
{
    private static final double SCALE_X = 3.0, SCALE_Y = 3.6;   // at 960 wide; scaled with the frame width

    // One frame: an image and the x (in sprite pixels) that goes at the screen center.
    private static class Frame
    {
        final BufferedImage image;
        final double center_x;

        Frame(String file, double center_x) throws Exception
        {
            image = ImageIO.read(new File(file));
            this.center_x = center_x;
        }
    }

    // A step of an animation: from this many ms after the shot, show this frame (and flash, if any).
    private static class Step
    {
        final double from_ms;
        final Frame gun, flash;

        Step(double from_ms, Frame gun, Frame flash)
        {
            this.from_ms = from_ms;
            this.gun = gun;
            this.flash = flash;
        }
    }

    private static Frame pistol_idle, shotgun_idle;
    private static Step[] pistol_fire, shotgun_fire;
    private static boolean tried = false, loaded = false;

    // How far the flash's bottom edge overlaps the muzzle, in sprite pixels.
    private static final double PISTOL_FLASH_OVERLAP = 6, SHOTGUN_FLASH_OVERLAP = 14;

    // Loads the frames once. False if any file is missing (Hud then draws its placeholder guns).
    public static boolean load()
    {
        if (tried)
            return loaded;
        tried = true;
        try {
            pistol_idle = new Frame("pistol_a.png", 33.5);
            Frame pb = new Frame("pistol_b.png", 55.5);
            Frame pc = new Frame("pistol_c.png", 40);
            Frame pd = new Frame("pistol_d.png", 34.5);
            Frame pe = new Frame("pistol_e.png", 51);
            Frame p_flash = new Frame("pistol_flash.png", 20.5);
            pistol_fire = new Step[] {
                new Step(0, pe, p_flash),
                new Step(90, pb, null),
                new Step(170, pc, null),
                new Step(250, pd, null),
                new Step(330, pistol_idle, null)
            };

            shotgun_idle = new Frame("shotgun_a.png", 41.5);
            Frame sb = new Frame("shotgun_b.png", 59.5);
            Frame sc = new Frame("shotgun_c.png", 20.5);
            Frame sd = new Frame("shotgun_d.png", 12.5);
            Frame s_flash1 = new Frame("shotgun_flash1.png", 22);
            Frame s_flash2 = new Frame("shotgun_flash2.png", 27);
            shotgun_fire = new Step[] {
                new Step(0, shotgun_idle, s_flash1),
                new Step(70, shotgun_idle, s_flash2),
                new Step(140, shotgun_idle, null),
                new Step(220, sb, null),
                new Step(320, sc, null),
                new Step(420, sd, null),
                new Step(520, sc, null),
                new Step(620, sb, null),
                new Step(720, shotgun_idle, null)
            };
            loaded = true;
        } catch (Exception e) {
            System.out.println("Couldn't load the weapon sprites: " + e);
            loaded = false;
        }
        return loaded;
    }

    // Draws the gun in hand. offset_x/offset_y are the walking bob and the switch lowering, in screen pixels.
    public static void draw(Graphics2D g, Player player, int width, int height, int offset_x, int offset_y)
    {
        boolean shotgun = player.weapon == Weapon.SHOTGUN;
        Step step = current(shotgun ? shotgun_fire : pistol_fire, player.since_shot);
        Frame gun = step != null ? step.gun : (shotgun ? shotgun_idle : pistol_idle);
        Frame flash = step != null ? step.flash : null;

        double sx = SCALE_X * width / 960.0, sy = SCALE_Y * height / 720.0;
        int center_x = width / 2 + offset_x;
        int bottom = height + offset_y;

        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int gw = (int)Math.round(gun.image.getWidth() * sx), gh = (int)Math.round(gun.image.getHeight() * sy);
        int gx = (int)Math.round(center_x - gun.center_x * sx), gy = bottom - gh;
        g.drawImage(gun.image, gx, gy, gw, gh, null);

        if (flash != null) {
            double overlap = shotgun ? SHOTGUN_FLASH_OVERLAP : PISTOL_FLASH_OVERLAP;
            int fw = (int)Math.round(flash.image.getWidth() * sx), fh = (int)Math.round(flash.image.getHeight() * sy);
            int fx = (int)Math.round(center_x - flash.center_x * sx);
            int fy = (int)Math.round(gy + overlap * sy) - fh;
            g.drawImage(flash.image, fx, fy, fw, fh, null);
        }
    }

    // The animation step for this many ms after the shot, or null when the animation is over.
    private static Step current(Step[] steps, double since_shot)
    {
        if (since_shot >= steps[steps.length - 1].from_ms)
            return null;
        Step at = steps[0];
        for (Step s : steps)
            if (since_shot >= s.from_ms)
                at = s;
        return at;
    }
}

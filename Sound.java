import java.io.File;
import java.util.Timer;
import java.util.TimerTask;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineListener;

public class Sound
{
    // Opening a clip can take a few ms, so sounds start on a background thread instead of the game loop.
    private static final java.util.concurrent.ExecutorService player =
        java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "sound");
            t.setDaemon(true);
            return t;
        });
    private static Timer delayed;

    // The menu volume (0..10) as a gain in decibels: 10 is full volume (0 dB), each step 3 dB.
    public static float menuDb(int volume)
    {
        return -30 + volume * 3;
    }

    public static void play(String file, int volume)
    {
        if (volume <= 0)
            return;
        play(file, menuDb(volume), 0);
    }

    // gain_db is the final gain (the menu volume already included); pan is -1 (left) to +1 (right).
    // Panning uses PAN when the clip supports it (mono clips), else BALANCE, else none. Returns at once;
    // the clip starts on the sound thread.
    public static void play(final String file, final float gain_db, final float pan)
    {
        player.execute(new Runnable() {
            public void run()
            {
                playNow(file, gain_db, pan);
            }
        });
    }

    private static void playNow(String file, float gain_db, float pan)
    {
        try {
            AudioInputStream stream = AudioSystem.getAudioInputStream(new File(file));
            final Clip clip = AudioSystem.getClip();
            clip.open(stream);

            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), gain_db)));
            }
            FloatControl.Type pan_type = null;
            if (clip.isControlSupported(FloatControl.Type.PAN))
                pan_type = FloatControl.Type.PAN;
            else if (clip.isControlSupported(FloatControl.Type.BALANCE))
                pan_type = FloatControl.Type.BALANCE;
            if (pan_type != null) {
                FloatControl control = (FloatControl) clip.getControl(pan_type);
                control.setValue(Math.max(control.getMinimum(), Math.min(control.getMaximum(), pan)));
            }

            clip.addLineListener(new LineListener() {
                public void update(LineEvent event)
                {
                    if (event.getType() == LineEvent.Type.STOP)
                        clip.close();
                }
            });
            clip.start();
        } catch (Exception e) {
            System.out.println("Couldn't play " + file);
        }
    }

    public static synchronized void playDelayed(final String file, final float gain_db, final float pan, long delay_ms)
    {
        if (delayed == null)
            delayed = new Timer("sound-delay", true);
        delayed.schedule(new TimerTask() {
            public void run()
            {
                play(file, gain_db, pan);
            }
        }, Math.max(0, delay_ms));
    }
    
    private static Clip music_clip = null;
    
    public static void music(String file, int volume)
    {
        stopMusic();
        if (volume <= 0)
            return;
        
        try {
            AudioInputStream stream = AudioSystem.getAudioInputStream(new File(file));
            music_clip = AudioSystem.getClip();
            music_clip.open(stream);
            
            if (music_clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) music_clip.getControl(FloatControl.Type.MASTER_GAIN);
                float decibels = -40 + volume * 3;
                if (decibels > gain.getMaximum())
                    decibels = gain.getMaximum();
                gain.setValue(decibels);
            }
            
            music_clip.loop(Clip.LOOP_CONTINUOUSLY);
        } catch (Exception e) {
            System.out.println("Couldn't play " + file);
        }
    }
    
    public static void stopMusic()
    {
        if (music_clip != null) {
            music_clip.stop();
            music_clip.close();
            music_clip = null;
        }
    }
}

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/*
 * Loads number overrides from ai_tuning.txt so we can tune without recompiling:
 *   TOKENS_RANGED = 3      an AITuning constant
 *   BOSS.health = 600      an archetype field
 *   SHOTGUN.damage = 10    a weapon field
 * Read at startup and again on F5. Each reload resets everything to defaults first.
 * java TuningFile --template > ai_tuning.txt writes every key, commented out.
 */
public class TuningFile
{
    public static final String FILE = "ai_tuning.txt";

    public static class Result
    {
        public int applied;
        public final List<String> errors = new ArrayList<String>();
        public boolean file_found;

        public String summary()
        {
            if (file_found == false)
                return "TUNING: NO " + FILE + ", DEFAULTS";
            if (!errors.isEmpty())
                return "TUNING: " + applied + " SET, " + errors.size() + " BAD LINE" + (errors.size() == 1 ? "" : "S") + " (SEE CONSOLE)";
            return "TUNING: " + applied + " VALUE" + (applied == 1 ? "" : "S") + " FROM " + FILE.toUpperCase();
        }
    }

    // A tunable number: a static field of AITuning, or an instance field of an archetype or weapon.
    private static class Knob
    {
        final Field field;
        final Object owner;          // null for statics
        final Object default_value;

        Knob(Field field, Object owner) throws IllegalAccessException
        {
            this.field = field;
            this.owner = owner;
            this.default_value = field.get(owner);
        }

        void restore() throws IllegalAccessException
        {
            field.set(owner, default_value);
        }

        void set(String text) throws IllegalAccessException
        {
            Class<?> t = field.getType();
            if (t == double.class)
                field.setDouble(owner, Double.parseDouble(text));
            else if (t == int.class)
                field.setInt(owner, text.startsWith("0x") || text.startsWith("0X")
                    ? (int)Long.parseLong(text.substring(2), 16) : Integer.parseInt(text));
            else if (t == boolean.class)
                field.setBoolean(owner, parseBoolean(text));
        }
    }

    private static Map<String, Knob> knobs;

    // Every key, with its default saved before any file was applied.
    private static synchronized Map<String, Knob> knobs()
    {
        if (knobs != null)
            return knobs;
        knobs = new LinkedHashMap<String, Knob>();
        try {
            for (Field f : AITuning.class.getDeclaredFields())
                if (Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers()) && numeric(f))
                    knobs.put(f.getName(), new Knob(f, null));
            for (Archetype a : Archetype.values())
                for (Field f : Archetype.class.getDeclaredFields())
                    if (!Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers()) && numeric(f) && !f.getName().equals("tint"))
                        knobs.put(a.name() + "." + f.getName(), new Knob(f, a));
            Weapon[] weapons = { Weapon.PISTOL, Weapon.SHOTGUN };
            for (Weapon w : weapons)
                for (Field f : Weapon.class.getDeclaredFields())
                    if (!Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers()) && numeric(f))
                        knobs.put(w.name + "." + f.getName(), new Knob(f, w));
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
        return knobs;
    }

    private static boolean numeric(Field f)
    {
        Class<?> t = f.getType();
        return t == double.class || t == int.class || t == boolean.class;
    }

    private static boolean parseBoolean(String text)
    {
        if (text.equalsIgnoreCase("true"))
            return true;
        if (text.equalsIgnoreCase("false"))
            return false;
        throw new NumberFormatException("not true or false: " + text);
    }

    public static Result load()
    {
        return load(new File(FILE));
    }

    // Defaults first, then every line of the file. Bad lines are reported and skipped.
    public static synchronized Result load(File file)
    {
        Result r = new Result();
        Map<String, Knob> all = knobs();
        try {
            for (Knob k : all.values())
                k.restore();
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
        if (!file.exists())
            return r;
        r.file_found = true;
        try (BufferedReader in = new BufferedReader(new FileReader(file))) {
            String line;
            int number = 0;
            while ((line = in.readLine()) != null) {
                number++;
                int hash = line.indexOf('#');
                if (hash >= 0)
                    line = line.substring(0, hash);
                line = line.trim();
                if (line.isEmpty())
                    continue;
                int eq = line.indexOf('=');
                if (eq < 0) {
                    r.errors.add(FILE + " line " + number + ": no '=' in \"" + line + "\"");
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                Knob k = all.get(key);
                if (k == null) {
                    r.errors.add(FILE + " line " + number + ": unknown name " + key);
                    continue;
                }
                try {
                    k.set(value);
                    r.applied++;
                } catch (NumberFormatException e) {
                    r.errors.add(FILE + " line " + number + ": " + key + " needs a " + k.field.getType() + ", got \"" + value + "\"");
                } catch (IllegalAccessException e) {
                    r.errors.add(FILE + " line " + number + ": can't set " + key);
                }
            }
        } catch (java.io.IOException e) {
            r.errors.add("couldn't read " + file + ": " + e.getMessage());
        }
        for (String e : r.errors)
            System.out.println(e);
        return r;
    }

    // Every key and its default, commented out, grouped by owner.
    public static void template(PrintStream out)
    {
        out.println("# Playtest tuning. Uncomment a line and change the number; press F5 in the game to reload.");
        out.println("# Deleting or commenting a line puts that number back to its default.");
        out.println("# Enemy health, the token count and squad links take effect at the next level start.");
        out.println("# Regenerate this list with: java TuningFile --template > ai_tuning.txt");
        Map<String, String> notes = new java.util.HashMap<String, String>();
        sourceNotes("AITuning.java", notes);
        sourceNotes("Archetype.java", notes);
        sourceNotes("Weapon.java", notes);
        String group = null;
        for (Map.Entry<String, Knob> e : knobs().entrySet()) {
            String key = e.getKey();
            String g = key.contains(".") ? key.substring(0, key.indexOf('.')) : "AITuning";
            if (!g.equals(group)) {
                out.println();
                out.println("# --- " + g + " ---");
                group = g;
            }
            Object v = e.getValue().default_value;
            String text = v instanceof Double ? new java.math.BigDecimal(v.toString()).stripTrailingZeros().toPlainString() : String.valueOf(v);
            if (key.startsWith("TINT_"))
                text = String.format("0x%08X", (Integer)v);
            String field = key.contains(".") ? key.substring(key.indexOf('.') + 1) : key;
            String note = notes.get(field);
            out.println("# " + key + " = " + text + (note != null ? "    # " + note : ""));
        }
    }

    // The comment at the end of each field line in a source file, used as the note in the template.
    private static void sourceNotes(String file, Map<String, String> notes)
    {
        java.util.regex.Pattern decl = java.util.regex.Pattern.compile(
            "^\\s*public\\s+(?:static\\s+)?(?:double|int|boolean)\\s+(\\w+)\\s*(?:=[^;]*)?;\\s*//\\s*(.*)$");
        try (BufferedReader in = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = in.readLine()) != null) {
                java.util.regex.Matcher m = decl.matcher(line);
                if (m.matches())
                    notes.put(m.group(1), m.group(2).trim());
            }
        } catch (java.io.IOException e) {
            // no source here: the template just has no notes
        }
    }

    public static void main(String[] args)
    {
        if (args.length > 0 && args[0].equals("--template")) {
            template(System.out);
            return;
        }
        Result r = load();
        System.out.println(r.summary());
    }
}

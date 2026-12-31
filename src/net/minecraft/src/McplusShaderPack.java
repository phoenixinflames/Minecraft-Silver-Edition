package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.commons.io.IOUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * mcplus: a shader pack in the OptiFine / ShadersMod file layout (shaders/gbuffers_*.fsh, shadow, composite, final...),
 * read, switched to the player's settings and compiled for one dimension. Drawing with it is McplusShaderWorld's job.
 * Our own loader, written from the format's public documentation.
 */
final class McplusShaderPack {
    static final String BUILT_IN = "Silver Shaders";
    private static final String[] BUILT_IN_FILES = {"block.properties", "cast.glsl", "common.glsl", "gbuffers_armor_glint.fsh", "gbuffers_armor_glint.vsh", "final.fsh", "final.vsh", "gbuffers_basic.fsh", "gbuffers_basic.vsh",
        "gbuffers_block.fsh", "gbuffers_block.vsh", "gbuffers_clouds.fsh", "gbuffers_clouds.vsh", "gbuffers_damagedblock.fsh", "gbuffers_damagedblock.vsh",
        "gbuffers_entities.fsh", "gbuffers_entities.vsh", "gbuffers_hand.fsh", "gbuffers_hand.vsh", "gbuffers_skybasic.fsh", "gbuffers_skybasic.vsh", "gbuffers_spidereyes.fsh", "gbuffers_spidereyes.vsh",
        "gbuffers_terrain.fsh", "gbuffers_terrain.vsh", "gbuffers_textured.fsh", "gbuffers_textured.vsh", "gbuffers_textured_lit.fsh",
        "gbuffers_textured_lit.vsh", "gbuffers_water.fsh", "gbuffers_water.vsh", "lang/en_US.lang", "shaders.properties", "shadow.fsh", "shadow.vsh",
        "sky.glsl", "sunshadow.glsl", "trace.glsl", "wave.glsl", "world.fsh", "world.vsh"};

    // what the game draws, each with the kind to use instead when a pack has no program for it
    static final int BASIC = 0, TEXTURED = 1, TEXTURED_LIT = 2, SKY_BASIC = 3, SKY_TEXTURED = 4, CLOUDS = 5, TERRAIN = 6, DAMAGED = 7, BLOCK = 8, ENTITIES = 9,
        GLINT = 10, EYES = 11, HAND = 12, WEATHER = 13, WATER = 14;
    private static final String[] GBUFFERS = {"basic", "textured", "textured_lit", "skybasic", "skytextured", "clouds", "terrain", "damagedblock", "block", "entities",
        "armor_glint", "spidereyes", "hand", "weather", "water"};
    private static final int[] INSTEAD = {-1, BASIC, TEXTURED, BASIC, TEXTURED, TEXTURED, TEXTURED_LIT, TERRAIN, TERRAIN, TEXTURED_LIT, TEXTURED, TEXTURED, TEXTURED_LIT,
        TEXTURED_LIT, TERRAIN};

    static final class Uniform {
        int at, type;
        float[] value;
    }

    static final class Program {
        String name;
        int id;
        int[] draw;
        Uniform[] uniforms;
        int entityColor = -1, lightCount = -1, fade = -1;
        /** The frame its uniforms were last set in. */
        int stamp = -1;
        /** Picture buffers (bits) it wants smaller copies of. */
        int mips;
        /** Which samplers it has, by name. */
        Set<String> samplers = new HashSet<String>();
        /** The same by the names the pack's own lists use. */
        final Set<String> allSamplers = new HashSet<String>(), comparing = new HashSet<String>(), uniformNames = new HashSet<String>();
    }

    /** One of the pack's own settings. */
    static final class Option {
        String name, label, first, value;
        /** What the pack says it does ("" when nothing), and what goes after a value ("%"). */
        String help = "", suffix = "";

        /** Silver Shaders' numbers are read by the programs while they run: changing one needs nothing made anew. */
        boolean live() {
            return this.values != null && !this.name.equals("RAY_QUALITY"); // (that one leaves parts of the programs out)
        }

        String[] values; // null: on or off
        /** Names the pack has for some values. */
        final Map<String, String> shown = new HashMap<String, String>();
    }

    final String name;
    /** Silver Shaders. */
    final boolean ours;
    /** Files under shaders/ by path. */
    private final Map<String, byte[]> files;
    private final Map<String, String> text = new HashMap<String, String>();
    final Map<String, Option> options = new LinkedHashMap<String, Option>();
    private final Properties props = new Properties();
    /** Where this dimension's programs are: "" or "world-1/" etc. */
    private String dir;
    final Program[] gbuffers = new Program[GBUFFERS.length];
    final List<Program> deferred = new ArrayList<Program>(), composite = new ArrayList<Program>(), all = new ArrayList<Program>();
    Program shadow, last;
    /** "const type name = value" of every program. */
    final Map<String, String> consts = new HashMap<String, String>();
    final Set<String> samplers = new HashSet<String>(), uniformNames = new HashSet<String>();
    /** Samplers that compare (sampler2DShadow). */
    final Set<String> comparing = new HashSet<String>();
    /** The pack's own numbers for blocks (block.properties) by id << 4 | metadata, -1 none; null without the file. */
    int[] blockIds;
    int errors;
    String firstError = "";
    private final Map<String, Integer> compiled = new HashMap<String, Integer>();

    static File folder() {
        return new File(Minecraft.getMinecraft().mcDataDir, "shaderpacks");
    }

    /** Names of the packs there are, the game's own first. */
    static List<String> list() {
        List<String> out = new ArrayList<String>();
        File[] l = folder().listFiles();
        if (l != null) {
            for (File f : l) {
                if (f.isDirectory() ? new File(f, "shaders").isDirectory() : f.getName().toLowerCase().endsWith(".zip")) {
                    out.add(f.getName());
                }
            }
        }
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        out.add(0, BUILT_IN);
        return out;
    }

    /** Reads a pack and its settings (no graphics calls). */
    McplusShaderPack(String name) throws IOException {
        this.name = name;
        this.ours = name.equals(BUILT_IN);
        this.files = this.ours ? builtIn() : read(new File(folder(), name));
        for (Map.Entry<String, byte[]> e : this.files.entrySet()) {
            if (e.getKey().matches(".*\\.(vsh|fsh|gsh|csh|glsl|inc|h|txt|properties|settings|lang)") || !e.getKey().contains(".")) {
                this.text.put(e.getKey(), new String(e.getValue(), "UTF-8").replace("\r\n", "\n").replace("\uFEFF", ""));
            }
        }
        if (this.text.isEmpty()) {
            throw new IOException("no shaders folder in it");
        }
        this.findOptions();
        this.loadOptions();
        this.readProperties();
    }

    private static Map<String, byte[]> builtIn() throws IOException {
        Map<String, byte[]> out = new TreeMap<String, byte[]>();
        for (String f : BUILT_IN_FILES) {
            try (InputStream in = McplusShaderPack.class.getResourceAsStream("/mcplus/shaders/" + f)) {
                if (in == null) {
                    throw new IOException("missing " + f);
                }
                out.put(f, IOUtils.toByteArray(in));
            }
        }
        return out;
    }

    private static final int MAX_FILE = 32 << 20, MAX_ALL = 128 << 20;

    private static Map<String, byte[]> read(File f) throws IOException {
        Map<String, byte[]> out = new TreeMap<String, byte[]>();
        if (f.isDirectory()) {
            walk(new File(f, "shaders"), "", out);
            return out;
        }
        try (ZipFile z = new ZipFile(f)) {
            String root = null; // some packs have their folder inside the zip
            for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements();) {
                String n = en.nextElement().getName();
                int i = n.startsWith("shaders/") ? 0 : n.indexOf("/shaders/") + 1;
                if ((i > 0 || n.startsWith("shaders/")) && (root == null || i + 8 < root.length())) {
                    root = n.substring(0, i + 8);
                }
            }
            if (root == null) {
                return out;
            }
            long total = 0;
            for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements();) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory() && e.getName().startsWith(root) && e.getSize() <= MAX_FILE && (total += Math.max(0L, e.getSize())) <= MAX_ALL) {
                    try (InputStream in = z.getInputStream(e)) {
                        out.put(e.getName().substring(root.length()), IOUtils.toByteArray(in));
                    }
                }
            }
        }
        return out;
    }

    private static void walk(File d, String path, Map<String, byte[]> out) throws IOException {
        File[] l = d.listFiles();
        if (l == null) {
            return;
        }
        for (File f : l) {
            if (f.isDirectory()) {
                walk(f, path + f.getName() + "/", out);
            } else if (f.length() <= MAX_FILE) {
                out.put(path + f.getName(), Files.readAllBytes(f.toPath()));
            }
        }
    }

    // ---- the pack's own settings

    private static final Pattern FLAG = Pattern.compile("^\\s*(//+)?\\s*#define\\s+(\\w+)\\s*(//.*)?$");
    private static final Pattern VALUE = Pattern.compile("^(\\s*#define\\s+(\\w+)\\s+)(\\S+)(\\s*//.*?\\[(.*?)\\].*)$");
    private static final Pattern CONST = Pattern.compile("^(\\s*const\\s+(?:int|float|bool)\\s+(\\w+)\\s*=\\s*)([^;\\s]+)(\\s*;\\s*//.*?\\[(.*?)\\].*)$");
    private static final Pattern ASKED = Pattern.compile("^\\s*#\\s*(?:ifdef|ifndef|if|elif)\\b(.*)$", Pattern.MULTILINE);
    /** "Only once" marks at the top of shared files: not settings. */
    private static final Pattern GUARD = Pattern.compile("^\\s*#ifndef\\s+(\\w+)[^\\n]*\\n\\s*#define\\s+\\1\\s*$", Pattern.MULTILINE);
    private static final Pattern WORD = Pattern.compile("[A-Za-z_]\\w*");

    private void findOptions() {
        Set<String> asked = new HashSet<String>(), guards = new HashSet<String>();
        for (String t : this.text.values()) {
            for (Matcher m = GUARD.matcher(t); m.find();) {
                guards.add(m.group(1));
            }
            for (Matcher m = ASKED.matcher(t); m.find();) {
                for (Matcher w = WORD.matcher(m.group(1)); w.find();) {
                    asked.add(w.group());
                }
            }
        }
        Map<String, String> names = new HashMap<String, String>();
        String lang = this.text.containsKey("lang/en_US.lang") ? this.text.get("lang/en_US.lang") : this.text.get("lang/en_us.lang");
        if (lang != null) {
            for (String l : lang.split("\n")) {
                int eq = l.indexOf('=');
                if (l.startsWith("option.") && eq > 0) {
                    names.put(l.substring(7, eq).trim(), l.substring(eq + 1).trim());
                } else if (l.startsWith("suffix.") && eq > 0) {
                    names.put(l.substring(0, eq).trim(), l.substring(eq + 1).replace("\r", ""));
                } else if (l.startsWith("value.") && eq > 0) {
                    names.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim().replaceAll("\u00a7.", ""));
                }
            }
        }
        for (String path : new TreeMap<String, String>(this.text).keySet()) {
            if (path.endsWith(".properties") || path.endsWith(".lang")) {
                continue;
            }
            for (String l : this.text.get(path).split("\n")) {
                if (!l.contains("#define") && !l.contains("const")) {
                    continue;
                }
                Matcher m = FLAG.matcher(l);
                boolean flag = m.matches();
                Matcher v = flag ? null : (v = VALUE.matcher(l)).matches() ? v : (v = CONST.matcher(l)).matches() ? v : null;
                String n = flag ? m.group(2) : v != null ? v.group(2) : null;
                if (n == null || this.options.containsKey(n) || flag && (!asked.contains(n) || guards.contains(n))) {
                    continue;
                }
                Option o = new Option();
                o.name = n;
                o.label = names.containsKey(n) ? names.get(n).replaceAll("\u00a7.", "") : n;
                int note = l.indexOf("//", Math.max(0, l.indexOf(n)));
                String said = note < 0 ? "" : l.substring(note + 2).replaceAll("\\[.*", "").trim();
                o.help = names.containsKey(n + ".comment") ? names.get(n + ".comment").replaceAll("\u00a7.", "") : said;
                o.suffix = names.containsKey("suffix." + n) ? names.get("suffix." + n).replaceAll("\u00a7.", "") : "";
                o.first = flag ? String.valueOf(m.group(1) == null) : v.group(3);
                if (!flag) {
                    Set<String> vals = new java.util.LinkedHashSet<String>(Arrays.asList(v.group(5).trim().split("\\s+")));
                    vals.add(o.first);
                    if (vals.size() < 2) {
                        continue;
                    }
                    o.values = vals.toArray(new String[0]);
                    for (String s : vals) {
                        if (names.containsKey("value." + n + "." + s)) {
                            o.shown.put(s, names.get("value." + n + "." + s));
                        }
                    }
                }
                o.value = o.first;
                this.options.put(n, o);
            }
        }
    }

    private File optionsFile() {
        return new File(folder(), this.name + ".txt");
    }

    /** Silver Shaders: reads the settings again. False when a program has to be made anew for them. */
    boolean retune() {
        Map<String, String> was = new HashMap<String, String>();
        for (Option o : this.options.values()) {
            was.put(o.name, o.value);
            o.value = o.first;
        }
        this.loadOptions();
        boolean same = true;
        for (Option o : this.options.values()) {
            same &= o.live() || o.value.equals(was.get(o.name));
        }
        this.tune();
        return same;
    }

    /** Silver Shaders' numbers to where programs and the game look for them. */
    private void tune() {
        for (Option o : this.options.values()) {
            if (o.live()) {
                this.consts.put(o.name, o.value);
                McplusShaderWorld.value(o.name)[0] = Float.parseFloat(o.value);
            }
        }
    }

    private void loadOptions() {
        this.loadFile();
        for (int i = 0; OVERRIDE != null && this.ours && i < OVERRIDE.length; i += 2) {
            this.options.get(OVERRIDE[i]).value = OVERRIDE[i + 1];
        }
    }

    /** Names and values that count instead of the player's (Silver Shaders, for one picture), or null. */
    static String[] OVERRIDE = System.getProperty("mcplus.silver") == null ? null : System.getProperty("mcplus.silver").split("[=,]"); // (tests: -Dmcplus.silver=name=value,...)

    private void loadFile() {
        File f = this.optionsFile();
        if (!f.isFile()) {
            return;
        }
        try {
            Properties p = McplusCtm.properties(Files.readAllBytes(f.toPath()));
            if ("true".equals(p.getProperty("NATURAL_WATER")) && p.getProperty("naturalWater") == null) { // (was only on or off)
                p.setProperty("naturalWater", "100.0");
            }
            for (Option o : this.options.values()) {
                String v = p.getProperty(o.name);
                if (v != null && (o.values == null ? v.equals("true") || v.equals("false") : Arrays.asList(o.values).contains(v))) {
                    o.value = v;
                }
            }
        } catch (IOException e) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Shaders: can't read " + f.getName());
        }
    }

    /** The settings that aren't as the pack came, in a text file beside the pack (as OptiFine keeps them). */
    void saveOptions() {
        folder().mkdirs();
        try (PrintWriter w = new PrintWriter(this.optionsFile(), "UTF-8")) {
            for (Option o : this.options.values()) {
                if (!o.value.equals(o.first)) {
                    w.println(o.name + "=" + o.value);
                }
            }
        } catch (IOException e) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Shaders: can't save " + this.optionsFile().getName());
        }
    }

    /** A source line with the player's setting in it. */
    private String set(String l) {
        if (!l.contains("#define") && !l.contains("const")) {
            return l;
        }
        Matcher m = FLAG.matcher(l);
        if (m.matches()) {
            Option o = this.options.get(m.group(2));
            return o == null || o.values != null || o.value.equals(o.first) ? l : (o.value.equals("true") ? "#define " : "//#define ") + o.name;
        }
        for (Pattern p : new Pattern[] {VALUE, CONST}) {
            m = p.matcher(l);
            if (m.matches()) {
                Option o = this.options.get(m.group(2));
                if (o != null && o.live() && this.ours) {
                    return "uniform float " + o.name + ";";
                }
                return o == null || o.values == null || o.value.equals(o.first) ? l : m.group(1) + o.value + m.group(4);
            }
        }
        return l;
    }

    // ---- #if and friends, for the files the graphics driver doesn't see and for the settings in comments

    /** What every program and properties file can ask about. */
    private static Map<String, String> macros() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("MC_VERSION", "10604");
        m.put("MC_GL_VERSION", digits(GL11.glGetString(GL11.GL_VERSION)));
        m.put("MC_GLSL_VERSION", digits(GL11.glGetString(GL20.GL_SHADING_LANGUAGE_VERSION)));
        String os = System.getProperty("os.name", "").toLowerCase();
        m.put(os.contains("win") ? "MC_OS_WINDOWS" : os.contains("mac") ? "MC_OS_MAC" : "MC_OS_LINUX", "");
        String v = GL11.glGetString(GL11.GL_VENDOR).toLowerCase(), r = GL11.glGetString(GL11.GL_RENDERER).toLowerCase();
        m.put(v.startsWith("ati") || v.startsWith("amd") ? "MC_GL_VENDOR_ATI" : v.startsWith("intel") ? "MC_GL_VENDOR_INTEL" : v.startsWith("nvidia") ? "MC_GL_VENDOR_NVIDIA"
            : "MC_GL_VENDOR_OTHER", "");
        m.put(r.contains("radeon") || r.contains("amd") ? "MC_GL_RENDERER_RADEON" : r.contains("geforce") ? "MC_GL_RENDERER_GEFORCE" : r.contains("intel") ? "MC_GL_RENDERER_INTEL"
            : "MC_GL_RENDERER_OTHER", "");
        m.put("MC_RENDER_QUALITY", String.valueOf(McplusUpscale.scale() / 100.0F));
        m.put("MC_SHADOW_QUALITY", String.valueOf(McplusOptions.shadowQuality / 100.0F));
        m.put("MC_HAND_DEPTH", "0.125");
        m.put("SILVER_MOTION", ""); // (our own; always, or turning GSR 2 on or off makes most programs anew)
        m.put("MC_NORMAL_MAP", "");
        m.put("MC_SPECULAR_MAP", "");
        return m;
    }

    private static String digits(String v) {
        Matcher m = Pattern.compile("(\\d+)\\.(\\d+)").matcher(v);
        return m.find() ? m.group(1) + (m.group(2) + "0").substring(0, 2) : "120";
    }

    /** The lines left after #if, #ifdef...; defines gains what the lines define. */
    static List<String> active(String src, Map<String, String> defines) {
        List<String> out = new ArrayList<String>();
        ArrayList<int[]> stack = new ArrayList<int[]>(); // {on now, some branch was on, outer on}
        for (String l : src.split("\n")) {
            String t = l.trim();
            boolean on = stack.isEmpty() || stack.get(stack.size() - 1)[0] == 1;
            if (!t.startsWith("#")) {
                if (on) {
                    out.add(l);
                }
                continue;
            }
            String d = t.substring(1).trim();
            int c = d.indexOf("//");
            d = c >= 0 ? d.substring(0, c).trim() : d;
            String[] w = d.split("\\s+", 3);
            if (w[0].equals("ifdef") || w[0].equals("ifndef") || w[0].equals("if")) {
                boolean yes = w[0].equals("if") ? on && test(d.substring(2), defines) : w.length > 1 && defines.containsKey(w[1]) == w[0].equals("ifdef");
                stack.add(new int[] {on && yes ? 1 : 0, yes ? 1 : 0, on ? 1 : 0});
            } else if ((w[0].equals("elif") || w[0].equals("else")) && !stack.isEmpty()) {
                int[] s = stack.get(stack.size() - 1);
                boolean yes = s[1] == 0 && s[2] == 1 && (w[0].equals("else") || test(d.substring(4), defines));
                s[0] = yes ? 1 : 0;
                s[1] |= s[0];
            } else if (w[0].equals("endif") && !stack.isEmpty()) {
                stack.remove(stack.size() - 1);
            } else if (on) {
                if (w[0].equals("define") && w.length > 1 && !w[1].contains("(")) {
                    defines.put(w[1], w.length > 2 ? w[2] : "");
                } else if (w[0].equals("undef") && w.length > 1) {
                    defines.remove(w[1]);
                }
                out.add(l);
            }
        }
        return out;
    }

    static boolean test(String expr, Map<String, String> defines) {
        try {
            return new Expr(expr, defines).value() != 0.0;
        } catch (RuntimeException e) {
            return false; // something only the driver understands
        }
    }

    /** A preprocessor expression: numbers, names, defined(), ! - + * / % comparisons && || and brackets. */
    private static final class Expr {
        private static final Pattern TOKEN = Pattern.compile("\\s*(\\d+\\.?\\d*|\\.\\d+|[A-Za-z_]\\w*|&&|\\|\\||[=!<>]=|[-+*/%<>!()])");
        private static final String[][] LEVELS = {{"||"}, {"&&"}, {"==", "!="}, {"<", ">", "<=", ">="}, {"+", "-"}, {"*", "/", "%"}};
        private final List<String> t = new ArrayList<String>();
        private final Map<String, String> defines;
        private final int depth;
        private int at;

        Expr(String s, Map<String, String> defines) {
            this(s, defines, 0);
        }

        private Expr(String s, Map<String, String> defines, int depth) {
            this.defines = defines;
            this.depth = depth;
            Matcher m = TOKEN.matcher(s);
            int end = 0;
            while (end < s.length() && m.find(end) && m.start() == end) {
                this.t.add(m.group(1));
                end = m.end();
            }
            if (!s.substring(end).trim().isEmpty() && !s.substring(end).trim().matches("[fFuU]")) {
                throw new IllegalArgumentException(s);
            }
        }

        double value() {
            double v = this.level(0);
            if (this.at < this.t.size()) {
                throw new IllegalArgumentException();
            }
            return v;
        }

        private String peek() {
            return this.at < this.t.size() ? this.t.get(this.at) : "";
        }

        private double level(int n) {
            if (n == LEVELS.length) {
                return this.unary();
            }
            double a = this.level(n + 1);
            while (Arrays.asList(LEVELS[n]).contains(this.peek())) {
                String op = this.t.get(this.at++);
                double b = this.level(n + 1);
                switch (op) {
                    case "||": a = a != 0 || b != 0 ? 1 : 0; break;
                    case "&&": a = a != 0 && b != 0 ? 1 : 0; break;
                    case "==": a = a == b ? 1 : 0; break;
                    case "!=": a = a != b ? 1 : 0; break;
                    case "<": a = a < b ? 1 : 0; break;
                    case ">": a = a > b ? 1 : 0; break;
                    case "<=": a = a <= b ? 1 : 0; break;
                    case ">=": a = a >= b ? 1 : 0; break;
                    case "+": a += b; break;
                    case "-": a -= b; break;
                    case "*": a *= b; break;
                    case "/": a /= b; break;
                    default: a %= b;
                }
            }
            return a;
        }

        private double unary() {
            String s = this.peek();
            this.at++;
            if (s.equals("!")) {
                return this.unary() == 0.0 ? 1 : 0;
            }
            if (s.equals("-")) {
                return -this.unary();
            }
            if (s.equals("+")) {
                return this.unary();
            }
            if (s.equals("(")) {
                double v = this.level(0);
                if (!this.peek().equals(")")) {
                    throw new IllegalArgumentException();
                }
                this.at++;
                return v;
            }
            if (s.equals("defined")) {
                boolean b = this.peek().equals("(");
                String n = this.t.get(b ? this.at + 1 : this.at);
                this.at += b ? 3 : 1;
                return this.defines.containsKey(n) ? 1 : 0;
            }
            if (s.equals("true")) {
                return 1;
            }
            if (Character.isLetter(s.charAt(0)) || s.charAt(0) == '_') {
                String v = this.defines.get(s);
                return v == null || this.depth > 16 ? 0 : v.isEmpty() ? 1 : new Expr(v, this.defines, this.depth + 1).value();
            }
            return Double.parseDouble(s);
        }
    }

    /** Self-test of the expressions. */
    static boolean selfCheck() {
        Map<String, String> d = new HashMap<String, String>();
        d.put("MC_VERSION", "10604");
        d.put("ON", "");
        d.put("Q", "MC_VERSION - 10600");
        List<String> l = active("a\n#if MC_VERSION >= 11300 || !defined(ON)\nb\n#elif Q == 4 && defined ON\nc\n#ifdef OFF\nd\n#else\n#define NEW 2\n#endif\n#else\ne\n#endif\n#if NEW*2>(3)\nf\n#endif", d);
        return l.toString().equals("[a, c, #define NEW 2, f]");
    }

    // ---- shaders.properties, block.properties

    private Properties load(String file) throws IOException {
        Map<String, String> defines = macros();
        for (Option o : this.options.values()) {
            if (o.values != null) {
                defines.put(o.name, o.value);
            } else if (o.value.equals("true")) {
                defines.put(o.name, "");
            }
        }
        StringBuilder b = new StringBuilder();
        for (String l : active(this.text.get(file), defines)) {
            b.append(l).append('\n');
        }
        return McplusCtm.properties(b.toString().getBytes("UTF-8"));
    }

    private void readProperties() throws IOException {
        if (this.text.containsKey("shaders.properties")) {
            this.props.putAll(this.load("shaders.properties"));
        }
        if (this.text.containsKey("block.properties")) {
            int[] ids = new int[65536];
            Arrays.fill(ids, -1);
            Properties p = this.load("block.properties");
            for (String k : p.stringPropertyNames()) {
                if (!k.matches("block\\.\\d{1,5}")) {
                    continue;
                }
                List<Integer> blocks = new ArrayList<Integer>();
                for (String w : p.getProperty(k).trim().split("\\s+")) {
                    if (!w.isEmpty()) {
                        McplusBlockNames.parse(w, blocks);
                    }
                }
                for (int b : blocks) {
                    for (int m = 0; m < 16; m++) {
                        if ((b >> m & 1) != 0) {
                            ids[b >>> 16 << 4 | m] = Integer.parseInt(k.substring(6));
                        }
                    }
                }
            }
            this.blockIds = ids;
        }
    }

    /** A yes/no line of shaders.properties. */
    boolean is(String key, boolean otherwise) {
        String v = this.props.getProperty(key);
        return v == null ? otherwise : v.trim().equals("true");
    }

    boolean off(String key) {
        String v = this.props.getProperty(key);
        return v != null && (v.trim().equals("off") || v.trim().equals("false"));
    }

    /** The noise picture the pack brings, or null. */
    byte[] noise() {
        String v = this.props.getProperty("texture.noise");
        return v == null ? null : this.files.get(v.trim().replaceFirst("^/", ""));
    }

    private boolean enabled(String program) {
        String v = this.props.getProperty("program." + this.dir + program + ".enabled", this.props.getProperty("program." + program + ".enabled"));
        if (v == null) {
            return true;
        }
        Map<String, String> d = new HashMap<String, String>();
        for (Option o : this.options.values()) {
            if (o.value.equals("true")) {
                d.put(o.name, "");
            }
        }
        return test(v, d);
    }

    // ---- programs

    String dirFor(int dimension) {
        String d = "world" + dimension + "/";
        for (String k : this.text.keySet()) {
            if (k.startsWith(d)) {
                return d;
            }
        }
        return "";
    }

    String dir() {
        return this.dir;
    }

    /** Compiles everything for a dimension (main thread). A program that fails is left out: the next best one is used. */
    void compile(int dimension) {
        this.dir = this.dirFor(dimension);
        for (int i = 0; i < GBUFFERS.length; i++) {
            Program p = this.program("gbuffers_" + GBUFFERS[i], false);
            if (p == null && i == TERRAIN) { // packs with one only for each kind of terrain
                p = this.program("gbuffers_terrain_cutout_mip", false);
                p = p != null ? p : this.program("gbuffers_terrain_solid", false);
            }
            this.gbuffers[i] = p;
        }
        Program[] own = this.gbuffers.clone();
        for (int i = 0; i < own.length; i++) {
            for (int k = i; this.gbuffers[i] == null && INSTEAD[k] >= 0;) {
                k = INSTEAD[k];
                this.gbuffers[i] = own[k];
            }
        }
        this.shadow = this.program("shadow", false);
        for (int i = 0; i < 100; i++) {
            Program d = this.program("deferred" + (i == 0 ? "" : i), true), c = this.program("composite" + (i == 0 ? "" : i), true);
            if (d != null) {
                this.deferred.add(d);
            }
            if (c != null) {
                this.composite.add(c);
            }
        }
        this.last = this.program("final", true);
        if (this.name.equals(BUILT_IN)) {
            this.tune();
        }
        for (int s : this.compiled.values()) {
            if (s != 0) {
                GL20.glDeleteShader(s); // (stays until its programs go)
            }
        }
        this.compiled.clear();
    }

    void free() {
        for (Program p : this.all) {
            if (!KEPT.containsValue(p)) {
                GL20.glDeleteProgram(p.id);
            }
        }
        this.all.clear();
        if (KEPT.size() > 90) {
            for (Program p : KEPT.values()) {
                GL20.glDeleteProgram(p.id);
            }
            KEPT.clear();
        }
    }

    private static final Pattern INCLUDE = Pattern.compile("^\\s*#include\\s+[\"<](.+?)[\">].*$");

    private void expand(String path, StringBuilder out, int depth) throws IOException {
        String t = this.text.get(path);
        if (t == null || depth > 48) {
            throw new IOException(t == null ? "missing file " + path : "files include each other: " + path);
        }
        for (String l : t.split("\n", -1)) {
            Matcher m = l.contains("#include") ? INCLUDE.matcher(l) : null;
            if (m != null && m.matches()) {
                String f = m.group(1);
                String to = f.startsWith("/") ? f.substring(1) : path.substring(0, path.lastIndexOf('/') + 1) + f;
                this.expand(clean(to), out, depth + 1);
            } else {
                out.append(this.set(l)).append('\n');
            }
        }
    }

    private static String clean(String path) {
        ArrayList<String> o = new ArrayList<String>();
        for (String s : path.split("/")) {
            if (s.equals("..") && !o.isEmpty()) {
                o.remove(o.size() - 1);
            } else if (!s.isEmpty() && !s.equals(".") && !s.equals("..")) {
                o.add(s);
            }
        }
        StringBuilder b = new StringBuilder();
        for (String s : o) {
            b.append(b.length() == 0 ? "" : "/").append(s);
        }
        return b.toString();
    }

    private String source(String path) throws IOException {
        StringBuilder b = new StringBuilder();
        this.expand(path, b, 0);
        String s = b.toString();
        StringBuilder m = new StringBuilder();
        for (Map.Entry<String, String> e : macros().entrySet()) {
            m.append("#define ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        }
        Matcher v = Pattern.compile("(?m)^\\s*#version.*$").matcher(s);
        if (v.find()) {
            // #version has to come first of all
            return v.group().trim() + "\n" + m + s.substring(0, v.start()) + s.substring(v.end());
        }
        return "#version 120\n" + m + s;
    }

    private static final Pattern DRAW = Pattern.compile("(DRAWBUFFERS|RENDERTARGETS)\\s*:\\s*([0-9,N ]+)");
    private static final Pattern CONSTS = Pattern.compile("const\\s+(?:int|float|bool|vec2|vec3|vec4)\\s+(\\w+)\\s*=\\s*([^;]+);");
    private static final Pattern OLD_CONSTS = Pattern.compile("/\\*\\s*(SHADOWRES|SHADOWHPL|GAUX4FORMAT|SHADOWFOV)\\s*:\\s*(\\w+(?:\\.\\d+)?)\\s*\\*/");
    private static final Pattern FRAG_DATA = Pattern.compile("gl_FragData\\s*\\[\\s*(\\d+)\\s*\\]");

    private Program program(String n, boolean screen) {
        String at = this.dir + n;
        if (!this.text.containsKey(at + ".fsh") || !screen && !this.text.containsKey(at + ".vsh") || !this.enabled(n)) {
            return null;
        }
        try {
            if (this.text.containsKey(at + ".gsh")) {
                throw new IOException("geometry shaders are not supported");
            }
            String fs = this.source(at + ".fsh");
            String vs = this.text.containsKey(at + ".vsh") ? this.source(at + ".vsh") : "#version 120\nvarying vec2 texcoord;\nvoid main() { texcoord = gl_MultiTexCoord0.st; gl_Position = ftransform(); }\n";
            Program p = new Program();
            p.name = at;
            this.directives(p, vs, fs);
            if (FRESH != null) {
                fs = fs.replace("gl_FragData[0] = c;", "gl_FragData[0] = c + vec4(" + FRESH + ");");
                vs = vs.replace("glow = 0.0;", "glow = " + FRESH + ";");
            }
            String key = this.name.equals(BUILT_IN) ? used(vs) + used(fs) : null;
            if (KEPT.containsKey(key)) {
                p = KEPT.get(key);
                p.stamp = -1;
            } else {
                this.link(p, vs, fs, screen);
                made++;
                if (key != null) {
                    KEPT.put(key, p);
                }
            }
            this.samplers.addAll(p.allSamplers);
            this.comparing.addAll(p.comparing);
            this.uniformNames.addAll(p.uniformNames);
            this.all.add(p);
            return p;
        } catch (IOException e) {
            this.errors++;
            if (this.firstError.isEmpty()) {
                this.firstError = at + ": " + e.getMessage();
            }
            Minecraft.getMinecraft().getLogAgent().logWarning("Shaders: " + this.name + ", " + at + ": " + e.getMessage());
            return null;
        }
    }

    /** Tests: programs the graphics driver hasn't seen before, as after an update (it keeps what it made of them). */
    private static final String FRESH = Boolean.getBoolean("mcplus.fresh") ? String.format(java.util.Locale.ROOT, "%.12f", Math.random() * 1.0E-6) : null;

    /** Silver Shaders' programs by what is left of their text with the settings in it: one that a changed setting makes no difference to isn't made again. */
    private static final Map<String, Program> KEPT = new HashMap<String, Program>();
    static int made; // for the log and the self-test

    private static final Pattern DEFINED = Pattern.compile("\\s*#\\s*define\\s+(\\w+).*");

    /** The lines of a program that count: without what #if leaves out, comments and names nothing uses. */
    private static String used(String src) {
        List<String> l = new ArrayList<String>();
        Map<String, Integer> words = new HashMap<String, Integer>();
        for (String s : active(src, new HashMap<String, String>())) {
            int c = s.indexOf("//");
            s = (c < 0 ? s : s.substring(0, c)).trim();
            l.add(s);
            for (Matcher m = WORD.matcher(s); m.find();) {
                words.merge(m.group(), 1, Integer::sum);
            }
        }
        StringBuilder b = new StringBuilder();
        for (String s : l) {
            Matcher m = s.startsWith("#") ? DEFINED.matcher(s) : null;
            if (!s.isEmpty() && (m == null || !m.matches() || words.get(m.group(1)) > 1)) {
                b.append(s).append('\n');
            }
        }
        return b.toString();
    }

    /** What the program says about itself in comments and constants. */
    private void directives(Program p, String vs, String fs) {
        int max = 0;
        for (String src : new String[] {vs, fs}) {
            Map<String, String> defines = new HashMap<String, String>();
            StringBuilder b = new StringBuilder();
            for (String l : active(src, defines)) {
                b.append(l).append('\n');
            }
            String s = b.toString();
            for (Matcher m = CONSTS.matcher(s); m.find();) {
                String v = m.group(2).trim();
                for (int i = 0; i < 8 && defines.containsKey(v); i++) {
                    v = defines.get(v).replaceAll("//.*", "").trim();
                }
                String k = m.group(1);
                if (k.endsWith("MipmapEnabled")) {
                    int c = buffer(k.substring(0, k.length() - 13));
                    p.mips |= c >= 0 && v.equals("true") && src == fs ? 1 << c : 0;
                }
                this.consts.put(k, v);
            }
            for (Matcher m = OLD_CONSTS.matcher(s); m.find();) {
                String k = m.group(1);
                this.consts.put(k.equals("SHADOWRES") ? "shadowMapResolution" : k.equals("SHADOWHPL") ? "shadowDistance" : k.equals("GAUX4FORMAT") ? "colortex7Format" : "shadowMapFov", m.group(2));
            }
            if (src == fs) {
                for (Matcher m = DRAW.matcher(s); m.find();) {
                    List<Integer> d = new ArrayList<Integer>();
                    String list = m.group(2).trim();
                    for (String c : m.group(1).equals("DRAWBUFFERS") ? list.split("") : list.split("\\s*,\\s*")) {
                        if (c.matches("\\d+") && Integer.parseInt(c) < 16) {
                            d.add(Integer.parseInt(c));
                        }
                    }
                    if (!d.isEmpty() && d.size() <= 8) {
                        p.draw = new int[d.size()];
                        for (int i = 0; i < p.draw.length; i++) {
                            p.draw[i] = d.get(i);
                        }
                    }
                }
                for (Matcher m = FRAG_DATA.matcher(s); m.find();) {
                    max = Math.max(max, Math.min(7, Integer.parseInt(m.group(1))));
                }
            }
        }
        if (p.draw == null) {
            p.draw = new int[max + 1];
            for (int i = 0; i <= max; i++) {
                p.draw[i] = i;
            }
        }
    }

    private static final String[] OLD_NAMES = {"gcolor", "gdepth", "gnormal", "composite", "gaux1", "gaux2", "gaux3", "gaux4"};

    /** The number of a picture buffer by either of its names, or -1. */
    static int buffer(String n) {
        if (n.matches("colortex\\d{1,2}")) {
            int i = Integer.parseInt(n.substring(8));
            return i < 16 ? i : -1;
        }
        return Arrays.asList(OLD_NAMES).indexOf(n);
    }

    private int shader(int type, String src) throws IOException {
        String key = type + src;
        Integer have = this.compiled.get(key); // many packs use one vertex shader for all passes
        if (have != null) {
            return have;
        }
        if (Boolean.getBoolean("mcplus.freshshaders")) {
            src += "\nconst float silverFresh = " + System.nanoTime() % 1000000L + ".0;\n"; // tests: new to the driver, which keeps those it has seen
        }
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(s, 2000).trim();
            GL20.glDeleteShader(s);
            throw new IOException(log);
        }
        this.compiled.put(key, s);
        return s;
    }

    private void link(Program p, String vs, String fs, boolean screen) throws IOException {
        int v = this.shader(GL20.GL_VERTEX_SHADER, vs), f = this.shader(GL20.GL_FRAGMENT_SHADER, fs);
        p.id = GL20.glCreateProgram();
        GL20.glAttachShader(p.id, v);
        GL20.glAttachShader(p.id, f);
        GL20.glBindAttribLocation(p.id, McplusChunkVbo.ENTITY, "mc_Entity");
        GL20.glBindAttribLocation(p.id, McplusChunkVbo.MIDDLE, "mc_midTexCoord");
        GL20.glBindAttribLocation(p.id, McplusChunkVbo.TANGENT, "at_tangent");
        GL20.glBindAttribLocation(p.id, McplusChunkVbo.TINT, "silverTint");
        for (int i = 0; i < 8; i++) {
            GL30.glBindFragDataLocation(p.id, i, "outColor" + i);
        }
        GL20.glLinkProgram(p.id);
        if (GL20.glGetProgrami(p.id, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(p.id, 2000).trim();
            GL20.glDeleteProgram(p.id);
            throw new IOException(log);
        }
        GL20.glUseProgram(p.id);
        int n = GL20.glGetProgrami(p.id, GL20.GL_ACTIVE_UNIFORMS);
        Map<String, Integer> found = new HashMap<String, Integer>();
        for (int i = 0; i < n; i++) {
            found.put(GL20.glGetActiveUniform(p.id, i, 256), GL20.glGetActiveUniformType(p.id, i));
        }
        List<Uniform> l = new ArrayList<Uniform>();
        for (Map.Entry<String, Integer> e : found.entrySet()) {
            String u = e.getKey();
            int at = GL20.glGetUniformLocation(p.id, u);
            if (at < 0) {
                continue; // gl_ things
            }
            int unit = McplusShaderWorld.unit(u, screen, found.containsKey("watershadow"));
            if (unit >= 0) {
                GL20.glUniform1i(at, unit);
                p.samplers.add(u);
                p.allSamplers.add(u.equals("shadow") ? found.containsKey("watershadow") ? "shadowtex1" : "shadowtex0" : u.equals("watershadow") ? "shadowtex0" : u);
                if (e.getValue() == GL20.GL_SAMPLER_2D_SHADOW) {
                    p.comparing.add(unit == McplusShaderWorld.SHADOW1 ? "shadowtex1" : "shadowtex0");
                }
                continue;
            }
            float[] value = McplusShaderWorld.value(u.replace("[0]", ""));
            if (value != null) {
                Uniform x = new Uniform();
                x.at = at;
                x.type = e.getValue();
                x.value = value;
                l.add(x);
                p.uniformNames.add(u);
                if (u.equals("entityColor")) {
                    p.entityColor = at;
                }
            }
        }
        p.uniforms = l.toArray(new Uniform[0]);
        p.lightCount = GL20.glGetUniformLocation(p.id, "silverLightCount");
        p.fade = GL20.glGetUniformLocation(p.id, "silverFade");
        GL20.glUseProgram(0);
    }

    float number(String name, float otherwise) {
        String v = this.consts.get(name);
        try {
            return v == null ? otherwise : (float) new Expr(v, Collections.<String, String>emptyMap()).value();
        } catch (RuntimeException e) {
            return otherwise;
        }
    }

    boolean flag(String name, boolean otherwise) {
        String v = this.consts.get(name);
        return v == null ? otherwise : v.equals("true");
    }

    /** A buffer constant by either name ("colortex1Format", "gdepthFormat"). */
    String of(int buffer, String what) {
        String v = this.consts.get("colortex" + buffer + what);
        return v != null || buffer >= OLD_NAMES.length ? v : this.consts.get(OLD_NAMES[buffer] + what);
    }
}

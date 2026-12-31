package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** mcplus: the player's own Game Rules presets, in gamerulepresets.txt: a line for each, the name and its rules with tabs between. */
final class McplusRulePresets {
    static final int NAME = 24;

    static final class Preset {
        final String name;
        /** Rules it doesn't name (added to the game later) are as in a new world. */
        final Map<String, String> rules = McplusCheats.defaults();

        Preset(String name) {
            this.name = name;
        }
    }

    private McplusRulePresets() {}

    private static File file() {
        return new File(Minecraft.getMinecraft().mcDataDir, "gamerulepresets.txt");
    }

    static List<Preset> load() {
        List<Preset> out = new ArrayList<Preset>();
        try {
            if (file().isFile()) {
                read(Files.readAllLines(file().toPath(), StandardCharsets.UTF_8), out);
            }
        } catch (IOException e) {
            Minecraft.getMinecraft().getLogAgent().logWarning("Couldn't read gamerulepresets.txt: " + e);
        }
        return out;
    }

    static void read(List<String> lines, List<Preset> out) {
        for (String l : lines) {
            String[] parts = l.split("\t");
            if (parts[0].trim().isEmpty()) {
                continue;
            }
            Preset p = new Preset(parts[0]);
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                for (String r : McplusBeta.named(eq > 0 ? parts[i].substring(0, eq) : "")) {
                    if (p.rules.containsKey(r)) {
                        p.rules.put(r, parts[i].substring(eq + 1));
                    }
                }
            }
            out.add(p);
        }
    }

    static List<String> lines(List<Preset> l) {
        List<String> out = new ArrayList<String>();
        for (Preset p : l) {
            StringBuilder s = new StringBuilder(p.name);
            for (String k : GuiMcplusGameRules.KEYS) {
                s.append('\t').append(k).append('=').append(p.rules.get(k));
            }
            out.add(s.toString());
        }
        return out;
    }

    /** The whole file anew beside the old one first, so a failure loses nothing. */
    static void save(List<Preset> l) throws IOException {
        File f = file(), next = new File(f.getPath() + ".new");
        Files.write(next.toPath(), lines(l), StandardCharsets.UTF_8);
        Files.move(next.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    static int find(List<Preset> l, String name) {
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).name.equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }
}

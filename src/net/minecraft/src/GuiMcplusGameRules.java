package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;

/**
 * mcplus: Game Rules, from Create World. A presets slider (Default, Ultra Easy, Beta) over the rules as ON/OFF buttons
 * with a line saying what each does, ours included (Beta Food, No Sprinting, No Experience, No Blocking). They're put
 * on the world when it's made (McplusCheats.pending) and can be changed later with /gamerule.
 */
public class GuiMcplusGameRules extends GuiScreen {
    static final String[][] RULES = { // also read by the Commands menu (help for our own rules)
        {"doDaylightCycle", "Daylight Cycle", "Time passes: day turns into night."},
        {"doMobSpawning", "Mob Spawning", "Animals and monsters appear by themselves."},
        {"doFireTick", "Fire Spreads", "Fire spreads and burns out."},
        {"mobGriefing", "Mob Griefing", "Creepers blow up blocks, endermen take them."},
        {"keepInventory", "Keep Inventory", "Keep your items when you die."},
        {"naturalRegeneration", "Natural Regeneration", "Health comes back when you're well fed."},
        {"doMobLoot", "Mob Loot", "Mobs drop items when killed."},
        {McplusCheats.BETA_FOOD, "Beta Food", "Food heals at once, stacks to 4, no hunger bar."},
        {McplusCheats.NO_SPRINTING, "No Sprinting", "Nobody can sprint."},
        {McplusCheats.NO_XP, "No Experience", "No experience orbs, no experience or locator bar."},
        {McplusCheats.NO_BLOCKING, "No Blocking", "Swords can't block."},
        {McplusCheats.NO_VILLAGES, "No Villages", "New villages don't generate (ones already there stay)."},
    };
    /** Presets: name, then the rules that differ from a new world's. */
    private static final String[][] PRESETS = {
        {"Default"},
        {"Ultra Easy", "mobGriefing=false", "doFireTick=false", "keepInventory=true"},
        {"Beta", McplusCheats.NO_SPRINTING + "=true", McplusCheats.NO_XP + "=true", McplusCheats.BETA_FOOD + "=true",
            McplusCheats.NO_BLOCKING + "=true"},
    };
    /** Each preset as the full set of rules it gives (a new world's, with its changes). */
    private static final Map<String, String>[] PRESET_RULES = presetRules();
    private static final int PRESET_ID = 100;
    private static final int SPEED_ID = 101;
    private final GuiScreen parent;
    private final Map<String, String> values;

    public GuiMcplusGameRules(GuiScreen parent, Map<String, String> values) {
        this.parent = parent;
        this.values = values;
    }

    private int rows() {
        return (RULES.length + 1) / 2 + 2; // + the presets and Minecart Speed rows
    }

    private int top() {
        return Math.max(30, (this.height - 30 - this.rows() * 24) / 2);
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int top = this.top();
        this.buttonList.add(new PresetSlider(this.width / 2 - 155, top));
        this.buttonList.add(new SpeedSlider(this.width / 2 - 155, top + 24));
        for (int i = 0; i < RULES.length; i++) {
            int x = this.width / 2 + (i % 2 == 0 ? -155 : 5);
            this.buttonList.add(new GuiButton(i, x, top + 48 + i / 2 * 24, 150, 20, ""));
        }
        this.buttonList.add(new GuiButton(200, this.width / 2 - 100, top + this.rows() * 24 + 6, 200, 20, I18n.getString("gui.done")));
        this.update();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String>[] presetRules() {
        Map<String, String>[] out = new Map[PRESETS.length];
        for (int p = 0; p < PRESETS.length; p++) {
            out[p] = new HashMap<String, String>(McplusCheats.defaults());
            for (int i = 1; i < PRESETS[p].length; i++) {
                String[] kv = PRESETS[p][i].split("=");
                out[p].put(kv[0], kv[1]);
            }
        }
        return out;
    }

    /** The preset the rules on this screen match now, or -1 (Custom). */
    private int preset() {
        for (int p = 0; p < PRESETS.length; p++) {
            boolean same = true;
            for (String[] r : RULES) {
                same &= java.util.Objects.equals(PRESET_RULES[p].get(r[0]), this.values.get(r[0]));
            }
            if (same) {
                return p;
            }
        }
        return -1;
    }

    private void applyPreset(int p) {
        for (String[] r : RULES) {
            this.values.put(r[0], PRESET_RULES[p].get(r[0]));
        }
        this.update();
    }

    private void update() {
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            if (b.id < RULES.length) {
                b.displayString = RULES[b.id][1] + ": " + ("true".equals(this.values.get(RULES[b.id][0])) ? "ON" : "OFF");
            } else if (b.id == SPEED_ID) {
                b.displayString = "Minecart Speed: " + McplusCartSpeed.label(this.speed());
            } else if (b.id == PRESET_ID) {
                int p = this.preset();
                b.displayString = "Preset: " + (p < 0 ? "Custom" : PRESETS[p][0]);
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 200) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id < RULES.length) {
            String k = RULES[b.id][0];
            this.values.put(k, "true".equals(this.values.get(k)) ? "false" : "true");
            this.update();
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (button == 1) {
            // right-click: the same as a left click here (each is just ON/OFF), like the options menus
            for (Object o : this.buttonList) {
                GuiButton b = (GuiButton) o;
                if (b.id < RULES.length && b.mousePressed(this.mc, x, y)) {
                    this.mc.sndManager.playSoundFX("random.click", 1.0F, 1.0F);
                    this.actionPerformed(b);
                }
            }
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        int top = this.top();
        boolean lce = McplusOptions.menuPanorama;
        if (lce) {
            McplusConsoleUi.panel(this.width / 2 - 165, top - 26, 330, this.rows() * 24 + 30);
        }
        String t = "Game Rules";
        if (lce) {
            this.fontRenderer.drawString(t, this.width / 2 - this.fontRenderer.getStringWidth(t) / 2, top - 16, McplusConsoleUi.TEXT);
        } else {
            this.drawCenteredString(this.fontRenderer, t, this.width / 2, top - 16, 0xFFFFFF);
        }
        super.drawScreen(mx, my, partial);
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            String help = b.id == SPEED_ID ? McplusCartSpeed.HELP : b.id < RULES.length ? RULES[b.id][2] : null;
            if (help != null && mx >= b.xPosition && my >= b.yPosition && mx < b.xPosition + b.width && my < b.yPosition + b.height) {
                // what it does, under Done
                this.drawCenteredString(this.fontRenderer, help, this.width / 2, top + this.rows() * 24 + 32, 0xE0E0E0);
            }
        }
    }

    /** What a rule on this screen does, or null. */
    static String help(String rule) {
        for (String[] r : RULES) {
            if (r[0].equals(rule)) {
                return r[2];
            }
        }
        return null;
    }

    private float speed() {
        String v = this.values.get(McplusCartSpeed.RULE);
        return McplusCartSpeed.parse(v == null ? "1" : v);
    }

    /** Minecart Speed: 1x to 4x, a quarter at a time. */
    private class SpeedSlider extends McplusStepSlider {
        SpeedSlider(int x, int y) {
            super(SPEED_ID, x, y, 310);
        }

        @Override
        int choices() {
            return McplusCartSpeed.stepCount();
        }

        @Override
        int index() {
            return McplusCartSpeed.index(GuiMcplusGameRules.this.speed());
        }

        @Override
        void select(int i) {
            GuiMcplusGameRules.this.values.put(McplusCartSpeed.RULE, McplusCartSpeed.text(McplusCartSpeed.value(i)));
            GuiMcplusGameRules.this.update();
        }
    }

    /** The presets slider: Default, Ultra Easy, Beta (the knob stays put and it says Custom once a rule is changed). */
    private class PresetSlider extends McplusStepSlider {
        private int at;

        PresetSlider(int x, int y) {
            super(PRESET_ID, x, y, 310);
            this.at = Math.max(0, GuiMcplusGameRules.this.preset());
        }

        @Override
        int choices() {
            return PRESETS.length;
        }

        @Override
        int index() {
            return GuiMcplusGameRules.this.preset(); // -1 (Custom): any pick applies a preset
        }

        @Override
        int knob() {
            return this.at;
        }

        @Override
        void select(int i) {
            this.at = i;
            GuiMcplusGameRules.this.applyPreset(i);
        }
    }
}

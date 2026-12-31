package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;

/**
 * mcplus: Game Rules, from Create World. A presets slider (Default, Ultra Easy, Beta, Ultra Hardcore..., then the player's own,
 * kept by McplusRulePresets) over the rules as ON/OFF buttons with a line saying what each does, ours included; in three tabs. They're put
 * on the world when it's made (McplusCheats.pending) and can be changed later with /gamerule.
 */
public class GuiMcplusGameRules extends GuiScreen {
    static final String[][] RULES = { // also read by the Commands menu (help for our own rules)
        {"doDaylightCycle", "Daylight Cycle", "Time passes: day turns into night."},
        {"doMobSpawning", "Mob Spawning", "Animals and monsters appear by themselves."},
        {"doFireTick", "Fire Spreads", "Fire spreads and burns out."},
        {"mobGriefing", "Mob Griefing", "Creepers blow up blocks, endermen take them."},
        {"naturalRegeneration", "Natural Regeneration", "Health comes back when you're well fed."},
        {"doMobLoot", "Mob Loot", "Mobs drop items when killed."},
        {McplusModes.NO_BABIES, "No Baby Zombies", "Zombies are always grown up."},
        {McplusModes.DOGS, "Peaceful Dogs", "Wolves and dogs never attack players."},
        {McplusCheats.NO_VILLAGES, "No Villages", "New villages don't generate (ones already there stay)."},
        {McplusBeta.NO_FORTRESSES, "No Fortresses", "New Nether fortresses don't generate."},
        {McplusCheats.BETA_FOOD, "Beta Food", "Food heals at once, stacks to 4, no hunger bar."},
        {McplusCheats.NO_SPRINTING, "No Sprinting", "Nobody can sprint."},
        {McplusCheats.NO_XP, "No Experience", "No experience orbs, no experience or locator bar."},
        {McplusCheats.NO_BLOCKING, "No Blocking", "Swords can't block."},
        {McplusBeta.ITEMS, "Beta Items", "Only Beta's items can be made or found, with its recipes and block drops."},
        {McplusBeta.BOWS, "Beta Bows", "Bows shoot at once, without drawing them."},
        {McplusBeta.NO_CRITS, "No Critical Hits", "Hitting while you fall does no extra damage."},
        {McplusBeta.ARMOUR, "Beta Armour", "All armour protects the same, and less and less as it wears out."},
        {McplusBeta.DAMAGE, "Beta Weapon Damage", "Swords and tools hit as hard as they did in Beta."},
        {McplusBeta.MOBS, "Beta Mobs", "Only Beta's mobs appear, without armour or children."},
        {McplusBeta.DROPS, "Beta Mob Drops", "Zombies leave feathers; cows and chickens no meat."},
        {McplusBeta.FARMING, "Beta Farming", "No breeding, walking tramples fields, bone meal grows at once."},
        {McplusBeta.ANIMALS, "Beta Animals", "Animals keep appearing, and vanish when far away."},
        {McplusBeta.BUILDING, "Beta Building", "Logs stand up, no upside-down or corner stairs, fences join only fences."},
        {McplusModes.NIGHT, "Eternal Night", "It is always midnight."},
        {McplusModes.MONSTERS, "Monster Hordes", "Three times as many monsters."},
        {McplusModes.DROPS, "Random Drops", "Each block drops something else, different in every world."},
        {McplusModes.ONE_HEART, "One Heart", "Everyone has one heart only."},
        {McplusModes.NO_SLEEP, "Disable Sleeping", "Beds don't skip the night, they only set where you respawn."},
        {McplusBeta.NIGHTMARES, "Nightmares", "Monsters that can reach your bed wake you up."},
        {McplusModes.ARMOUR, "Armoured Mobs", "Zombies, skeletons and zombie pigmen wear armour, mostly mixed; diamond is rare."},
        {McplusModes.JOCKEYS, "Spider Jockeys", "Every spider has a skeleton on its back."},
        {McplusModes.GEAR, "Mobs Drop Gear", "Mobs drop everything they wear and hold, more or less worn."},
        {McplusModes.ENCHANT, "Mob Enchantments", "Everything mobs wear and hold has random enchantments."},
    };
    private static final String[] DEATH = {"Lose Everything", "Keep Experience", "Keep Items", "Keep Everything"};
    private static final String DEATH_HELP = "What happens to your items and experience when you die.";
    /** Every rule a preset holds: those above, and the ones behind the two sliders. */
    static final String[] KEYS = keys();
    /** Presets: name, then the rules that differ from a new world's. */
    private static final String[][] PRESETS = {
        {"Default"},
        {"Ultra Easy", "mobGriefing=false", "doFireTick=false", "keepInventory=true", McplusModes.NO_BABIES + "=true", McplusModes.DOGS + "=true"},
        {"Beta", McplusCheats.NO_SPRINTING + "=true", McplusCheats.NO_XP + "=true", McplusCheats.BETA_FOOD + "=true",
            McplusCheats.NO_BLOCKING + "=true", McplusCheats.NO_VILLAGES + "=true", McplusBeta.NO_FORTRESSES + "=true", McplusBeta.ITEMS + "=true", McplusBeta.BOWS + "=true", McplusBeta.NO_CRITS + "=true", McplusBeta.ARMOUR + "=true", McplusBeta.DAMAGE + "=true",
            McplusBeta.MOBS + "=true", McplusBeta.DROPS + "=true", McplusBeta.FARMING + "=true", McplusBeta.ANIMALS + "=true", McplusBeta.BUILDING + "=true", McplusBeta.NIGHTMARES + "=true"},
        {"Ultra Hardcore", "naturalRegeneration=false", McplusModes.ARMOUR + "=true"},
        {"Long Night", McplusModes.NIGHT + "=true", McplusModes.MONSTERS + "=true", McplusModes.NO_SLEEP + "=true"},
        {"Monster Mayhem", McplusModes.MONSTERS + "=true", McplusModes.ARMOUR + "=true", McplusModes.JOCKEYS + "=true", McplusModes.GEAR + "=true", McplusModes.ENCHANT + "=true", McplusBeta.NIGHTMARES + "=true"},
        {"Random Drops", McplusModes.DROPS + "=true"},
        {"One Heart", McplusModes.ONE_HEART + "=true"},
    };
    /** Each preset as the full set of rules it gives (a new world's, with its changes). */
    private static final Map<String, String>[] PRESET_RULES = presetRules();
    /** The player's own presets, after those on the slider. */
    private final java.util.List<McplusRulePresets.Preset> own = McplusRulePresets.load();
    /** The preset picked last: two can be alike. */
    private int chosen;
    private GuiButton delete;
    private String error;
    private static final int PRESET_ID = 100;
    private static final int SPEED_ID = 101;
    private static final int DEATH_ID = 102;
    private static final int TAB_ID = 110;
    private static final int SAVE_ID = 201, DELETE_ID = 202;
    /** Where each tab's rules start, and its name. */
    private static final int[] PAGES = {0, 10, 24, RULES.length};
    private static final String[] PAGE_NAMES = {"World", "Beta", "Challenge"};
    private int page;
    private final GuiScreen parent;
    private final Map<String, String> values;

    public GuiMcplusGameRules(GuiScreen parent, Map<String, String> values) {
        this.parent = parent;
        this.values = values;
    }

    int testPage() {
        return this.page;
    }

    private int rows() {
        return (PAGES[2] - PAGES[1] + 1) / 2 + 2; // the longest tab, + the tabs and the presets
    }

    private int top() {
        return Math.max(28, (this.height - 30 - this.rows() * this.step()) / 2);
    }

    private int step() {
        return Math.min(24, (this.height - 70 - mcplusPadLift()) / this.rows());
    }

    /** Where a row starts: the tabs are the first, a little apart from the rest. */
    private int row(int i) {
        return this.top() + i * this.step() + (i > 0 ? 4 : 0);
    }

    private static final int TAB_H = 22;

    /** Menu Style LCE: tabs along the top of the window, like the skins'; the window starts here. */
    private int panelTop() {
        return this.top() - 5;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int top = this.top();
        for (int i = 0; i < PAGE_NAMES.length; i++) {
            int tab = i;
            this.buttonList.add(McplusOptions.menuPanorama ? new WindowTab(i)
                : new McplusTab(TAB_ID + i, this.width / 2 - 155 + i * 104, top, 102, 20, PAGE_NAMES[i], () -> tab == this.page));
        }
        this.buttonList.add(new PresetSlider(this.width / 2 - 155, this.row(1)));
        int from = PAGES[this.page], to = PAGES[this.page + 1];
        for (int i = from; i < to; i++) {
            int n = i - from;
            this.buttonList.add(new GuiButton(i, this.width / 2 + (n % 2 == 0 ? -155 : 5), this.row(2 + n / 2), 150, 20, ""));
        }
        if (this.page == 0) {
            int y = this.row(2 + (to - from + 1) / 2);
            this.buttonList.add(new McplusModeSlider(DEATH_ID, this.width / 2 - 155, y, 150, "Death: ", DEATH, this::death, this::death));
            this.buttonList.add(new SpeedSlider(this.width / 2 + 5, y));
        }
        int y = this.row(this.rows()) + 2;
        this.buttonList.add(new GuiButton(SAVE_ID, this.width / 2 - 155, y, 102, 20, "Save Preset..."));
        this.buttonList.add(this.delete = new GuiButton(DELETE_ID, this.width / 2 - 51, y, 102, 20, "Delete Preset"));
        this.buttonList.add(new GuiButton(200, this.width / 2 + 53, y, 102, 20, I18n.getString("gui.done")));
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

    private static String[] keys() {
        java.util.List<String> l = new java.util.ArrayList<String>();
        for (String[] r : RULES) {
            l.add(r[0]);
        }
        java.util.Collections.addAll(l, "keepInventory", McplusModes.KEEP_ITEMS, McplusModes.KEEP_XP, McplusCartSpeed.RULE);
        return l.toArray(new String[0]);
    }

    /** The name of one of the game's own presets? */
    static boolean builtIn(String name) {
        for (String[] p : PRESETS) {
            if (p[0].equalsIgnoreCase(name)) {
                return true;
            }
        }
        return "Custom".equalsIgnoreCase(name);
    }

    private Map<String, String> rulesOf(int p) {
        return p < PRESETS.length ? PRESET_RULES[p] : this.own.get(p - PRESETS.length).rules;
    }

    private boolean matches(int p) {
        for (String k : KEYS) {
            if (!String.valueOf(this.rulesOf(p).get(k)).equals(this.values.get(k))) {
                return false;
            }
        }
        return true;
    }

    /** The preset the rules on this screen match now, or -1 (Custom). */
    private int preset() {
        int n = PRESETS.length + this.own.size();
        if (this.chosen < n && this.matches(this.chosen)) {
            return this.chosen;
        }
        for (int p = 0; p < n; p++) {
            if (this.matches(p)) {
                return p;
            }
        }
        return -1;
    }

    private void applyPreset(int p) {
        this.chosen = p;
        for (String k : KEYS) {
            this.values.put(k, this.rulesOf(p).get(k));
        }
        for (Object o : this.buttonList) {
            if (o instanceof McplusModeSlider) {
                ((McplusModeSlider) o).refresh();
            }
        }
        this.update();
    }

    /** From GuiMcplusPresetName: keeps the rules as they are now under this name (in place of the one that had it). */
    void savePreset(String name) {
        McplusRulePresets.Preset p = new McplusRulePresets.Preset(name);
        for (String k : KEYS) {
            p.rules.put(k, this.values.get(k));
        }
        int at = McplusRulePresets.find(this.own, name);
        java.util.List<McplusRulePresets.Preset> was = new java.util.ArrayList<McplusRulePresets.Preset>(this.own);
        if (at < 0) {
            at = this.own.size();
            this.own.add(p);
        } else {
            this.own.set(at, p);
        }
        this.store(was, PRESETS.length + at);
    }

    private void store(java.util.List<McplusRulePresets.Preset> was, int then) {
        try {
            McplusRulePresets.save(this.own);
            this.chosen = then;
            this.error = null;
        } catch (java.io.IOException e) {
            this.own.clear();
            this.own.addAll(was);
            this.error = "Couldn't save the presets (" + e.getMessage() + ").";
        }
    }

    /** Self-test: saves a preset, reads it back and deletes it; the death slider's four places. */
    String testPresets() {
        int n = this.own.size();
        this.values.put(McplusModes.ARMOUR, "true");
        this.values.put(McplusCartSpeed.RULE, "2");
        this.death(2);
        boolean good = this.preset() < 0 && this.death() == 2;
        this.savePreset("Self-test preset");
        good &= this.error == null && this.preset() == PRESETS.length + n;
        java.util.List<McplusRulePresets.Preset> read = McplusRulePresets.load();
        good &= read.size() == n + 1 && read.get(n).name.equals("Self-test preset") && read.get(n).rules.equals(this.own.get(n).rules) && "true".equals(read.get(n).rules.get(McplusModes.KEEP_ITEMS));
        this.applyPreset(0);
        good &= this.death() == 0 && this.preset() == 0 && !this.delete.enabled;
        this.applyPreset(PRESETS.length + n);
        good &= this.death() == 2 && this.is(McplusModes.ARMOUR) && this.delete.enabled;
        this.confirmClicked(true, n);
        good &= McplusRulePresets.load().size() == n && this.preset() < 0;
        for (int i = 0; i < 4; i++) {
            this.death(i);
            good &= this.death() == i;
        }
        this.applyPreset(0);
        return good ? "PASS" : "FAIL";
    }

    java.util.List<McplusRulePresets.Preset> own() {
        return this.own;
    }

    @Override
    public void confirmClicked(boolean yes, int i) {
        if (yes) {
            java.util.List<McplusRulePresets.Preset> was = new java.util.ArrayList<McplusRulePresets.Preset>(this.own);
            this.own.remove(i);
            this.store(was, 0);
        }
        this.mc.displayGuiScreen(this);
    }

    private boolean is(String k) {
        return "true".equals(this.values.get(k));
    }

    /** The death penalty's place on its slider: 1 keeps experience, 2 items, 3 both. */
    private int death() {
        return this.is("keepInventory") ? 3 : (this.is(McplusModes.KEEP_ITEMS) ? 2 : 0) + (this.is(McplusModes.KEEP_XP) ? 1 : 0);
    }

    private void death(int i) {
        this.values.put("keepInventory", String.valueOf(i == 3));
        this.values.put(McplusModes.KEEP_ITEMS, String.valueOf(i == 2));
        this.values.put(McplusModes.KEEP_XP, String.valueOf(i == 1));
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
                b.displayString = "Preset: " + (p < 0 ? "Custom" : p < PRESETS.length ? PRESETS[p][0] : this.own.get(p - PRESETS.length).name);
            }
        }
        if (this.delete != null) {
            this.delete.enabled = this.preset() >= PRESETS.length;
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 200) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id == SAVE_ID) {
            int p = this.preset();
            this.mc.displayGuiScreen(new GuiMcplusPresetName(this, p < PRESETS.length ? "" : this.own.get(p - PRESETS.length).name));
        } else if (b.id == DELETE_ID) {
            int p = this.preset() - PRESETS.length;
            if (p >= 0) {
                this.mc.displayGuiScreen(new GuiYesNo(this, "Delete the preset \"" + this.own.get(p).name + "\"?", "The rules on this screen stay as they are.", "Delete", I18n.getString("gui.cancel"), p));
            }
        } else if (b.id >= TAB_ID) {
            this.page = b.id - TAB_ID;
            this.initGui(); // (the tab stays chosen with the pad)
        } else if (b.id < RULES.length) {
            String k = RULES[b.id][0];
            this.values.put(k, "true".equals(this.values.get(k)) ? "false" : "true");
            this.update();
        }
    }

    @Override
    boolean mcplusPadButton(int button) {
        if (button != McplusController.LB && button != McplusController.RB) {
            return false;
        }
        this.page = (this.page + (button == McplusController.LB ? 2 : 1)) % PAGE_NAMES.length;
        this.initGui();
        if (McplusController.selected() != null) {
            GuiButton b = (GuiButton) this.buttonList.get(this.page);
            McplusController.pointAt(this, new int[] {b.xPosition + b.width / 2, b.yPosition + 10, b.xPosition, b.yPosition, b.width, b.height});
        }
        McplusUiSound.press(this.mc);
        return true;
    }

    @Override
    Object[] mcplusPrompts() {
        return new Object[] {McplusController.A, "Select", McplusController.B, "Back", McplusController.LB, "", McplusController.RB, "Tab"};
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
            McplusConsoleUi.tabs(PAGE_NAMES.length, TAB_H, this.page, this.width / 2 - 165, this.panelTop() - TAB_H, 330, TAB_H + this.row(this.rows()) + 29 - this.panelTop()); // Done inside it
        }
        String t = "Game Rules";
        if (lce) {
            this.fontRenderer.drawString(t, this.width / 2 - this.fontRenderer.getStringWidth(t) / 2, top + 5, McplusConsoleUi.TEXT);
        } else {
            this.drawCenteredString(this.fontRenderer, t, this.width / 2, top - 13, 0xFFFFFF);
        }
        super.drawScreen(mx, my, partial);
        if (this.error != null) {
            this.drawCenteredString(this.fontRenderer, this.error, this.width / 2, this.row(this.rows()) + 44, 0xFF6060);
        }
        for (Object o : this.buttonList) {
            GuiButton b = (GuiButton) o;
            String help = b.id == SPEED_ID ? McplusCartSpeed.HELP : b.id == DEATH_ID ? DEATH_HELP : b.id < RULES.length ? RULES[b.id][2] : null;
            if (help != null && mx >= b.xPosition && my >= b.yPosition && mx < b.xPosition + b.width && my < b.yPosition + b.height) {
                // what it does, under everything
                this.drawCenteredString(this.fontRenderer, help, this.width / 2, this.row(this.rows()) + 32, 0xE0E0E0);
            }
        }
    }

    /** The Beta preset, for Game Style on Create World. */
    static void style(Map<String, String> values, boolean beta) {
        for (String k : KEYS) {
            values.put(k, PRESET_RULES[beta ? 2 : 0].get(k));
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

    /** A tab of the window (drawn with it): its name. */
    private class WindowTab extends McplusTab {
        WindowTab(int i) {
            super(TAB_ID + i, McplusConsoleUi.tabLeft(GuiMcplusGameRules.this.width / 2 - 165, 330, PAGE_NAMES.length, i), GuiMcplusGameRules.this.panelTop() - TAB_H, 110, TAB_H, PAGE_NAMES[i], () -> false);
        }

        @Override
        public void drawButton(Minecraft mc, int mx, int my) {
            boolean here = this.id - TAB_ID == GuiMcplusGameRules.this.page, over = this.field_82253_i = this.mcplusHas(mx, my);
            text(mc.fontRenderer, this.displayString, this.xPosition + this.width / 2.0F, this.yPosition + (here ? 8 : 9), this.width - 12, 0.5F, here ? over ? 0x2A3FA8 : 0x202020 : over ? 0xFFFFA0 : 0x404040, over && !here);
        }
    }

    /** Minecart Speed: 1x to 4x, a quarter at a time. */
    private class SpeedSlider extends McplusStepSlider {
        SpeedSlider(int x, int y) {
            super(SPEED_ID, x, y, 150);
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

    /** The presets slider (the knob stays put and it says Custom once a rule is changed). */
    private class PresetSlider extends McplusStepSlider {
        private int at;

        PresetSlider(int x, int y) {
            super(PRESET_ID, x, y, 310);
            this.at = Math.max(0, GuiMcplusGameRules.this.preset());
        }

        @Override
        int choices() {
            return PRESETS.length + GuiMcplusGameRules.this.own.size();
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

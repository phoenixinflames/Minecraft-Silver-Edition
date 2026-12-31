package net.minecraft.src;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import org.lwjgl.input.Keyboard;

/** mcplus: Edit World (in place of Rename): the name, game mode and cheats of a world that isn't open. */
public class GuiMcplusEditWorld extends GuiScreen {
    private final GuiScreen parent;
    private final String folder;
    private GuiTextField name;
    private GuiButton save;
    private GuiButton modeButton;
    private GuiButton cheatsButton;
    private GuiButton rulesButton;
    private String text;
    /** The world's game rules, once Game Rules was opened; null: left alone. */
    private java.util.Map<String, String> rules;
    private int mode;
    private boolean hardcore;
    private boolean cheats;
    private String about = "";
    /** The world's type and the one chosen (null when it has one that can't be made any more and none was chosen). */
    private WorldType typeNow;
    private WorldType terrain;
    private int size;
    private McplusStepSlider typeSlider;
    private McplusStepSlider sizeSlider;
    /** Worlds only grow: what was built must stay inside the wall. */
    private int[] sizes = {0};
    private static final WorldType[] TERRAINS = terrains();

    private static WorldType[] terrains() {
        java.util.List<WorldType> l = new java.util.ArrayList<WorldType>();
        for (WorldType t : WorldType.worldTypes) {
            if (t != null && t.getCanBeCreated()) {
                l.add(t);
            }
        }
        return l.toArray(new WorldType[l.size()]);
    }
    private String error;

    public GuiMcplusEditWorld(GuiScreen parent, String folder) {
        this.parent = parent;
        this.folder = folder;
    }

    private File dir() {
        return new File(new File(this.mc.mcDataDir, "saves"), this.folder);
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (this.text == null) {
            WorldInfo i = this.mc.getSaveLoader().getWorldInfo(this.folder);
            if (i == null) {
                this.text = this.folder;
                this.error = "This world's level.dat couldn't be read.";
            } else {
                this.text = i.getWorldName();
                this.mode = Math.max(0, i.getGameType().getID());
                this.hardcore = i.isHardcoreModeEnabled();
                this.cheats = i.areCommandsAllowed();
                this.typeNow = i.getTerrainType();
                this.terrain = this.typeNow.mcplusTerrain();
                this.size = this.typeNow.mcplusSize();
                this.sizes = this.size == 0 ? new int[] {0} : new int[7 - this.size];
                for (int n = 0; n < this.sizes.length - 1; n++) {
                    this.sizes[n] = this.size + n; // this one and the bigger ones; Infinite last
                }
                this.about = "Seed " + i.getSeed();
            }
        }
        int x = this.width / 2, y = Math.max(36, this.height / 2 - 88);
        this.name = new GuiTextField(this.fontRenderer, x - 100, y + 12, 200, 20);
        this.name.setFocused(true);
        this.name.setText(this.text);
        this.buttonList.clear();
        this.buttonList.add(this.modeButton = new McplusModeSlider(2, x - 154, y + 42, 150, "Game Mode: ", McplusModeSlider.MODES, () -> McplusModeSlider.place(this.mode), i -> {
            this.mode = McplusModeSlider.mode(i);
            this.refresh();
        }));
        this.buttonList.add(this.cheatsButton = new GuiButton(3, x + 4, y + 42, 150, 20, ""));
        this.buttonList.add(new GuiButton(4, x - 154, y + 66, 150, 20, "Open World Folder"));
        this.buttonList.add(this.rulesButton = new GuiButton(9, x + 4, y + 66, 150, 20, "Game Rules..."));
        this.buttonList.add(new GuiButton(5, x - 154, y + 90, 150, 20, "Regenerate Nether"));
        this.buttonList.add(new GuiButton(6, x + 4, y + 90, 150, 20, "Regenerate End"));
        this.buttonList.add(this.typeSlider = new McplusStepSlider(7, x - 154, y + 114, 150) {
            @Override
            int choices() {
                return TERRAINS.length;
            }

            @Override
            int index() {
                return java.util.Arrays.asList(TERRAINS).indexOf(GuiMcplusEditWorld.this.terrain);
            }

            @Override
            void select(int i) {
                GuiMcplusEditWorld.this.terrain = TERRAINS[i];
                GuiMcplusEditWorld.this.refresh();
            }
        });
        this.buttonList.add(this.sizeSlider = new McplusStepSlider(8, x + 4, y + 114, 150) {
            @Override
            int choices() {
                return GuiMcplusEditWorld.this.sizes.length;
            }

            @Override
            int index() {
                for (int i = 0; i < GuiMcplusEditWorld.this.sizes.length; i++) {
                    if (GuiMcplusEditWorld.this.sizes[i] == GuiMcplusEditWorld.this.size) {
                        return i;
                    }
                }
                return 0;
            }

            @Override
            void select(int i) {
                GuiMcplusEditWorld.this.size = GuiMcplusEditWorld.this.sizes[i];
                GuiMcplusEditWorld.this.refresh();
            }
        });
        this.buttonList.add(this.save = new GuiButton(0, x - 154, y + 160, 150, 20, "Save"));
        this.buttonList.add(new GuiButton(1, x + 4, y + 160, 150, 20, I18n.getString("gui.cancel")));
        this.refresh();
    }

    private void refresh() {
        ((McplusModeSlider) this.modeButton).refresh();
        if (this.hardcore) {
            this.modeButton.displayString = "Game Mode: Hardcore";
        }
        this.cheatsButton.displayString = "Allow Cheats: " + (this.cheats && !this.hardcore ? "ON" : "OFF");
        this.modeButton.enabled = !this.hardcore;
        this.cheatsButton.enabled = !this.hardcore;
        this.save.enabled = this.error == null && !this.text.trim().isEmpty();
        if (this.typeNow != null) {
            this.typeSlider.displayString = "World Type: " + I18n.getString(this.terrain.getTranslateName());
            this.sizeSlider.displayString = "Size: " + McplusWorldTypes.sizeText(this.size);
        }
        this.rulesButton.enabled = this.typeNow != null;
        this.typeSlider.enabled = this.typeNow != null;
        this.sizeSlider.enabled = this.typeNow != null && this.sizes.length > 1;
    }

    /** The type chosen, when it isn't the one the world has. */
    private WorldType newType() {
        if (this.typeNow == null || this.terrain == this.typeNow.mcplusTerrain() && this.size == this.typeNow.mcplusSize()) {
            return null;
        }
        return WorldType.mcplusOf(this.terrain, this.size);
    }

    @Override
    public void updateScreen() {
        this.name.updateCursorCounter();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!b.enabled) {
            return;
        }
        if (b.id == 2) {
            return; // the slider does it
        } else if (b.id == 3) {
            this.cheats = !this.cheats;
            this.refresh();
        } else if (b.id == 4) {
            GuiMcplusResourcePacks.openFolder(this.dir());
        } else if (b.id == 9) {
            try {
                if (this.rules == null) {
                    this.rules = rules(this.dir());
                }
                this.mc.displayGuiScreen(new GuiMcplusGameRules(this, this.rules));
            } catch (IOException e) {
                this.error = "Couldn't read the game rules (" + e.getMessage() + ").";
                this.refresh();
            }
        } else if (b.id == 5 || b.id == 6) {
            // the changes typed so far are kept while the question is asked
            this.mc.displayGuiScreen(new GuiYesNo(this, b.id == 5 ? "Regenerate the Nether?" : "Regenerate the End?",
                "It is made again from the seed the next time you go there. What you built there is lost (a copy is kept in the world's regen_backup folder).",
                "Regenerate", I18n.getString("gui.cancel"), b.id));
        } else if (b.id == 1) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id == 0) {
            if (this.newType() != null) {
                this.mc.displayGuiScreen(new GuiYesNo(this, "Change the world to " + I18n.getString(this.terrain.getTranslateName()) + ", " + McplusWorldTypes.sizeText(this.size) + "?",
                    "Everything explored so far stays as it is. New land is made the new way and blended into it.", "Change", I18n.getString("gui.cancel"), 7));
                return;
            }
            this.save();
        }
    }

    /** Self-test: chooses a type the way the sliders do. */
    void testPick(WorldType t) {
        this.typeSlider.select(java.util.Arrays.asList(TERRAINS).indexOf(t.mcplusTerrain()));
        for (int i = 0; i < this.sizes.length; i++) {
            if (this.sizes[i] == t.mcplusSize()) {
                this.sizeSlider.select(i);
            }
        }
    }

    void testSave() {
        this.actionPerformed(this.save);
    }

    private void save() {
        try {
            write(this.dir(), this.text.trim(), this.hardcore ? -1 : this.mode, this.cheats, this.rules);
            WorldType t = this.newType();
            if (t != null) {
                McplusBlend.change(this.dir(), this.typeNow, t);
                this.typeNow = t;
            }
            this.mc.displayGuiScreen(this.parent);
        } catch (Exception e) {
            this.error = "Couldn't save the changes (" + e.getMessage() + ").";
            this.refresh();
        }
    }

    private static NBTTagCompound level(File dir) throws IOException {
        FileInputStream in = new FileInputStream(new File(dir, "level.dat"));
        try {
            return CompressedStreamTools.readCompressed(in);
        } finally {
            in.close();
        }
    }

    /** The world's game rules (those it doesn't have yet: as in a new world). */
    static java.util.Map<String, String> rules(File dir) throws IOException {
        java.util.Map<String, String> m = McplusCheats.defaults();
        NBTTagCompound had = level(dir).getCompoundTag("Data").getCompoundTag("GameRules");
        for (Object o : had.getTags()) {
            String k = ((NBTBase) o).getName();
            for (String r : McplusBeta.named(k)) {
                m.put(r, had.getString(k));
            }
        }
        return m;
    }

    /** Writes the changes into level.dat (mode -1: hardcore, left alone; rules null: left alone). A full new file first, so a failure loses nothing. */
    static void write(File dir, String name, int mode, boolean cheats, java.util.Map<String, String> rules) throws IOException {
        NBTTagCompound root = level(dir);
        NBTTagCompound d = root.getCompoundTag("Data");
        d.setString("LevelName", name);
        if (rules != null) {
            NBTTagCompound r = new NBTTagCompound("GameRules");
            for (java.util.Map.Entry<String, String> e : rules.entrySet()) {
                r.setString(e.getKey(), e.getValue());
            }
            d.setCompoundTag("GameRules", r);
        }
        if (mode >= 0) {
            d.setBoolean("allowCommands", cheats);
            if (d.getInteger("GameType") != mode) {
                d.setInteger("GameType", mode);
                if (d.hasKey("Player")) {
                    // the owner's own mode is kept with their things; what it allows is worked out when they join
                    d.getCompoundTag("Player").setInteger("playerGameType", mode);
                    d.getCompoundTag("Player").removeTag("abilities");
                }
            }
        }
        replaceLevel(dir, root);
    }

    static void replaceLevel(File dir, NBTTagCompound root) throws IOException {
        File f = new File(dir, "level.dat");
        File tmp = new File(dir, "level.dat_edit"), old = new File(dir, "level.dat_old");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            CompressedStreamTools.writeCompressed(root, out);
        } finally {
            out.close();
        }
        java.nio.file.Files.copy(f.toPath(), old.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Answer to "Regenerate the Nether/End?": the dimension's folder moves to regen_backup, so nothing is lost for good. */
    @Override
    public void confirmClicked(boolean yes, int id) {
        if (id == 7 && yes) {
            this.save();
            if (this.error != null) {
                this.mc.displayGuiScreen(this);
            }
            return;
        }
        if (yes && (id == 5 || id == 6)) {
            try {
                File d = new File(this.dir(), id == 5 ? "DIM-1" : "DIM1");
                if (d.exists()) {
                    File b = new File(new File(this.dir(), "regen_backup"), d.getName() + "-" + System.currentTimeMillis());
                    b.getParentFile().mkdirs();
                    java.nio.file.Files.move(d.toPath(), b.toPath());
                }
                this.about = (id == 5 ? "Nether" : "End") + " will be made again.";
            } catch (Exception e) {
                this.error = "Couldn't regenerate (" + e.getMessage() + ").";
            }
        }
        this.mc.displayGuiScreen(this);
        this.refresh();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        this.name.textboxKeyTyped(c, key);
        this.text = this.name.getText();
        this.refresh();
        if (key == 28 || key == 156) {
            this.actionPerformed(this.save);
        }
    }

    @Override
    protected void mouseClicked(int mx, int my, int b) {
        super.mouseClicked(mx, my, b);
        this.name.mouseClicked(mx, my, b);
    }

    @Override
    public void drawScreen(int mx, int my, float part) {
        this.drawDefaultBackground();
        int x = this.width / 2, y = Math.max(36, this.height / 2 - 88);
        this.drawCenteredString(this.fontRenderer, "Edit World", x, 20, 0xFFFFFF);
        this.drawString(this.fontRenderer, I18n.getString("selectWorld.enterName"), x - 100, y, 0xA0A0A0);
        this.name.drawTextBox();
        String line = this.error != null ? this.error : this.about;
        int lw = this.fontRenderer.getStringWidth(line) / 2 + 6;
        drawRect(x - lw, y + 138, x + lw, y + 154, 0x90000000); // a dark strip so the line reads over any background
        this.drawCenteredString(this.fontRenderer, line, x, y + 142, this.error != null ? 0xFF6060 : 0xA0A0A0);
        super.drawScreen(mx, my, part);
    }
}

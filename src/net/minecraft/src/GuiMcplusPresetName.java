package net.minecraft.src;

import org.lwjgl.input.Keyboard;

/** mcplus: the name for a Game Rules preset of the player's own. */
public class GuiMcplusPresetName extends GuiScreen {
    private final GuiMcplusGameRules rules;
    private String name;
    private GuiTextField field;

    GuiMcplusPresetName(GuiMcplusGameRules rules, String name) {
        this.rules = rules;
        this.name = name;
    }

    @Override
    public void updateScreen() {
        this.field.updateCursorCounter();
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();
        boolean lce = McplusConsoleUi.lce();
        int y = McplusConsoleUi.renameTop(this.height);
        this.buttonList.add(new GuiButton(0, this.width / 2 - 100, lce ? y + 82 : this.height / 4 + 108, ""));
        this.buttonList.add(new GuiButton(1, this.width / 2 - 100, lce ? y + 106 : this.height / 4 + 132, I18n.getString("gui.cancel")));
        this.field = new GuiTextField(this.fontRenderer, this.width / 2 - 100, lce ? y + 42 : 60, 200, 20);
        this.field.setMaxStringLength(McplusRulePresets.NAME);
        this.field.setFocused(true);
        this.field.setText(this.name);
        this.changed();
    }

    private void changed() {
        this.name = this.field.getText();
        String n = this.name.trim();
        GuiButton save = (GuiButton) this.buttonList.get(0);
        save.enabled = !n.isEmpty() && !GuiMcplusGameRules.builtIn(n);
        save.displayString = !n.isEmpty() && !save.enabled ? "That name is taken" : McplusRulePresets.find(this.rules.own(), n) >= 0 ? "Replace Preset" : "Save Preset";
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.enabled) {
            if (b.id == 0) {
                this.rules.savePreset(this.name.trim());
            }
            this.mc.displayGuiScreen(this.rules);
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.rules);
            return;
        }
        this.field.textboxKeyTyped(c, key);
        this.changed();
        if (key == 28 || key == 156) {
            this.actionPerformed((GuiButton) this.buttonList.get(0));
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        this.field.mouseClicked(x, y, button);
    }

    @Override
    boolean mcplusOwnsBottom() {
        return McplusConsoleUi.lce();
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        if (McplusConsoleUi.lce()) {
            McplusConsoleUi.renameWindow(this.fontRenderer, this.width, this.height, "Save Preset", "Preset Name");
        } else {
            this.drawCenteredString(this.fontRenderer, "Save Preset", this.width / 2, 20, 0xFFFFFF);
            this.drawString(this.fontRenderer, "Preset Name", this.width / 2 - 100, 47, 0xA0A0A0);
        }
        this.field.drawTextBox();
        super.drawScreen(mx, my, partial);
    }
}

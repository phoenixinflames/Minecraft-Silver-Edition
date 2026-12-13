package net.minecraft.src;

import org.lwjgl.input.Keyboard;

/** mcplus: World Sync: the name other devices see for this one (empty = the computer's own name). */
public class GuiMcplusSyncRename extends GuiScreen {
    private static final int W = 260;
    private final GuiScreen back;
    private GuiTextField field;
    private int py;

    public GuiMcplusSyncRename(GuiScreen back) {
        this.back = back;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();
        this.py = (this.height - 100) / 2;
        String old = this.field == null ? McplusSyncUi.myName() : this.field.getText();
        this.field = new GuiTextField(this.fontRenderer, this.width / 2 - 110, this.py + 32, 220, 20);
        this.field.setMaxStringLength(32);
        this.field.setText(old);
        this.field.setFocused(true);
        this.buttonList.add(new GuiButton(0, this.width / 2 - 114, this.py + 66, 110, 20, "Save"));
        this.buttonList.add(new GuiButton(200, this.width / 2 + 4, this.py + 66, 110, 20, I18n.getString("gui.cancel")));
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        this.field.updateCursorCounter();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 0) {
            String n = this.field.getText().trim();
            // the computer's own name, typed back in, means "no name of my own"
            McplusOptions.deviceName = n.equals(McplusWorldSync.deviceName()) ? "" : n;
            McplusOptions.save();
            McplusSyncUi.renamed();
        }
        this.mc.displayGuiScreen(this.back);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.mc.displayGuiScreen(this.back);
        } else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            this.actionPerformed((GuiButton) this.buttonList.get(0));
        } else {
            this.field.textboxKeyTyped(c, key);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        this.field.mouseClicked(x, y, button);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusConsoleUi.background(this);
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, 100);
        String title = "Name of This Device";
        McplusConsoleUi.centred(this.fontRenderer, title, px, W, this.py + 10, McplusConsoleUi.TEXT);
        String hint = "What your other devices call this one.";
        McplusConsoleUi.centred(this.fontRenderer, hint, px, W, this.py + 20, 0x606060);
        this.field.drawTextBox();
        super.drawScreen(mx, my, partial);
    }
}

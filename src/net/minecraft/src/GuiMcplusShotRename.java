package net.minecraft.src;

import java.io.File;
import org.lwjgl.input.Keyboard;

/** mcplus: renaming a screenshot (like Rename World). Controller: Y types with the on-screen keyboard. */
public class GuiMcplusShotRename extends GuiScreen {
    private final GuiScreen parent;
    private final File file;
    private GuiTextField box;
    private GuiButton ok;
    private String problem;

    public GuiMcplusShotRename(GuiScreen parent, File file) {
        this.parent = parent;
        this.file = file;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();
        boolean lce = McplusConsoleUi.lce();
        int y0 = McplusConsoleUi.renameTop(this.height); // LCE: one centred window holds it all
        this.buttonList.add(this.ok = new GuiButton(0, this.width / 2 - 100, lce ? y0 + 82 : this.height / 4 + 96 + 12, "Rename"));
        this.buttonList.add(new GuiButton(1, this.width / 2 - 100, lce ? y0 + 106 : this.height / 4 + 120 + 12, I18n.getString("gui.cancel")));
        String old = this.box != null ? this.box.getText() : McplusShots.base(this.file);
        this.box = new GuiTextField(this.fontRenderer, this.width / 2 - 100, lce ? y0 + 42 : 60, 200, 20);
        this.box.setMaxStringLength(120);
        this.box.setFocused(true);
        this.box.setText(old);
        this.check();
    }

    private void check() {
        this.problem = McplusShots.badName(this.file, this.box.getText());
        this.ok.enabled = this.problem == null;
    }

    @Override
    public void updateScreen() {
        this.box.updateCursorCounter();
        this.check();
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
        if (b.id == 1) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id == 0) {
            File to = this.box.getText().trim().equals(McplusShots.base(this.file)) ? this.file : McplusShots.rename(this.file, this.box.getText());
            this.mc.displayGuiScreen(this.parent);
            if (this.parent instanceof GuiMcplusShots) {
                ((GuiMcplusShots) this.parent).renamed(to);
            } else if (this.parent instanceof GuiMcplusShotView) {
                ((GuiMcplusShotView) this.parent).renamed(to);
            }
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        this.box.textboxKeyTyped(c, key);
        this.check();
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
            this.actionPerformed(this.ok);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        this.box.mouseClicked(x, y, button);
    }

    @Override
    boolean mcplusOwnsBottom() {
        return McplusConsoleUi.lce(); // LCE: Cancel stays in the window
    }

    @Override
    Object[] mcplusPrompts() {
        return new Object[] {McplusController.A, "Select", McplusController.B, "Cancel", McplusController.Y, "Keyboard"};
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        boolean lce = McplusConsoleUi.lce();
        boolean bad = this.problem != null && !this.box.getText().trim().isEmpty();
        if (lce) {
            // Menu Style LCE: a centred console window, so it reads over the panorama
            McplusConsoleUi.renameWindow(this.fontRenderer, this.width, this.height, "Rename Screenshot", "Screenshot name");
        } else {
            this.drawCenteredString(this.fontRenderer, "Rename Screenshot", this.width / 2, 20, 0xFFFFFF);
            this.drawString(this.fontRenderer, "Screenshot name", this.width / 2 - 100, 47, 0xA0A0A0);
        }
        this.box.drawTextBox();
        if (bad) {
            if (lce) {
                McplusConsoleUi.centred(this.fontRenderer, this.problem, this.width / 2 - 100, 200, McplusConsoleUi.renameTop(this.height) + 67, 0xB02020);
            } else {
                this.drawCenteredString(this.fontRenderer, this.problem, this.width / 2, 86, 0xFF7070);
            }
        }
        super.drawScreen(mx, my, partial);
    }
}

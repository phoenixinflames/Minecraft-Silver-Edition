package net.minecraft.src;

/** mcplus: asks before updating (or reinstalling), shows the download, then offers to close the game to finish. */
class GuiMcplusUpdate extends GuiScreen {
    private final GuiScreen parent;
    private McplusUpdater.Install shown;

    GuiMcplusUpdate(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.shown = McplusUpdater.install;
        int y = this.height / 2 + 20;
        switch (this.shown) {
            case NONE:
                this.buttonList.add(new GuiButton(1, this.width / 2 - 154, y, 150, 20, McplusUpdater.state == McplusUpdater.State.NEWER ? "Update" : "Reinstall"));
                this.buttonList.add(new GuiButton(0, this.width / 2 + 4, y, 150, 20, I18n.getString("gui.cancel")));
                break;
            case READY:
                this.buttonList.add(new GuiButton(2, this.width / 2 - 154, y, 150, 20, "Close Game and Install"));
                this.buttonList.add(new GuiButton(0, this.width / 2 + 4, y, 150, 20, "Later"));
                break;
            case FAILED:
                this.buttonList.add(new GuiButton(3, this.width / 2 - 154, y, 150, 20, "Try Again"));
                this.buttonList.add(new GuiButton(0, this.width / 2 + 4, y, 150, 20, I18n.getString("gui.back")));
                break;
            default:
                break;
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 0) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id == 1 || b.id == 3) {
            McplusUpdater.install = McplusUpdater.Install.NONE;
            McplusUpdater.startInstall(this.mc);
        } else if (b.id == 2) {
            this.mc.shutdown();
        }
    }

    @Override
    public void updateScreen() {
        if (McplusUpdater.install != this.shown) {
            this.initGui();
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        this.drawDefaultBackground();
        String v = McplusUpdater.latest;
        int y = this.height / 2 - 40;
        switch (this.shown) {
            case NONE:
                if (McplusUpdater.state == McplusUpdater.State.NEWER) {
                    this.drawCenteredString(this.fontRenderer, "Update to Minecraft SE " + v + "?", this.width / 2, y, 0xFFFFFF);
                } else {
                    this.drawCenteredString(this.fontRenderer, "Reinstall the game from the latest release (" + v + ")?", this.width / 2, y, 0xFFFFFF);
                }
                this.drawCenteredString(this.fontRenderer, "Your worlds, settings and resource packs are kept.", this.width / 2, y + 16, 0xA0A0A0);
                this.drawCenteredString(this.fontRenderer, "It finishes installing when the game closes.", this.width / 2, y + 28, 0xA0A0A0);
                break;
            case DOWNLOADING: {
                this.drawCenteredString(this.fontRenderer, "Downloading Minecraft SE " + v + "...", this.width / 2, y, 0xFFFFFF);
                int w = 200;
                int x = this.width / 2 - w / 2;
                drawRect(x - 1, y + 19, x + w + 1, y + 29, 0xFF000000);
                drawRect(x, y + 20, x + (int) (w * McplusUpdater.progress), y + 28, 0xFF55E055);
                this.drawCenteredString(this.fontRenderer, (int) (McplusUpdater.progress * 100.0F) + "%", this.width / 2, y + 34, 0xA0A0A0);
                break;
            }
            case READY:
                this.drawCenteredString(this.fontRenderer, "Minecraft SE " + v + " is downloaded.", this.width / 2, y, 0xFFFFFF);
                this.drawCenteredString(this.fontRenderer, "It installs when the game closes.", this.width / 2, y + 16, 0xA0A0A0);
                this.drawCenteredString(this.fontRenderer, "Then press Launch in Prism to play the new version.", this.width / 2, y + 28, 0xA0A0A0);
                break;
            case FAILED:
                this.drawCenteredString(this.fontRenderer, "The download didn't work.", this.width / 2, y, 0xFF8080);
                this.drawCenteredString(this.fontRenderer, String.valueOf(McplusUpdater.installError), this.width / 2, y + 16, 0xA0A0A0);
                break;
            default:
                break;
        }
        super.drawScreen(mx, my, partial);
    }
}

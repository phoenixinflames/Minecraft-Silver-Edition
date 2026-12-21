package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * mcplus: the update dialog, console style: what's new (the release's changelog from GitHub, scrollable) and
 * whether to download it; then the download, then an offer to close the game to finish.
 */
class GuiMcplusUpdate extends GuiScreen {
    private final GuiScreen parent;
    private McplusUpdater.Install shown;
    private List<String> lines = new ArrayList<String>();
    private int scroll;
    /** Where the text is drawn now, in pixels; glides to scroll * 10. */
    private float shownPx = -1.0F;
    private long lastNanos;
    private int px, py, pw, ph, boxY, boxH;

    GuiMcplusUpdate(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.shown = McplusUpdater.install;
        this.pw = Math.min(340, this.width - 20);
        boolean notes = this.shown == McplusUpdater.Install.NONE;
        this.ph = notes ? Math.min(this.height - 30, 260) : 110;
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - this.ph) / 2 - (McplusController.inUse() ? 6 : 0);
        this.boxY = this.py + 26;
        this.boxH = this.ph - 26 - 75;
        if (notes) {
            this.lines = layout(this.fontRenderer, changes(), this.pw - 24);
        }
        int y = this.py + this.ph - 28;
        int bw = (this.pw - 24) / 2;
        int x = this.px + 10;
        switch (this.shown) {
            case NONE:
                if (McplusUpdater.instance(this.mc) == null) {
                    // not run from a Prism instance: nothing to install into, so the release page instead
                    this.buttonList.add(new GuiButton(4, x, y, bw, 20, "Open Release Page"));
                } else {
                    this.buttonList.add(new GuiButton(1, x, y, bw, 20, McplusUpdater.state == McplusUpdater.State.NEWER ? "Download Update" : "Reinstall"));
                }
                this.buttonList.add(new GuiButton(200, x + bw + 4, y, bw, 20, McplusUpdater.state == McplusUpdater.State.NEWER ? "Not Now" : I18n.getString("gui.cancel")));
                break;
            case READY:
                this.buttonList.add(new GuiButton(2, x, y, bw, 20, "Close Game and Install"));
                this.buttonList.add(new GuiButton(200, x + bw + 4, y, bw, 20, "Later"));
                break;
            case FAILED:
                this.buttonList.add(new GuiButton(3, x, y, bw, 20, "Try Again"));
                this.buttonList.add(new GuiButton(200, x + bw + 4, y, bw, 20, I18n.getString("gui.back")));
                break;
            default:
                break;
        }
        this.scroll = Math.max(0, Math.min(this.scroll, this.maxScroll()));
    }

    /** The part of the changelog that is new to this version (every newer version's section), else all of it. */
    private static String changes() {
        String n = McplusUpdater.notes;
        if (n == null || n.trim().isEmpty()) {
            return "No changelog was given for this release.";
        }
        n = n.replace("\r", "");
        StringBuilder out = new StringBuilder();
        boolean keep = false, any = false;
        for (String l : n.split("\n")) {
            String t = l.trim();
            if (t.startsWith("## ") && !t.startsWith("###")) {
                String v = t.substring(3).trim().replaceFirst("^[vV]", "");
                keep = v.matches("[0-9][0-9.]*.*") && (McplusUpdater.state != McplusUpdater.State.NEWER && !any
                    || McplusUpdater.compare(v.replaceAll("[^0-9.].*", ""), System.getProperty("mcplus.update.current", mcplus.Tweaks.VERSION)) > 0);
                any |= keep;
            }
            if (keep) {
                out.append(l).append('\n');
            }
        }
        return any ? out.toString() : n;
    }

    /** Markdown to wrapped, coloured lines: version headings yellow, section headings gold, bold names white. */
    static List<String> layout(FontRenderer f, String md, int width) {
        List<String> out = new ArrayList<String>();
        List<String> paragraphs = new ArrayList<String>();
        StringBuilder cur = null;
        for (String raw : md.split("\n")) { // changes() already dropped \r
            String t = raw.trim();
            boolean bullet = t.startsWith("- ") || t.startsWith("* ");
            if (t.isEmpty() || t.startsWith("#") || bullet || cur == null) {
                if (cur != null) {
                    paragraphs.add(cur.toString());
                }
                cur = t.isEmpty() ? null : new StringBuilder(t);
                if (t.startsWith("#")) {
                    paragraphs.add(cur.toString());
                    cur = null;
                }
                if (t.isEmpty()) {
                    paragraphs.add("");
                }
            } else {
                cur.append(' ').append(t); // a wrapped line of the same point
            }
        }
        if (cur != null) {
            paragraphs.add(cur.toString());
        }
        for (String p : paragraphs) {
            if (p.startsWith("# ")) {
                continue; // "# Changelog"
            }
            if (p.isEmpty()) {
                if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) {
                    out.add("");
                }
                continue;
            }
            String text;
            String indent = "";
            if (p.startsWith("### ")) {
                text = "§6" + inline(p.substring(4), "§6");
            } else if (p.startsWith("## ")) {
                text = "§e§l" + inline(p.substring(3), "§e§l");
            } else if (p.startsWith("- ") || p.startsWith("* ")) {
                text = "§7- " + inline(p.substring(2), "§7");
                indent = "  ";
            } else {
                text = "§7" + inline(p, "§7");
            }
            List<?> wrapped = f.listFormattedStringToWidth(text, width - f.getStringWidth(indent));
            for (int i = 0; i < wrapped.size(); i++) {
                String w = (String) wrapped.get(i);
                out.add(i == 0 ? w : indent + "§7" + w);
            }
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** **bold** in white, `code` and [links](...) as plain text. */
    private static String inline(String s, String base) {
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1").replace("`", "");
        StringBuilder b = new StringBuilder();
        boolean bold = false;
        int i = 0;
        while (i < s.length()) {
            if (s.startsWith("**", i)) {
                bold = !bold;
                b.append(bold ? "§f" : "§r" + base);
                i += 2;
            } else {
                b.append(s.charAt(i++));
            }
        }
        return b.toString();
    }

    private int visibleLines() {
        return (this.boxH - 8) / 10;
    }

    private int maxScroll() {
        return Math.max(0, this.lines.size() - this.visibleLines());
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w != 0) {
            this.mcplusScroll(w > 0 ? 1 : -1);
        }
    }

    @Override
    void mcplusScroll(int notches) {
        this.scroll = Math.max(0, Math.min(this.maxScroll(), this.scroll - notches * 3));
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 200) { // up
            this.mcplusScroll(1);
        } else if (key == 208) {
            this.mcplusScroll(-1);
        } else {
            super.keyTyped(c, key);
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == 200) {
            this.mc.displayGuiScreen(this.parent);
        } else if (b.id == 1 || b.id == 3) {
            McplusUpdater.install = McplusUpdater.Install.NONE;
            McplusUpdater.startInstall(this.mc);
        } else if (b.id == 2) {
            this.mc.shutdown();
        } else if (b.id == 4) {
            org.lwjgl.Sys.openURL(McplusUpdater.PAGE);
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
        McplusConsoleUi.background(this);
        McplusConsoleUi.panel(this.px, this.py, this.pw, this.ph);
        String v = McplusUpdater.latest;
        String title;
        switch (this.shown) {
            case NONE:
                title = McplusUpdater.state == McplusUpdater.State.NEWER ? "Minecraft SE " + v + " is available"
                    : McplusUpdater.instance(this.mc) == null ? "Minecraft SE " + v + " (up to date)" : "Reinstall Minecraft SE " + v + "?";
                break;
            case DOWNLOADING:
                title = "Downloading Minecraft SE " + v;
                break;
            case READY:
                title = "Minecraft SE " + v + " is downloaded";
                break;
            default:
                title = "The download didn't work";
                break;
        }
        this.centered(title, this.py + 10);
        int bx = this.px + 8, bw = this.pw - 16;
        if (this.shown == McplusUpdater.Install.NONE) {
            McplusConsoleUi.slot(bx, this.boxY, bw, this.boxH, 0xFF2E2E2E);
            int n = this.visibleLines();
            // smooth scrolling: glide most of the way there in about a tenth of a second
            long now = System.nanoTime();
            float target = this.scroll * 10.0F;
            if (this.shownPx < 0.0F || this.lastNanos == 0L) {
                this.shownPx = target;
            } else {
                float k = 1.0F - (float) Math.exp(-(now - this.lastNanos) / 1.0E9 * 18.0);
                this.shownPx += (target - this.shownPx) * k;
                if (Math.abs(target - this.shownPx) < 0.3F) {
                    this.shownPx = target;
                }
            }
            this.lastNanos = now;
            int first = (int) (this.shownPx / 10.0F);
            float off = this.shownPx - first * 10.0F;
            double sc = this.mc.displayWidth / (double) this.width;
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor((int) (bx * sc), (int) (this.mc.displayHeight - (this.boxY + this.boxH - 2) * sc), (int) (bw * sc), (int) ((this.boxH - 4) * sc));
            GL11.glPushMatrix();
            GL11.glTranslatef(0.0F, -off, 0.0F);
            for (int i = 0; i <= n && first + i < this.lines.size(); i++) {
                this.fontRenderer.drawStringWithShadow(this.lines.get(first + i), bx + 6, this.boxY + 5 + i * 10, 0xFFFFFF);
            }
            GL11.glPopMatrix();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            int max = this.maxScroll();
            if (max > 0) { // scroll bar
                int trackY = this.boxY + 3, trackH = this.boxH - 6;
                int barH = Math.max(12, trackH * n / this.lines.size());
                int barY = trackY + (int) ((trackH - barH) * Math.min(1.0F, this.shownPx / (max * 10.0F)));
                Gui.drawRect(bx + bw - 6, trackY, bx + bw - 2, trackY + trackH, 0xFF1A1A1A);
                Gui.drawRect(bx + bw - 6, barY, bx + bw - 2, barY + barH, 0xFFA0A0A0);
            }
            String keep = McplusUpdater.instance(this.mc) == null ? "Not run from Prism: download the update on GitHub."
                : "Your worlds, settings and resource packs are kept.";
            this.fontRenderer.drawString(keep, (this.width - this.fontRenderer.getStringWidth(keep)) / 2, this.py + this.ph - 71, 0x606060);
            String redo = "If texture packs look off after updating, redownload them in Downloadable Content.";
            int ry = this.py + this.ph - 60;
            for (Object l : this.fontRenderer.listFormattedStringToWidth(redo, this.pw - 16)) {
                String t = (String) l;
                this.fontRenderer.drawString(t, (this.width - this.fontRenderer.getStringWidth(t)) / 2, ry, 0x909090);
                ry += 10;
            }
        } else {
            int y = this.py + 30;
            switch (this.shown) {
                case DOWNLOADING: {
                    McplusConsoleUi.slot(bx + 20, y + 6, bw - 40, 14, 0xFF2E2E2E);
                    int w = (int) ((bw - 44) * McplusUpdater.progress);
                    Gui.drawRect(bx + 22, y + 8, bx + 22 + w, y + 18, 0xFF55C855);
                    String pc = (int) (McplusUpdater.progress * 100.0F) + "%";
                    this.centered(pc, y + 28);
                    break;
                }
                case READY:
                    this.centered("It installs when the game closes. Then press", y + 4);
                    this.centered("Launch in Prism to play the new version.", y + 16);
                    break;
                default:
                    for (Object o : this.fontRenderer.listFormattedStringToWidth(String.valueOf(McplusUpdater.installError), bw - 20)) {
                        this.centered((String) o, y + 4);
                        y += 12;
                    }
                    break;
            }
        }
        super.drawScreen(mx, my, partial);
        if (McplusController.inUse()) {
            McplusController.drawPromptsFit(this.mc, this.width / 2, this.py + this.ph + 5, this.width, this.height,
                McplusController.A, "Select", McplusController.B, "Back");
        }
    }

    private void centered(String s, int y) {
        this.fontRenderer.drawString(s, (this.width - this.fontRenderer.getStringWidth(s)) / 2, y, McplusConsoleUi.TEXT);
    }
}

package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * mcplus: a World Sync question in a console panel: some lines and two answers (Esc / B = the second). "No"
 * goes back to `back` by itself; on "yes" the answer decides what to show next.
 */
public class GuiMcplusSyncAsk extends GuiScreen {
    private static final int W = 300;
    final GuiScreen back;
    private final String title;
    private final String[] lines;
    private final String yes;
    private final String no;
    private final Consumer<Boolean> answer;
    private final List<String> wrapped = new ArrayList<String>();
    private boolean answered;
    private int py;
    private int ph;

    public GuiMcplusSyncAsk(GuiScreen back, String title, String[] lines, String yes, String no, Consumer<Boolean> answer) {
        this.back = back;
        this.title = title;
        this.lines = lines;
        this.yes = yes;
        this.no = no;
        this.answer = answer;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.wrapped.clear();
        for (String l : this.lines) {
            if (l.isEmpty()) {
                this.wrapped.add("");
            } else {
                for (Object o : this.fontRenderer.listFormattedStringToWidth(l, W - 24)) {
                    this.wrapped.add((String) o);
                }
            }
        }
        this.ph = 30 + this.wrapped.size() * 10 + 36;
        this.py = Math.max(4, (this.height - this.ph) / 2);
        int bx = this.width / 2;
        int by = this.py + this.ph - 30;
        this.buttonList.add(new GuiButton(0, bx - 134, by, 130, 20, this.yes));
        this.buttonList.add(new GuiButton(200, bx + 4, by, 130, 20, this.no));
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        this.answer(b.id == 0);
    }

    private void answer(boolean yes) {
        if (!this.answered) {
            this.answered = true;
            this.answer.accept(yes);
            if (!yes) {
                this.mc.displayGuiScreen(this.back);
            }
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == 1) {
            this.answer(false);
        }
    }

    @Override
    public void onGuiClosed() {
        // replaced by another screen without an answer: counts as no
        if (!this.answered) {
            this.answered = true;
            this.answer.accept(false);
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        McplusConsoleUi.background(this);
        int px = (this.width - W) / 2;
        McplusConsoleUi.panel(px, this.py, W, this.ph);
        McplusConsoleUi.centred(this.fontRenderer, this.title, px, W, this.py + 10, McplusConsoleUi.TEXT);
        for (int i = 0; i < this.wrapped.size(); i++) {
            this.fontRenderer.drawString(this.wrapped.get(i), px + 12, this.py + 26 + i * 10, McplusConsoleUi.TEXT);
        }
        super.drawScreen(mx, my, partial);
    }
}

package net.minecraft.src;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** mcplus: one entry on an options page (cycle button, slider, sub-page link or vanilla option). */
public abstract class McplusOption {
    public final String label;
    public final String[] help;

    protected McplusOption(String label, String... help) {
        this.label = label;
        this.help = help;
    }

    /** Starts a new row (two-column pages): the settings above and the links below stay in their own groups. */
    public boolean newRow;

    public McplusOption newRow() {
        this.newRow = true;
        return this;
    }

    /** Takes a whole row on its page. */
    public boolean wide;

    public McplusOption wide() {
        this.wide = true;
        return this;
    }

    /** A slider with this many steps: the D-pad moves it one step (else a quarter). */
    public int steps;

    public McplusOption steps(int n) {
        this.steps = n;
        return this;
    }

    public boolean isSlider() {
        return false;
    }

    /** Text shown on the button. */
    public abstract String text(Minecraft mc);

    /** Button clicked: dir +1 (left click) or -1 (right click). */
    public void click(Minecraft mc, GuiScreen screen, int dir) {}

    public float getSlider(Minecraft mc) {
        return 0.0F;
    }

    public void setSlider(Minecraft mc, float v) {}

    /** Called when a slider is released (for settings that are expensive to apply while dragging). */
    public void sliderReleased(Minecraft mc) {}

    // ---------------------------------------------------------------- factories

    public static McplusOption cycle(String label, String[] names, IntSupplier get, IntConsumer set, Runnable after, String... help) {
        return new McplusOption(label, help) {
            @Override
            public String text(Minecraft mc) {
                int v = get.getAsInt();
                return label + ": " + (v >= 0 && v < names.length ? names[v] : String.valueOf(v));
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                set.accept(((get.getAsInt() + dir) % names.length + names.length) % names.length);
                if (after != null) {
                    after.run();
                }
            }
        };
    }

    public static McplusOption toggle(String label, BooleanSupplier get, Consumer<Boolean> set, Runnable after, String... help) {
        return new McplusOption(label, help) {
            @Override
            public String text(Minecraft mc) {
                return label + ": " + (get.getAsBoolean() ? "ON" : "OFF");
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                set.accept(!get.getAsBoolean());
                if (after != null) {
                    after.run();
                }
            }
        };
    }

    public static McplusOption slider(String label, Supplier<Float> get, Consumer<Float> set, Supplier<String> value, Runnable released, String... help) {
        return new McplusOption(label, help) {
            @Override
            public boolean isSlider() {
                return true;
            }

            @Override
            public String text(Minecraft mc) {
                return label + ": " + value.get();
            }

            @Override
            public float getSlider(Minecraft mc) {
                return get.get();
            }

            @Override
            public void setSlider(Minecraft mc, float v) {
                set.accept(v);
            }

            @Override
            public void sliderReleased(Minecraft mc) {
                if (released != null) {
                    released.run();
                }
            }
        };
    }

    /** For page links: opens the page (the options search looks inside it when searchInside). */
    public Function<GuiScreen, GuiScreen> pageOpen;
    public boolean searchInside;

    /** A link to another options page (one built on GuiMcplusOptions: the options search looks inside it). */
    public static McplusOption page(String label, Function<GuiScreen, GuiScreen> open, String... help) {
        McplusOption o = screen(label, open, help);
        o.searchInside = true;
        return o;
    }

    /** A link to any other screen (controls, language...). */
    public static McplusOption screen(String label, Function<GuiScreen, GuiScreen> open, String... help) {
        McplusOption o = new McplusOption(label, help) {
            @Override
            public String text(Minecraft mc) {
                return label;
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                mc.gameSettings.saveOptions();
                mc.displayGuiScreen(open.apply(screen));
            }
        };
        o.pageOpen = open;
        return o;
    }

    /** Wraps a vanilla option so it can sit on our pages. */
    public static McplusOption vanilla(EnumOptions opt, String... help) {
        return new McplusOption(I18n.getString(opt.getEnumString()), help) {
            @Override
            public boolean isSlider() {
                return opt.getEnumFloat();
            }

            @Override
            public String text(Minecraft mc) {
                return mc.gameSettings.getKeyBinding(opt);
            }

            @Override
            public void click(Minecraft mc, GuiScreen screen, int dir) {
                // vanilla cycle options only go forward; step (n-1) times for "back" where that is cheap
                mc.gameSettings.setOptionValue(opt, 1);
            }

            @Override
            public float getSlider(Minecraft mc) {
                return mc.gameSettings.getOptionFloatValue(opt);
            }

            @Override
            public void setSlider(Minecraft mc, float v) {
                mc.gameSettings.setOptionFloatValue(opt, v);
            }
        };
    }
}

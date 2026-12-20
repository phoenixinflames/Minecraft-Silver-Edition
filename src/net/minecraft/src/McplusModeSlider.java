package net.minecraft.src;

/** mcplus: a game mode (or any short list) as a slider with its name on it. */
final class McplusModeSlider extends McplusStepSlider {
    /** The game modes as every slider shows them, left to right, and their numbers in the game. */
    static final String[] MODES = {"Survival", "Adventure", "Spectator", "Creative"};
    private static final int[] IDS = {0, 2, 3, 1};

    /** The game mode at a place on the slider. */
    static int mode(int place) {
        return IDS[place];
    }

    /** A game mode's place on the slider; -1 for none. */
    static int place(int mode) {
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i] == mode) {
                return i;
            }
        }
        return -1;
    }

    private final String prefix;
    private final String[] names;
    private final java.util.function.IntSupplier get;
    private final java.util.function.IntConsumer set;

    McplusModeSlider(int id, int x, int y, int w, String prefix, String[] names, java.util.function.IntSupplier get, java.util.function.IntConsumer set) {
        super(id, x, y, w);
        this.prefix = prefix;
        this.names = names;
        this.get = get;
        this.set = set;
        this.refresh();
    }

    void refresh() {
        this.displayString = this.prefix + this.names[Math.max(0, Math.min(this.names.length - 1, this.get.getAsInt()))];
    }

    @Override
    int choices() {
        return this.names.length;
    }

    @Override
    int index() {
        return this.get.getAsInt();
    }

    @Override
    void select(int i) {
        this.set.accept(i);
        this.refresh();
    }
}

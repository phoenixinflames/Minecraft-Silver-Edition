package net.minecraft.src;

/**
 * mcplus: the Minecart Speed rule (minecartSpeed, 1 to 4 in steps of 0.25). A cart on rails runs its rail step that
 * many times a tick (EntityMinecart.onUpdate), each step no longer than vanilla's, so it follows corners, slopes and
 * detector rails as usual and only goes faster. Set on Create World's Game Rules screen or with /gamerule.
 */
final class McplusCartSpeed {
    static final String RULE = "minecartSpeed";
    static final float MAX = 4.0F;
    static final String HELP = "How fast minecarts go on rails (1x is normal).";
    private static final String[] STEPS = new String[Math.round((MAX - 1.0F) * 4.0F) + 1];

    static {
        for (int i = 0; i < STEPS.length; i++) {
            STEPS[i] = text(value(i));
        }
    }

    private static String lastText;
    private static float lastValue = 1.0F;

    private McplusCartSpeed() {}

    /** A rule value as a speed: 1 to 4, on a quarter step. */
    static float parse(String s) {
        float v;
        try {
            v = Float.parseFloat(s.trim());
        } catch (Exception e) {
            return 1.0F;
        }
        if (!(v >= 1.0F)) {
            return 1.0F;
        }
        return Math.round(Math.min(MAX, v) * 4.0F) / 4.0F;
    }

    /** Every slider step as a rule value: "1", "1.25" ... "4". */
    static String[] steps() {
        return STEPS.clone();
    }

    static int stepCount() {
        return STEPS.length;
    }

    /** Slider step i as a speed, and back. */
    static float value(int i) {
        return 1.0F + i / 4.0F;
    }

    static int index(float v) {
        return Math.round((v - 1.0F) * 4.0F);
    }

    /** A speed as a rule value: "1.25", "2". */
    static String text(float v) {
        return v == (int) v ? String.valueOf((int) v) : String.valueOf(v);
    }

    /** "1.25x", "2x". */
    static String label(float v) {
        return text(v) + "x";
    }

    /** The speed in this (server) world; parsed again only when the rule's text changes. */
    static float of(World w) {
        String t = w.getGameRules().getGameRuleStringValue(RULE);
        if (t != lastText) {
            lastValue = parse(t);
            lastText = t;
        }
        return lastValue;
    }
}

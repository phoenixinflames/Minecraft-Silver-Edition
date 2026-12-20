package net.minecraft.src;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * mcplus: world rules beyond vanilla's, kept as game rules in the world (so /gamerule changes them too).
 * betaFood: food heals at once like Beta, stacks to 4 and there's no hunger bar. noSprinting: no sprinting.
 */
final class McplusCheats {
    static final String BETA_FOOD = "betaFood";
    static final String NO_SPRINTING = "noSprinting";
    static final String NO_XP = "noExperience";
    static final String NO_BLOCKING = "noBlocking";
    static final String NO_VILLAGES = "noVillages";

    /** Rules picked on Create World, put on the new world when its server starts (then cleared). */
    static Map<String, String> pending;

    private McplusCheats() {}

    /** The rules of the world played here (single player / LAN host, or a server's own side); null on others' servers. */
    private static GameRules rules() {
        net.minecraft.server.MinecraftServer s = net.minecraft.server.MinecraftServer.getServer();
        if (s != null && s.worldServers != null && s.worldServers.length > 0 && s.worldServers[0] != null) {
            return s.worldServers[0].getGameRules();
        }
        return null;
    }

    /** Answers kept until the world or a rule changes: the HUD and every tick ask several times. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> known = new java.util.concurrent.ConcurrentHashMap<String, Boolean>();
    private static volatile GameRules knownFor;
    private static volatile int knownAt = -1;

    static boolean on(String rule) {
        GameRules r = rules();
        if (r == null) {
            return false;
        }
        if (r != knownFor || GameRules.mcplusChanges != knownAt) {
            known.clear();
            knownFor = r;
            knownAt = GameRules.mcplusChanges;
        }
        Boolean v = known.get(rule);
        if (v == null) {
            v = r.getGameRuleBooleanValue(rule);
            known.put(rule, v);
        }
        return v;
    }

    static boolean betaFood() {
        return on(BETA_FOOD);
    }

    static boolean noBlocking() {
        return on(NO_BLOCKING);
    }

    static boolean noVillages() {
        return on(NO_VILLAGES);
    }

    static boolean noXp() {
        return on(NO_XP);
    }

    static boolean noSprinting() {
        return on(NO_SPRINTING);
    }

    /** Called once the new world exists. */
    static void applyPending(GameRules r) {
        if (pending == null) {
            return;
        }
        for (Map.Entry<String, String> e : pending.entrySet()) {
            r.setOrCreateGameRule(e.getKey(), e.getValue());
        }
        pending = null;
    }

    /** A fresh set of the rules a new world starts with. */
    static Map<String, String> defaults() {
        GameRules g = new GameRules();
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String k : g.getRules()) {
            m.put(k, g.getGameRuleStringValue(k));
        }
        return m;
    }
}

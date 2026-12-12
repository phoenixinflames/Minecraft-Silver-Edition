package mcplus;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Shared switches and constants for the mcplus enhancements. */
public final class Tweaks {
    /** This build's version, shown on the title screen; tools/make_prism.py uses it when no version is given. */
    public static final String VERSION = "1.3";

    /** Commands the owner of an integrated (LAN / e4mc) server may always use, even without cheats. */
    public static final Set<String> HOST_COMMANDS = new HashSet<String>(Arrays.asList(
        "kick", "ban", "ban-ip", "pardon", "pardon-ip", "banlist", "list", "e4mc",
        "op", "deop", "gamemode")); // the Players menu's host options, like the console editions

    private Tweaks() {}
}

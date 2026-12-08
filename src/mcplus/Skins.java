package mcplus;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The old skin server (skins.minecraft.net) used by 1.6.4 no longer exists, so
 * every player is Steve. This looks the name up through Mojang's current API
 * and returns the real skin/cape texture URL instead. Runs on the download thread.
 */
public final class Skins {
    private static final String SKIN_PREFIX = "http://skins.minecraft.net/MinecraftSkins/";
    private static final String CAPE_PREFIX = "http://skins.minecraft.net/MinecraftCloaks/";
    /** name (lower case) -> {skinUrl, capeUrl}; empty strings when the player has none. */
    private static final Map<String, String[]> cache = new ConcurrentHashMap<String, String[]>();

    private Skins() {}

    /** Returns the URL to download, or null if there is nothing to download. */
    public static String resolve(String url) {
        boolean skin = url.startsWith(SKIN_PREFIX);
        if (!skin && !url.startsWith(CAPE_PREFIX)) {
            return url;
        }
        String name = url.substring((skin ? SKIN_PREFIX : CAPE_PREFIX).length());
        if (name.endsWith(".png")) {
            name = name.substring(0, name.length() - 4);
        }
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            return null;
        }
        String[] t = lookup(name);
        String r = skin ? t[0] : t[1];
        return r.isEmpty() ? null : r;
    }

    private static synchronized String[] lookup(String name) {
        String key = name.toLowerCase(java.util.Locale.ROOT);
        String[] cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        String[] result = {"", ""};
        try {
            JsonElement idJson = get("https://api.mojang.com/users/profiles/minecraft/" + name);
            if (idJson != null && idJson.isJsonObject() && idJson.getAsJsonObject().has("id")) {
                String id = idJson.getAsJsonObject().get("id").getAsString();
                JsonElement prof = get("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
                if (prof != null && prof.isJsonObject() && prof.getAsJsonObject().has("properties")) {
                    JsonArray props = prof.getAsJsonObject().getAsJsonArray("properties");
                    for (JsonElement p : props) {
                        JsonObject o = p.getAsJsonObject();
                        if (!"textures".equals(o.get("name").getAsString())) {
                            continue;
                        }
                        String decoded = new String(Base64.getDecoder().decode(o.get("value").getAsString()), StandardCharsets.UTF_8);
                        JsonObject tex = new JsonParser().parse(decoded).getAsJsonObject().getAsJsonObject("textures");
                        if (tex != null) {
                            if (tex.has("SKIN")) {
                                result[0] = tex.getAsJsonObject("SKIN").get("url").getAsString();
                            }
                            if (tex.has("CAPE")) {
                                result[1] = tex.getAsJsonObject("CAPE").get("url").getAsString();
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("[mcplus] skin lookup for " + name + " failed: " + e);
            return result; // not cached, so it is retried next time the player is seen
        }
        cache.put(key, result);
        return result;
    }

    private static JsonElement get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "mcplus (Minecraft 1.6.4)");
        try {
            if (c.getResponseCode() != 200) {
                return null; // 204/404: no such account
            }
            try (InputStream in = c.getInputStream()) {
                return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } finally {
            c.disconnect();
        }
    }
}

package com.ootruffle.rewardclaim;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Talks to rewards.hypixel.net the same way the website does:
 * GET /claim-reward/{id} returns a page with the cards embedded as
 * {@code window.appData = '<json>'} and a CSRF token as
 * {@code window.securityToken}; picking a card is
 * POST /claim-reward/claim?option=N&id=..&activeAd=..&_csrf=..&watchedFallback=..
 * with the cookies from that GET.
 */
public final class RewardSite {

    private static final String BASE = "https://rewards.hypixel.net/claim-reward/";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";

    private static final Pattern APP_DATA = Pattern.compile("window\\.appData\\s*=\\s*'(.*?)';\\s*$", Pattern.MULTILINE);
    private static final Pattern SECURITY_TOKEN = Pattern.compile("window\\.securityToken\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern I18N = Pattern.compile("window\\.i18n\\s*=\\s*(\\{.*?\\});", Pattern.DOTALL);

    /** What the page told us. Either {@link #error} is set, or the rest is. */
    public static final class Page {
        public final String id;
        public final List<Reward> rewards;
        public final String error;
        public final int streak;
        public final int highScore;
        /** Milliseconds the website would make you watch an ad for before the cards show. 0 if skippable. */
        public final long adWaitMillis;
        final String securityToken;
        final String activeAd;

        Page(String id, List<Reward> rewards, String error, int streak, int highScore, long adWaitMillis,
             String securityToken, String activeAd) {
            this.id = id;
            this.rewards = rewards;
            this.error = error;
            this.streak = streak;
            this.highScore = highScore;
            this.adWaitMillis = adWaitMillis;
            this.securityToken = securityToken;
            this.activeAd = activeAd;
        }

        static Page error(String id, String message) {
            return new Page(id, Collections.emptyList(), message, -1, -1, 0, null, "0");
        }
    }

    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public static String pageUrl(String id) {
        return BASE + id;
    }

    public CompletableFuture<Page> load(String id) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(pageUrl(id)))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html")
                .GET()
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() / 100 != 2) {
                        return Page.error(id, "Rewards site returned HTTP " + response.statusCode() + ".");
                    }
                    return parse(id, response.body());
                })
                .exceptionally(t -> Page.error(id, "Couldn't reach the rewards site: " + rootMessage(t)));
    }

    /** Completes with null on success, or an error message. */
    public CompletableFuture<String> claim(Page page, int option) {
        String url = BASE + "claim"
                + "?option=" + option
                + "&id=" + enc(page.id)
                // Skipping the ad: send no ad, like the website does once it has been watched or skipped.
                + "&activeAd=" + enc(RewardClaimConfig.INSTANCE.skipAdWait ? "0" : page.activeAd)
                + "&_csrf=" + enc(page.securityToken)
                + "&watchedFallback=false";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", USER_AGENT)
                .header("Origin", "https://rewards.hypixel.net")
                .header("Referer", pageUrl(page.id))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> response.statusCode() / 100 == 2
                        ? null
                        : "Claim failed (HTTP " + response.statusCode() + "). Try opening it in your browser.")
                .exceptionally(t -> "Claim failed: " + rootMessage(t));
    }

    static Page parse(String id, String html) {
        Matcher appDataMatch = APP_DATA.matcher(html);
        if (!appDataMatch.find()) {
            return Page.error(id, "Couldn't read the rewards page (Hypixel may have changed it).");
        }
        JsonObject data;
        try {
            data = new JsonParser().parse(unescapeJs(appDataMatch.group(1))).getAsJsonObject();
        } catch (Exception e) {
            return Page.error(id, "Couldn't read the reward data.");
        }

        Map<String, String> i18n = parseI18n(html);

        if (data.has("error")) {
            return Page.error(id, data.get("error").getAsString());
        }

        Matcher tokenMatch = SECURITY_TOKEN.matcher(html);
        if (!tokenMatch.find()) {
            return Page.error(id, "Rewards page had no security token.");
        }

        List<Reward> rewards = new ArrayList<>();
        if (data.has("rewards") && data.get("rewards").isJsonArray()) {
            for (JsonElement element : data.getAsJsonArray("rewards")) {
                if (element.isJsonObject()) {
                    rewards.add(Reward.parse(element.getAsJsonObject(), i18n));
                }
            }
        }
        if (rewards.isEmpty()) {
            return Page.error(id, "This reward has no cards to pick from.");
        }

        int streak = -1;
        int highScore = -1;
        if (data.has("dailyStreak") && data.get("dailyStreak").isJsonObject()) {
            JsonObject daily = data.getAsJsonObject("dailyStreak");
            streak = intOf(daily, "score", intOf(daily, "value", -1));
            highScore = intOf(daily, "highScore", -1);
        }

        // Accounts without a rank have to sit through an ad on the website
        // before they can pick; wait the same amount of time here.
        long adWait = 0;
        boolean skippable = data.has("skippable") && data.get("skippable").getAsBoolean();
        if (!skippable && data.has("ad") && data.get("ad").isJsonObject()) {
            long duration = intOf(data.getAsJsonObject("ad"), "duration", 0);
            adWait = duration > 1000 ? duration : duration * 1000L; // seconds or ms
            adWait = Math.max(0, Math.min(adWait, 120_000L));
        }

        String activeAd = data.has("activeAd") ? data.get("activeAd").getAsString() : "0";

        return new Page(id, rewards, null, streak, highScore, adWait, tokenMatch.group(1), activeAd);
    }

    // ---- Test data for /rewardclaim test (no network) ----

    private static final String[] DEMO_REWARDS = {
            "{\"reward\":\"coins\",\"gameType\":\"SKYWARS\",\"rarity\":\"COMMON\",\"amount\":2500}",
            "{\"reward\":\"tokens\",\"gameType\":\"BEDWARS\",\"rarity\":\"RARE\",\"amount\":1500}",
            "{\"reward\":\"experience\",\"rarity\":\"COMMON\",\"amount\":12000}",
            "{\"reward\":\"dust\",\"rarity\":\"RARE\",\"amount\":25}",
            "{\"reward\":\"souls\",\"rarity\":\"EPIC\",\"amount\":50}",
            "{\"reward\":\"mystery_box\",\"rarity\":\"EPIC\",\"amount\":1,\"intlist\":[3,4]}",
            "{\"reward\":\"adsense_token\",\"rarity\":\"LEGENDARY\",\"amount\":1}",
            "{\"reward\":\"housing_package\",\"rarity\":\"EPIC\",\"package\":\"specialoccasion_reward_card_skull_pot_o'_gold\"}",
            "{\"reward\":\"add_vanity\",\"rarity\":\"LEGENDARY\",\"key\":\"suit_treasure_chestplate\"}",
            "{\"reward\":\"add_vanity\",\"rarity\":\"LEGENDARY\",\"key\":\"emote_moustache\"}",
    };

    /** Text the real page provides in window.i18n, for the entries the test rewards use. */
    private static final String[][] DEMO_I18N = {
            {"rarity.common", "Common"}, {"rarity.rare", "Rare"}, {"rarity.epic", "Epic"}, {"rarity.legendary", "Legendary"},
            {"type.coins", "{$game} Coins"}, {"type.coins.description", "In-game Coins for {$game}"},
            {"type.tokens", "{$game} Tokens"}, {"type.tokens.description", "In-game tokens for {$game}"},
            {"type.experience", "Hypixel EXP"}, {"type.experience.description", "Used to increase your Hypixel Level"},
            {"type.dust", "Mystery Dust"}, {"type.dust.description", "Used to craft cosmetic items"},
            {"type.souls", "SkyWars Souls"}, {"type.souls.description", "Used with the SkyWars Soul Well"},
            {"type.mystery_box", "Mystery Box"}, {"type.mystery_box.description", "Open to unlock cosmetic items!"},
            {"type.adsense_token", "Reward Token"}, {"type.adsense_token.description", "Each token gives you 1 more go at drawing Reward Cards"},
            {"type.housing_package", "Housing Item"}, {"type.housing_package.description", "1 of 6 unique Housing Blocks in this set"},
            {"housing.skull.pot_o'_gold", "Pot O' Gold"},
            {"vanity.suit_treasure", "Treasure Hunter Suit"}, {"vanity.armor.chestplate", "Chestplate"},
            {"vanity.suits.description", "1 of 4 unique cosmetic suit parts"},
            {"vanity.emote_moustache", "Moustache Emote"}, {"vanity.emotes.description", "A unique animated Emote item"},
    };

    /** Three random sample cards, a streak, and an optional ad wait. Claiming it sends nothing. */
    public static Page demoPage(long adWaitMillis) {
        Map<String, String> i18n = new HashMap<>();
        for (String[] entry : DEMO_I18N) {
            i18n.put(entry[0], entry[1]);
        }
        List<String> pool = new ArrayList<>();
        Collections.addAll(pool, DEMO_REWARDS);
        Collections.shuffle(pool);
        List<Reward> rewards = new ArrayList<>();
        for (String json : pool.subList(0, 3)) {
            rewards.add(Reward.parse(new JsonParser().parse(json).getAsJsonObject(), i18n));
        }
        return new Page(DEMO_ID, rewards, null, 12, 40, adWaitMillis, "demo", "0");
    }

    public static Page demoExpiredPage() {
        return Page.error(DEMO_ID, "This link either never existed or has already expired.");
    }

    public static final String DEMO_ID = "demo";

    /** window.i18n is a JS object literal (uses \' escapes), so read it leniently. */
    private static Map<String, String> parseI18n(String html) {
        Map<String, String> out = new HashMap<>();
        Matcher matcher = I18N.matcher(html);
        if (!matcher.find()) {
            return out;
        }
        try {
            // The literal ends with a trailing comma, which even lenient Gson rejects.
            String literal = matcher.group(1).replace("\\'", "'").replaceAll(",\\s*}$", "}");
            JsonReader reader = new JsonReader(new StringReader(literal));
            reader.setLenient(true);
            JsonObject object = new JsonParser().parse(reader).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    out.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        } catch (Exception ignored) {
            // Names fall back to built-in defaults.
        }
        return out;
    }

    private static int intOf(JsonObject object, String key, int fallback) {
        try {
            return object.has(key) ? object.get(key).getAsInt() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Undoes the escaping of a single-quoted JavaScript string literal. */
    static String unescapeJs(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                out.append(c);
                continue;
            }
            char next = s.charAt(++i);
            switch (next) {
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                case 'r': out.append('\r'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                            break;
                        } catch (NumberFormatException ignored) {
                            // fall through: keep as-is
                        }
                    }
                    out.append("\\u");
                    break;
                default: out.append(next); break; // \' \" \\ \/
            }
        }
        return out.toString();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static String rootMessage(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}

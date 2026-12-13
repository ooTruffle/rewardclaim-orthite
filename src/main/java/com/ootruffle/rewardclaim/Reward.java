package com.ootruffle.rewardclaim;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * One of the three reward cards, built from an entry of the page's
 * appData.rewards array. The naming rules follow the rewards site's own
 * app.js, so cards read the same here as they do in the browser.
 */
public final class Reward {

    // From app.js (gameType map). Used for "{$game} Coins" etc.
    private static final Map<String, String> GAME_NAMES = new HashMap<>();
    static {
        GAME_NAMES.put("WALLS3", "Mega Walls");
        GAME_NAMES.put("QUAKECRAFT", "Quakecraft");
        GAME_NAMES.put("WALLS", "Walls");
        GAME_NAMES.put("PAINTBALL", "Paintball");
        GAME_NAMES.put("SURVIVAL_GAMES", "Blitz SG");
        GAME_NAMES.put("TNTGAMES", "TNT Games");
        GAME_NAMES.put("VAMPIREZ", "VampireZ");
        GAME_NAMES.put("ARCADE", "Arcade");
        GAME_NAMES.put("ARENA", "Arena");
        GAME_NAMES.put("UHC", "UHC");
        GAME_NAMES.put("MCGO", "Cops and Crims");
        GAME_NAMES.put("BATTLEGROUND", "Warlords");
        GAME_NAMES.put("SUPER_SMASH", "Smash Heroes");
        GAME_NAMES.put("GINGERBREAD", "Turbo Kart Racers");
        GAME_NAMES.put("SKYWARS", "SkyWars");
        GAME_NAMES.put("TRUE_COMBAT", "CrazyWalls");
        GAME_NAMES.put("SPEEDUHC", "Speed UHC");
        GAME_NAMES.put("BEDWARS", "Bed Wars");
        GAME_NAMES.put("BUILD_BATTLE", "Build Battle");
        GAME_NAMES.put("MURDER_MYSTERY", "Murder Mystery");
        GAME_NAMES.put("DUELS", "Duels");
        GAME_NAMES.put("LEGACY", "Classic");
    }

    public enum Rarity {
        // Same colour codes Hypixel uses for reward rarities in chat.
        COMMON("§7", 0xFFAAAAAA),
        RARE("§b", 0xFF55FFFF),
        EPIC("§5", 0xFFAA00AA),
        LEGENDARY("§6", 0xFFFFAA00);

        public final String chatColor;
        public final int argb;

        Rarity(String chatColor, int argb) {
            this.chatColor = chatColor;
            this.argb = argb;
        }

        static Rarity of(String name) {
            try {
                return valueOf(name.toUpperCase(Locale.ROOT));
            } catch (Exception e) {
                return COMMON;
            }
        }
    }

    /** The raw reward type, e.g. "experience", "coins", "mystery_box", "add_vanity". */
    public final String type;
    public final Rarity rarity;
    public final String rarityName;
    public final String name;
    /** Big text on the card: usually the amount, sometimes a piece/item name. */
    public final String amountText;
    public final String description;
    /** Extra data the icon picker uses (vanity key / housing package). */
    public final String key;

    private Reward(String type, Rarity rarity, String rarityName, String name, String amountText, String description, String key) {
        this.type = type;
        this.rarity = rarity;
        this.rarityName = rarityName;
        this.name = name;
        this.amountText = amountText;
        this.description = description;
        this.key = key;
    }

    static Reward parse(JsonObject json, Map<String, String> i18n) {
        String type = str(json, "reward", "unknown");
        String gameType = str(json, "gameType", null);
        String vanityKey = str(json, "key", "");
        String pkg = str(json, "package", "");
        String rarityRaw = str(json, "rarity", "COMMON");
        Rarity rarity = Rarity.of(rarityRaw);
        String rarityName = tr(i18n, "rarity." + rarityRaw.toLowerCase(Locale.ROOT), capitalize(rarityRaw));
        String game = gameType == null ? "" : GAME_NAMES.getOrDefault(gameType, pretty(gameType));
        boolean usesTokens = "tokens".equals(type) || usesTokens(gameType);

        String name;
        String amount = amountOf(json);
        String description;

        if ("add_vanity".equals(type)) {
            if (vanityKey.contains("suit")) {
                String piece = vanityKey.replaceAll("^.*_([a-z]+)$", "$1");
                name = tr(i18n, "vanity." + vanityKey.replaceAll("_[a-z]+$", ""), pretty(vanityKey));
                amount = tr(i18n, "vanity.armor." + piece, capitalize(piece));
                description = tr(i18n, "vanity.suits.description", "");
            } else {
                name = tr(i18n, "vanity." + vanityKey, pretty(vanityKey));
                description = vanityKey.contains("emote") ? tr(i18n, "vanity.emotes.description", "")
                        : vanityKey.contains("taunt") ? tr(i18n, "vanity.gestures.description", "")
                        : "";
            }
        } else if ("housing_package".equals(type)) {
            String skull = pkg.replace("specialoccasion_reward_card_skull_", "");
            name = tr(i18n, "type.housing_package", "Housing Item");
            amount = tr(i18n, "housing.skull." + skull, pretty(skull));
            description = tr(i18n, "type.housing_package.description", "");
        } else if (usesTokens) {
            name = tr(i18n, "type.tokens", "{$game} Tokens").replace("{$game}", game);
            description = tr(i18n, "type.tokens.description", "").replace("{$game}", game);
        } else if ("coins".equals(type)) {
            name = tr(i18n, "type.coins", "{$game} Coins").replace("{$game}", game);
            description = tr(i18n, "type.coins.description", "").replace("{$game}", game);
        } else {
            name = tr(i18n, "type." + type, pretty(type));
            description = tr(i18n, "type." + type + ".description", "");
        }

        return new Reward(type, rarity, rarityName, name.trim(), amount, description, "add_vanity".equals(type) ? vanityKey : pkg);
    }

    private static boolean usesTokens(String gameType) {
        return "BEDWARS".equals(gameType) || "MURDER_MYSTERY".equals(gameType) || "DUELS".equals(gameType)
                || "TNTGAMES".equals(gameType) || "BUILD_BATTLE".equals(gameType);
    }

    private static String amountOf(JsonObject json) {
        JsonElement intlist = json.get("intlist");
        if (intlist != null && intlist.isJsonArray()) {
            JsonArray array = intlist.getAsJsonArray();
            if (array.size() > 0) {
                return String.valueOf(array.size());
            }
        }
        JsonElement amount = json.get("amount");
        if (amount != null && amount.isJsonPrimitive()) {
            try {
                return String.format(Locale.ROOT, "%,d", amount.getAsLong());
            } catch (NumberFormatException e) {
                return amount.getAsString();
            }
        }
        return "";
    }

    private static String tr(Map<String, String> i18n, String key, String fallback) {
        String value = i18n.get(key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    private static String str(JsonObject json, String key, String fallback) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    /** "mystery_box" -> "Mystery Box" */
    private static String pretty(String s) {
        StringBuilder out = new StringBuilder();
        for (String word : s.split("[_\\s]+")) {
            if (!word.isEmpty()) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(capitalize(word));
            }
        }
        return out.toString();
    }
}

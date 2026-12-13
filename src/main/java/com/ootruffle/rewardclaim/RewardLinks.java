package com.ootruffle.rewardclaim;

import com.ootruffle.rewardclaim.gui.RewardClaimScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.event.ClickEvent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.IChatComponent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds Hypixel daily reward links in the reward book or in chat, and opens
 * the in-game picker for them.
 *
 * Hypixel's book currently links to https://hypixel.net/claim-reward/ID (no
 * "rewards." subdomain), stored as JSON inside NBT so the slashes come
 * escaped. Older links and chat use https://rewards.hypixel.net/claim-reward/ID.
 */
public final class RewardLinks {

    private static final Pattern CLAIM_URL =
            Pattern.compile("(?:rewards\\.)?hypixel\\.net/claim-reward/([A-Za-z0-9]{4,32})");

    // Plain-text forms Hypixel uses in chat. Player messages always start
    // with a rank/name, so they can never match these anchored prefixes.
    private static final String[] CHAT_PREFIXES = {
            "Click the link to visit our website and claim your reward: ",
            "We noticed you haven't claimed your free Daily Reward yet!",
    };

    /** Hypixel may send the chat link and the book for the same reward; only act on the first. */
    private static final long DUPLICATE_WINDOW_MS = 3000;
    private static String lastId;
    private static long lastIdAt;

    private RewardLinks() {
    }

    /** Returns the reward id inside {@code text}, or null if there is none. */
    public static String findId(String text) {
        if (text == null) {
            return null;
        }
        // Book pages are JSON in NBT, so "/" may arrive as "\/" (or more escaped).
        Matcher matcher = CLAIM_URL.matcher(text.replace("\\", ""));
        return matcher.find() ? matcher.group(1) : null;
    }

    /** Called before a written book opens. Returns true if it was a reward book and the picker opened instead. */
    public static boolean onBookOpening(NBTTagList pages) {
        if (!RewardClaimConfig.INSTANCE.enabled) {
            return false;
        }
        String id = null;
        if (pages != null) {
            for (int i = 0; i < pages.tagCount() && id == null; i++) {
                id = findId(pages.getStringTagAt(i));
            }
        }
        if (id == null) {
            // The client opens a server-sent book from the held item.
            Minecraft mc = Minecraft.getMinecraft();
            ItemStack held = mc.thePlayer == null ? null : mc.thePlayer.getCurrentEquippedItem();
            NBTTagCompound nbt = held == null ? null : held.getTagCompound();
            id = nbt == null ? null : findId(nbt.toString());
        }
        if (id == null) {
            return false;
        }
        open(id);
        return true;
    }

    /**
     * Called for every (non action bar) chat message, on the main thread.
     * Returns true if the message should be hidden from chat.
     */
    public static boolean onChat(IChatComponent message) {
        if (!RewardClaimConfig.INSTANCE.enabled || !RewardClaimConfig.INSTANCE.interceptChat) {
            return false;
        }
        String id = null;
        String text = message.getUnformattedText().replaceAll("(?i)§[0-9a-fk-or]", "").trim();
        boolean rewardMessage = false;
        for (String prefix : CHAT_PREFIXES) {
            rewardMessage |= text.startsWith(prefix);
        }
        if (rewardMessage) {
            id = findId(text);
        }

        // Clickable links: only the server can attach click events.
        if (id == null) {
            for (IChatComponent part : message) {
                ClickEvent click = part.getChatStyle().getChatClickEvent();
                if (click != null && click.getAction() == ClickEvent.Action.OPEN_URL) {
                    id = findId(click.getValue());
                    if (id != null) {
                        rewardMessage = true;
                        break;
                    }
                }
            }
        }

        if (id == null) {
            return false;
        }
        open(id);
        return rewardMessage && RewardClaimConfig.INSTANCE.hideLinkMessage;
    }

    private static void open(String id) {
        long now = System.currentTimeMillis();
        boolean duplicate = id.equals(lastId) && now - lastIdAt < DUPLICATE_WINDOW_MS;
        lastId = id;
        lastIdAt = now;
        if (duplicate) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen instanceof RewardClaimScreen
                && id.equals(((RewardClaimScreen) mc.currentScreen).getRewardId())) {
            return; // already showing this one
        }
        mc.displayGuiScreen(new RewardClaimScreen(id));
    }
}

package com.ootruffle.rewardclaim;

import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider;
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch;

public class RewardClaimConfig extends Config {

    @Switch(
            title = "Enable Mod",
            description = "Replace the daily reward book with an in-game reward picker."
    )
    public boolean enabled = true;

    @Switch(
            title = "Open From Chat Links",
            description = "Also open the picker when Hypixel sends a reward link in chat (e.g. from a Reward Token)."
    )
    public boolean interceptChat = true;

    @Switch(
            title = "Hide Reward Link Message",
            description = "Hide Hypixel's reward link message from chat when the picker opens for it."
    )
    public boolean hideLinkMessage = true;

    @Switch(
            title = "Skip Ad Wait",
            description = "Let you claim straight away instead of waiting out the website's ad timer (it only shows for players without a rank)."
    )
    public boolean skipAdWait = true;

    @Slider(
            title = "Auto-Close After Claiming (seconds)",
            description = "Close the picker this long after a reward is claimed. 0 = stay open until you close it.",
            min = 0f,
            max = 10f,
            step = 1f
    )
    public float autoCloseSeconds = 3f;

    public static final RewardClaimConfig INSTANCE = new RewardClaimConfig();

    private RewardClaimConfig() {
        super("rewardclaim.json", "/assets/rewardclaim/oneconfig_icon.svg", "Reward Claim", Category.HYPIXEL);
    }
}

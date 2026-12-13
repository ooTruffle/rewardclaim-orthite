package com.ootruffle.rewardclaim;

import com.ootruffle.rewardclaim.gui.RewardClaimScreen;
import net.ornithemc.osl.entrypoints.api.ModInitializer;
import org.polyfrost.oneconfig.api.commands.v1.CommandManager;
import org.polyfrost.oneconfig.utils.v1.dsl.ScreensKt;

public class RewardClaimEntrypoint implements ModInitializer {

    @Override
    public void init() {
        RewardClaimConfig.INSTANCE.preload();

        // /rewardclaim               - settings
        // /rewardclaim test          - picker with 3 random sample cards and a 5s ad wait
        // /rewardclaim test noad     - same, without the ad wait
        // /rewardclaim test expired  - picker showing the "expired link" error
        // Test mode never contacts Hypixel; claiming is simulated.
        CommandManager.INSTANCE.register(
                ScreensKt.addDefaultCommand(RewardClaimConfig.INSTANCE, RewardClaimConstants.ID)
                        .then(CommandManager.literal("test")
                                .executes(ctx -> openTest(RewardSite.demoPage(5000)))
                                .then(CommandManager.literal("noad")
                                        .executes(ctx -> openTest(RewardSite.demoPage(0))))
                                .then(CommandManager.literal("expired")
                                        .executes(ctx -> openTest(RewardSite.demoExpiredPage()))))
        );

        System.out.println("[" + RewardClaimConstants.NAME + "] Initialized.");
    }

    private static int openTest(RewardSite.Page page) {
        // Opened a couple of frames later: the chat screen closes itself right
        // after running a command, which would close the picker straight away.
        ScreensKt.openScreen(new RewardClaimScreen(RewardSite.DEMO_ID, page), 2);
        return 1;
    }
}

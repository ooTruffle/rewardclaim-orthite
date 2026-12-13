@file:OptIn(ExperimentalOneConfigUiApi::class)

package com.ootruffle.rewardclaim.gui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ootruffle.rewardclaim.Reward
import com.ootruffle.rewardclaim.RewardClaimConfig
import com.ootruffle.rewardclaim.RewardSite
import kotlinx.coroutines.delay
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import net.minecraft.client.Minecraft
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import org.polyfrost.compose.minecraft.mc.McItemIcon
import org.polyfrost.compose.minecraft.platform.McWindow
import org.polyfrost.compose.minecraft.screen.sceneDensity
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.CardBorder
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.DialogTitle
import org.polyfrost.oneconfig.api.ui.v1.components.ModalDialog
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.platform.OneConfigComposeScreen
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme

/**
 * The daily reward picker: a OneConfig-styled popup (PolyCompose) with the
 * three reward cards. Pick one, press Claim.
 *
 * Loading and claiming run off-thread in [RewardSite]; their results are
 * posted back to the client thread before touching Compose state.
 */
class RewardClaimScreen @JvmOverloads constructor(
    val rewardId: String,
    /** Test mode (/rewardclaim test): show this page instead of loading one, and fake the claim. */
    private val demoPage: RewardSite.Page? = null,
) : OneConfigComposeScreen(previous = null, renderMode = RenderMode.Continuous) {

    private enum class Phase { LOADING, PICKING, CLAIMING, CLAIMED, ERROR }

    private val site = RewardSite()

    private var phase by mutableStateOf(Phase.LOADING)
    private var page by mutableStateOf<RewardSite.Page?>(null)
    private var error by mutableStateOf("")
    private var selected by mutableIntStateOf(-1)
    private var claimableAt by mutableLongStateOf(0L)

    override val pausesGame: Boolean get() = false

    /**
     * Sizes the picker with Minecraft's GUI scale instead of the screen's pixels: one dp is half a GUI pixel,
     * so at GUI scale 2 it is drawn 1:1 and it grows or shrinks with the scale like vanilla screens do.
     * It is also kept small enough to fit the window.
     */
    override val uiScale: Float
        get() {
            val viewportW = McWindow.viewportWidth()
            val viewportH = McWindow.viewportHeight()
            if (viewportW <= 0 || viewportH <= 0) return 1f
            val guiScale = McWindow.guiScale().coerceAtLeast(1)
            val fit = minOf(viewportW / FIT_WIDTH_DP, viewportH / FIT_HEIGHT_DP)
            val pixelsPerDp = minOf(guiScale * DP_TO_GUI_PIXELS, fit).coerceAtLeast(0.25f)
            // Compose lays out in window units; turn screen pixels into those and remove its own density.
            val pixelRatio = McWindow.pixelRatio().takeIf { it > 0f && it.isFinite() } ?: 1f
            val base = sceneDensity().takeIf { it > 0f && it.isFinite() } ?: 1f
            return pixelsPerDp / pixelRatio / base
        }

    init {
        val loading = if (demoPage != null) {
            CompletableFuture.supplyAsync({ demoPage }, CompletableFuture.delayedExecutor(700, TimeUnit.MILLISECONDS))
        } else {
            site.load(rewardId)
        }
        loading.thenAccept { loaded ->
            onClientThread {
                if (loaded.error != null) {
                    error = loaded.error
                    phase = Phase.ERROR
                } else {
                    val wait = if (RewardClaimConfig.INSTANCE.skipAdWait) 0L else loaded.adWaitMillis
                    claimableAt = System.currentTimeMillis() + wait
                    page = loaded
                    phase = Phase.PICKING
                }
            }
        }
    }

    private fun claim() {
        val p = page ?: return
        if (phase != Phase.PICKING || selected < 0 || System.currentTimeMillis() < claimableAt) return
        phase = Phase.CLAIMING
        val claiming: CompletableFuture<String?> = if (demoPage != null) {
            CompletableFuture.supplyAsync({ null }, CompletableFuture.delayedExecutor(800, TimeUnit.MILLISECONDS))
        } else {
            site.claim(p, selected)
        }
        claiming.thenAccept { failure ->
            onClientThread {
                if (failure == null) {
                    phase = Phase.CLAIMED
                } else {
                    error = failure
                    phase = Phase.ERROR
                }
            }
        }
    }

    @Composable
    override fun Content() {
        val theme = OneConfigTheme.current
        val uriHandler = LocalUriHandler.current

        // Ticks once a second so the ad countdown on the Claim button updates.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(phase) {
            while (phase == Phase.PICKING && now < claimableAt) {
                delay(250)
                now = System.currentTimeMillis()
            }
            now = System.currentTimeMillis()
        }

        LaunchedEffect(phase) {
            val seconds = RewardClaimConfig.INSTANCE.autoCloseSeconds
            if (phase == Phase.CLAIMED && seconds > 0f) {
                delay((seconds * 1000).toLong())
                dismiss()
            }
        }

        ModalDialog(
            onDismiss = { dismiss() },
            width = 600.dp,
            title = { DialogTitle(if (demoPage != null) "Daily Reward (test)" else "Daily Reward") },
            scrollBody = false,
            buttons = {
                if (phase != Phase.CLAIMED) {
                    TextButton(
                        text = "Open in Browser",
                        onClick = {
                            uriHandler.openUri(RewardSite.pageUrl(rewardId))
                            dismiss()
                        },
                        style = ControlStyle.Ghost,
                    )
                }
                TextButton(
                    text = if (phase == Phase.CLAIMED) "Done" else "Cancel",
                    onClick = { dismiss() },
                )
                if (phase == Phase.PICKING || phase == Phase.CLAIMING) {
                    val wait = claimableAt - now
                    TextButton(
                        text = when {
                            phase == Phase.CLAIMING -> "Claiming..."
                            wait > 0 -> "Claim (${(wait + 999) / 1000}s)"
                            else -> "Claim"
                        },
                        onClick = { claim() },
                        style = ControlStyle.Primary,
                        enabled = phase == Phase.PICKING && selected >= 0 && wait <= 0,
                    )
                }
            },
        ) {
            val p = page
            when {
                phase == Phase.LOADING -> Message("Loading your reward cards...", theme.textColorSecondary)
                phase == Phase.ERROR -> Message(error, theme.error)
                p != null -> {
                    Text(
                        when (phase) {
                            Phase.CLAIMED -> p.rewards[selected].let { "Claimed ${it.rarityName} ${it.name}!" }
                            Phase.CLAIMING -> "Claiming your reward..."
                            else -> "Choose 1 of ${p.rewards.size} rewards"
                        },
                        color = if (phase == Phase.CLAIMED) theme.success else theme.textColorSecondary,
                        style = OneConfigTheme.typography.body,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        p.rewards.forEachIndexed { index, reward ->
                            val dimmed = (phase == Phase.CLAIMING || phase == Phase.CLAIMED) && index != selected
                            RewardCard(
                                reward = reward,
                                selected = index == selected,
                                enabled = phase == Phase.PICKING,
                                onClick = { selected = index },
                                modifier = Modifier.weight(1f).alpha(if (dimmed) 0.35f else 1f),
                            )
                        }
                    }
                    if (p.streak >= 0) {
                        Text(
                            "Daily Streak: ${p.streak}" + if (p.highScore >= 0) "  ·  Best: ${p.highScore}" else "",
                            color = theme.textColorSecondary,
                            style = OneConfigTheme.typography.small,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Message(text: String, color: Color) {
        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
            Text(text, color = color, textAlign = TextAlign.Center)
        }
    }

    @Composable
    private fun RewardCard(
        reward: Reward,
        selected: Boolean,
        enabled: Boolean,
        onClick: () -> Unit,
        modifier: Modifier,
    ) {
        val theme = OneConfigTheme.current
        val typography = OneConfigTheme.typography
        val rarity = Color(reward.rarity.argb)

        Card(
            modifier = modifier.height(220.dp),
            onClick = onClick,
            label = "${reward.rarityName} ${reward.name}",
            selected = selected,
            enabled = enabled,
            border = CardBorder.Solid,
            borderColor = rarity.copy(alpha = if (selected) 1f else 0.55f),
            contentPadding = PaddingValues(12.dp),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    reward.rarityName.uppercase(),
                    color = rarity,
                    style = typography.eyebrow,
                )
                McItemIcon(iconFor(reward), size = 40.dp, decorations = false)
                if (reward.amountText.isNotEmpty()) {
                    Text(
                        reward.amountText,
                        color = theme.textColor,
                        style = typography.titleLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
                Text(
                    reward.name,
                    color = rarity,
                    style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                )
                if (reward.description.isNotEmpty()) {
                    Text(
                        reward.description,
                        modifier = Modifier.padding(top = 2.dp),
                        color = theme.textColorSecondary,
                        style = typography.small,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    private companion object {
        /** GUI pixels per dp (times the GUI scale gives screen pixels per dp). */
        const val DP_TO_GUI_PIXELS = 0.5f

        /** The dialog's size plus a margin, in dp; the picker shrinks below the GUI scale if this wouldn't fit. */
        const val FIT_WIDTH_DP = 640f
        const val FIT_HEIGHT_DP = 480f

        fun onClientThread(action: () -> Unit) {
            Minecraft.getMinecraft().addScheduledTask { action() }
        }

        fun iconFor(reward: Reward): ItemStack = when (reward.type) {
            "experience" -> ItemStack(Items.experience_bottle)
            "coins" -> ItemStack(if (reward.name.endsWith("Tokens")) Items.emerald else Items.gold_ingot)
            "tokens" -> ItemStack(Items.emerald)
            "dust" -> ItemStack(Items.glowstone_dust)
            "souls" -> ItemStack(Item.getItemFromBlock(Blocks.soul_sand))
            "mystery_box" -> ItemStack(Item.getItemFromBlock(Blocks.ender_chest))
            "gift_box" -> ItemStack(Item.getItemFromBlock(Blocks.chest))
            "adsense_token" -> ItemStack(Items.paper)
            "housing_package" -> ItemStack(Items.skull, 1, 3)
            "add_vanity" -> {
                val key = reward.key
                when {
                    key.contains("suit") && key.endsWith("helmet") -> ItemStack(Items.leather_helmet)
                    key.contains("suit") && key.endsWith("leggings") -> ItemStack(Items.leather_leggings)
                    key.contains("suit") && key.endsWith("boots") -> ItemStack(Items.leather_boots)
                    key.contains("suit") -> ItemStack(Items.leather_chestplate)
                    key.contains("taunt") -> ItemStack(Items.blaze_rod)
                    else -> ItemStack(Items.skull, 1, 3)
                }
            }
            else -> ItemStack(Items.nether_star)
        }
    }
}

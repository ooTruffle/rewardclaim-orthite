# RewardClaim (Ornithe 1.8.9 + OneConfig V1)

Pick your Hypixel daily reward in-game. When the reward book opens (from the
Delivery Man, or a reward link in chat), it's closed and replaced with a
OneConfig-style popup (PolyCompose) showing your 3 reward cards. Click one,
press **Claim**, done.

Requires [OneConfig](https://github.com/Polyfrost/OneConfig) 1.11.2+ (which brings PolyCompose and
fabric-language-kotlin). `/rewardclaim` opens settings.

## How it works
- `MinecraftMixin` intercepts `displayGuiScreen` for a `GuiScreenBook` whose pages contain a
  `https://rewards.hypixel.net/claim-reward/<id>` link.
- `NetHandlerPlayClientMixin` does the same for reward links sent in chat.
- `RewardSite` loads the reward page (cards are in `window.appData`, CSRF token in
  `window.securityToken`) and claims with the same `POST /claim-reward/claim` request the
  website sends.
- Players without a rank have to watch an ad on the website first. The mod waits the same
  length of time before the Claim button unlocks.
- **Open in Browser** is always there as a fallback.
- The picker (`gui/RewardClaimScreen.kt`) is a `OneConfigComposeScreen` using OneConfig's
  `ModalDialog`, `Card` and `TextButton`, with PolyCompose's `McItemIcon` for the item icons.

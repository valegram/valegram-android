# Ads and promotions inventory (13.4.6)

Paths are relative to `TMessagesProj/src/main/java/org/telegram/` (`S/` = `TMessagesProj_AppStandalone/src/main/java/org/telegram/`). Line numbers are for `5dc587e5b`.

## Status

- **Hidden**:
  - proxy sponsor row (§2);
  - §3 offers except BIRTHDAY_CONTACTS_TODAY, PREMIUM_GRACE and the custom suggestion;
  - unsolicited Premium, gift and affiliate nudges in §4–5, including the Saved Messages tags overlay, similar-channels locks, empty-chat "Get Premium" greeting, Last Seen and folder-tags upsells, Premium results in Settings search and limit-sheet Premium bars;
  - sticker panel's "Trending Premium Stickers" row and its fallback Trending tab, for non-Premium accounts when the server marks the featured sticker list as Premium. Both are 0 px, so cover downloads (and `messages.getStickerSet` for sets without covers) still happen; verified on device with a cold cache. `MediaDataController.loadFeaturedPremium` now follows only the sticker list; upstream also let the emoji list overwrite it, so the label depended on which list loaded last;
  - tap-triggered promos: topic-icon emoji bulletin, mini-app and emoji-status Premium sheets, "only accepts messages from Premium" View buttons, emoji Unlock buttons and bulletins;
  - every sponsored surface in §1. Channel, group and bot rows, plus search and News feed ads, are collapsed to 0 px; the bot top panel is GONE; the video-ad bulletin is INVISIBLE. All ad loads, ad media and `messages.viewSponsoredMessage` are still sent, except a channel ad's background emoji, which is fetched only when the cell is drawn (accepted: decorative, not a report). Channel and News feed ads now report as soon as the 0 px slot is on screen, replacing upstream's position test (channels) and 50 % test (News); search ads still report at bind.
- **Policy**:
  - Traffic sent without user interaction stays identical, except that background emoji.
  - A tap whose upstream response is a Premium promo now does nothing. Its follow-up requests, such as `help.saveAppLog premium.promo_screen_show`, sticker preloads and promo video downloads, are not sent, so the client looks like a user who never tapped. Promo sheets are not built at all.
- **Birthdays**: on a contact's birthday, the chat-list hint and the chat-input gift button with its tooltip match upstream exactly: hiding them would skip the automatic 🎂 emoji download. On other days the chat-input gift button stays hidden.
- **Left visible by decision**: PSA rows; the invite-restricted limit sheet's Subscribe button (three coupled gates, `LimitReachedBottomSheet.java:1606`, `1866`, `2611`); the Privacy > Messages "What is Telegram Premium?" link (part of the string); remaining per-feature locks.

Request classes:
- **load**: sent regardless of UI; never touch.
- **render**: sent or downloaded only because the item is laid out, attached or drawn. A UI hide must keep the item laid out, or this traffic disappears.
- **action**: sent only on a user tap.

## 1. Sponsored content

Full channel-ad trace, hide options and what's allowed: [CHANNEL_ADS.md](CHANNEL_ADS.md).

Every surface here reports impressions with `messages.viewSponsoredMessage`, so hiding an ad either stops that report or reports views for an ad nobody saw.

| Surface | Load | Impression sent when | Other render traffic | Smallest UI-only hide |
| --- | --- | --- | --- | --- |
| Channel, supergroup, topic, thread ads (ChatMessageCell rows) | `messages.getSponsoredMessages` `messenger/MessagesController.java:19918`; advertised-peer history preload `ui/ChatActivity.java:26318-26348` | Cell top above the input line, position only (`ui/ChatActivity.java:16943-16949` → `38517`) | Forced ad photo load (`ui/Cells/ChatMessageCell.java:8287-8296`); video autoplay stream (`8243-8261`); background emoji, draw-only (`ui/Cells/ChatMessageLinkPreview.java:147-150`); full list and timing: [CHANNEL_ADS.md](CHANNEL_ADS.md) §5 | Cell-level, keyed on `isSponsored()`; two forms of [CHANNEL_ADS.md](CHANNEL_ADS.md) §11 H4. **B**: 0 px height + no draw + menu guard (`ChatMessageCell.java:12247`, `17555`, `18502`; `ChatActivity.java:32368`). **D2**: full height, drawn into an alpha-0 layer, touch blocked (`ChatMessageCell.java:17561-17562`, `18502`, `4369`; `ChatActivity.java:32368`) |
| Bot chat top panel (`ui/bots/BotAdView.java`) | same request | On panel build, no on-screen check (`ui/ChatActivity.java:30724-30727`) | 48 px ad image; custom emoji in the text | `ui/ChatActivity.java:30869`: pass `false` to `setViewVisible` |
| Media viewer video ads (`messenger/video/VideoAds.java`) | `getSponsoredMessages{msg_id}` on every PhotoViewer open (`ui/PhotoViewer.java:15806`, `VideoAds.java:205`) | Right after `bulletin.show()` (`VideoAds.java:569-570` → `873-879`) | 48 px ad image (`VideoAds.java:295-322`) | Set the bulletin's ParentLayout to `INVISIBLE` in `show()` after `VideoAds.java:351` |
| Search sponsored peers (`ui/Adapters/DialogsSearchAdapter.java`) | `contacts.getSponsoredPeers` per query (`1138`) | Row bind (`1751-1753` → `2544-2558`) | Avatar, emoji status, `account.getRequirementsToContact` (`ui/Cells/ProfileSearchCell.java:224`) | `ui/Cells/ProfileSearchCell.java:396` height 0 when `ad != null` |
| News feed ads (`ui/NewsAds.java`, `ui/Cells/FeedAdCell.java`) | `feed.getSponsoredMessages` (`NewsAds.java:120`) | Cell height > 0 and ≥ 50 % on screen (`ui/NewsActivity.java:2579-2590`) | Sponsor photo, media picture (`FeedAdCell.java:154-201`) | 0 px height (`FeedAdCell.java:240`, `316`), skip draw (`536`), block touch, drop the height test in `markAdsViewed` (`NewsActivity.java:2586`) so a 0 px ad on screen still reports |
| "Remove ads" → Premium sheet in ad menus | none | n/a | n/a | Gone with the ads (`ui/ChatActivity.java:47289-47309`, `30834-30849`) |

## 2. MTProto proxy sponsor and PSA

No impression report. The only promo calls are `help.getPromoData` and `help.hidePromoData`.

- **Pinned promo row** in the chat list. Load: `help.getPromoData` (`messenger/MessagesController.java:9009`) plus `messages.getPeerDialogs`. Render traffic: avatar, last-message thumbnail, custom emoji, `users.getFullUser` for a video avatar (`ui/Cells/DialogCell.java:3669-3678`, `5762-5849`). Hide: collapse the promo DialogCell to 0 px (`DialogCell.java:1067`, `338`; skip draw in `ui/DialogsActivity.java:2010`). Do not drop it from `allDialogs`: the list feeds "Mark all as read" and the load-more trigger (`ui/DialogsActivity.java:7847-7861`).
- **In-chat "shown by your proxy" / PSA toast** (`ui/ChatActivity.java:28850-28885`). Local only.
- **Folder counter tint** from the promo dialog's unread state (`ui/MainTabsActivity.java:617-619`). Not verified.

## 3. Server suggestion banners and offers (chat-list hint bar)

All are applied at `ui/DialogsActivity.java:6282`. To hide one, change only its `dialogsHintCellVisible = true` to `false`; keep the predicate and branch body, since some predicates send requests. Never hide a banner with `removeSuggestion`: it sends `help.dismissSuggestion`, which the official client sends only on a tap.

- PREMIUM_UPGRADE / PREMIUM_ANNUAL "Save X %": `6176`
- PREMIUM_RESTORE "Get Premium back": `6158`
- PREMIUM_CHRISTMAS "Gift Premium": `6141`
- BIRTHDAY_CONTACTS_TODAY gift prompt: `6036`. The branch sends `payments.getStarGifts` (`6064`).
- STARS_SUBSCRIPTION_LOW_BALANCE: `5997`. The predicate sends `payments.getStarsSubscriptions` (`5718`).
- PREMIUM_GRACE: `5964`, plus `ui/SettingsActivity.java:743`
- Server custom suggestion: `5975`. It can carry non-promo notices.
- PREMIUM_SMSJOBS "Premium for SMS" (standalone): `S/messenger/ApplicationLoaderImpl.java:210`

## 4. Premium upsells

For **render** rows, keep the call and drop only the `items.add` / view.

- Settings rows: "Telegram Premium" `ui/SettingsActivity.java:815`, "Telegram Business" `829`
- Download-speed button in the chat-list search bar: **render**, promo video downloads when the button's show animation ends (`ui/DialogsActivity.java:13807-13824`). Hide only the view: `14054`.
- "Increase download speed" item in the message menu: **render**, promo video preload at `ui/ChatActivity.java:32587`. Drop only `32571-32573`.
- "Speed limited, subscribe" bulletins: `ui/ChatActivity.java:45936`, `ui/Components/SearchDownloadsContainer.java:790`, `ui/Components/SharedMediaLayout.java:11806`
- Premium badge tap → "X has Premium" sheet: `ui/ProfileActivity.java:12508`, `ui/ChatActivity.java:41366`. The sheet sends `help.saveAppLog` on tap.
- Translate bar for non-Premium users: `ui/ChatActivity.java:30686`
- Locked transcribe button after the trial: `ui/Cells/ChatMessageCell.java:11241-11246`
- Read time "Show when": **render**, building the row sends `messages.getOutboxReadDate`. Hide only the button: `ui/Components/MessagePrivateSeenView.java:164-167`, `181-183`.
- Hidden last-seen "Show" button: `ui/ProfileActivity.java:12436`
- "Only Premium users can message X" CTA (keep the notice): `ui/ChatActivity.java:29225-29227`, `34356`
- Business intro upsell line: `ui/ChatActivity.java:34412`
- Similar channels "Unlock more": **render**, three avatar loads. In-chat: `ui/Cells/ChannelRecommendationsCell.java:497`, `501`. Profile: `ui/Components/SharedMediaLayout.java:10093`.
- Reaction picker unlock button: `ui/Components/ReactionsContainerLayout.java:549`. Multiple-reactions bulletin: `messenger/SharedConfig.java:679`, default `true`.
- Premium emoji pack "Unlock" buttons: `ui/Components/EmojiView.java:3892`, `4358-4365`; `ui/Components/EmojiPacksAlert.java:1833`. Keep the pack grids, which load emoji on bind. This overlaps the README's "Premium emojis hidden" item.
- Premium sticker long-press overlay: `ui/ContentPreviewViewer.java:716`
- Saved Messages tags overlay: `ui/Components/SearchTagsList.java:656`
- Stories: posting hint `ui/DialogsActivity.java:13423`, Stealth mode lock `ui/Stories/PeerStoriesView.java:2445`, HD and save locks `2487` and `2080`, expired views `ui/Stories/SelfStoryViewsPage.java:983`, `1131`
- Public posts search wall: **render**, attaching the tab sends `channels.checkSearchPostsFlood` and `payments.getStarsStatus`. Keep the tab, hide the button: `ui/Components/PostsSearchContainer.java:506-516`.
- Limit-reached sheets: **load/action**, the constructor sends `channels.getAdminedPublicChannels` or `getInactiveChannels`. Hide only `premiumButtonView`: `ui/Components/Premium/LimitReachedBottomSheet.java:445`.
- Account-limit sheet: handled by the README's "Account limit raised to 32" item (`ui/MainTabsActivity.java:718`).
- AI editor "x50 with Premium": `ui/Components/AIEditorAlert.java:523`, `542`
- Send-as, QR and topic-icon Premium bulletins: `ui/Components/SenderSelectPopup.java:292-296`, `ui/QrShare/QrShareView.java:396-399`, `1612-1618`, `ui/TopicCreateFragment.java:555-562`
- Mini-app Premium sheets: `ui/web/BotWebViewContainer.java:2544`, `ui/bots/SetupEmojiStatusSheet.java:136`, `234`
- Boost nags: menu item `ui/ChatActivity.java:4497`. Keep `getBoostsStats` at `23924` (**load**).
- Other per-feature locks (caption limit, rich editor, checklists, folder tags, privacy, name color): user-triggered, low priority.

## 5. Stars, gifts and wallet promos

- Settings "Telegram Stars" and "Gram Earnings" rows: **render**, `getBalance()` sends `payments.getStarsStatus`. Drop only `ui/SettingsActivity.java:820` and `825`; keep `819` and `823`.
- Settings "Send a Gift": `ui/SettingsActivity.java:832`
- Settings Gram wallet row: **render**, `GramWallet.getInstance()` sends `wallet.getState` and others. Drop only `793` and `810`; keep `792` and `809`.
- Chat-list menu "Wallet": `ui/DialogsActivity.java:13658`
- Profile "Send a Gift" menu and button: **render**, `payments.getStarGifts`. Drop only `ui/ProfileActivity.java:13104` and `13196-13197`; keep `13103` and `13195`.
- Profile birthday gift icon: `ui/ProfileActivity.java:14348`
- Profile Gifts tab "Send a gift" button: `ui/Gifts/ProfileGiftsContainer.java:1690`
- Profile gifts ring (README item): **render**, `payments.getSavedStarGifts` and emoji downloads on attach. Hide with alpha only (`ui/Stars/ProfileGiftsView.java`).
- Chat input gift button and birthday tooltip: `ui/Components/ChatActivityEnterView.java:15674`
- Channel bottom-bar Gift button: `ui/ChatActivity.java:29585`
- "Send another gift" context menu: `ui/ChatActivity.java:47403-47405`
- Paid ⭐ reaction: `ui/Components/ReactionsContainerLayout.java:1178`, `1186`
- Bot affiliate "earn Stars": `ui/ProfileActivity.java:11793`, `ui/Stars/StarsIntroActivity.java:852`
- Attach-menu "Money" tab: `ui/Components/ChatAttachAlert.java:8613`

## 6. Gates not to reuse

- `premiumFeaturesBlocked()` / `premiumPurchaseBlocked()` (`messenger/MessagesController.java:585-590`): they strip premium stickers from panels (`793-830`), changing sticker downloads, and alter VideoAds logic.
- `BuildVars.IS_BILLING_UNAVAILABLE`: wraps `payments.getStarGifts` on profile open.
- `isSponsoredDisabled()` / `disableAds()` (`messenger/MessagesController.java:22718-22734`) and the `ChatActivity.java:26311` condition: besides hiding ads, they stop the channel, bot, video-ad and search load requests (not the News feed's), and `disableAds(true)` sends `account.toggleSponsoredMessages`.

## 7. Leave alone

These are not promos, and their dismiss requests depend on display: NEWCOMER_TICKS (`ui/ChatActivity.java:13995-14032`), AUTOARCHIVE_POPULAR, CONVERT_GIGAGROUP, VALIDATE_*, BIRTHDAY_SETUP (sends `account.getPrivacy`), the gift-auctions hint (its predicate sends a request), gift and giveaway service messages, the app update popup, Telegram Ads info sheets and channel monetization screens.

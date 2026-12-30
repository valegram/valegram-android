# Ads and Premium promotions

Valegram hides ads and unsolicited Premium promotions without changing what Telegram receives.

## The rule

Every request belongs to one of three classes:

- **load**: sent whatever the screen shows. Never touched.
- **render**: sent or downloaded only because an item is laid out, attached or drawn. A hidden item stays laid out, at 0 px or fully transparent, so this traffic still happens.
- **action**: sent only on a tap. A tap whose upstream result is a Premium promotion does nothing, so its follow-up requests (`help.saveAppLog premium.promo_screen_show`, preloads, promo videos) are skipped, as for a user who never tapped.

One exception: a channel ad's background emoji downloads only when the card is drawn, so it isn't fetched. It is decoration, not a report.

## What is hidden

- **Sponsored messages** in channels, groups, bot chats, search results and the News feed: collapsed to 0 px. The bot top panel is gone and the video-ad bulletin is invisible. Ad requests, ad media and `messages.viewSponsoredMessage` are still sent. Channel and News feed ads report a view as soon as the collapsed card is on screen.
- **The MTProto proxy sponsor row**: 0 px, but kept in the chat list, which feeds "Mark all as read" and paging.
- **Server suggestion banners** for Premium upgrades, restores, Christmas gifts, Premium for SMS and a low Stars balance. Hidden by not showing the banner, never with `help.dismissSuggestion`, which the official app sends only on a tap.
- **Unsolicited Premium, gift, Stars, wallet and affiliate nudges**, including the Saved Messages tags overlay, similar-channels locks, the empty-chat "Get Premium" greeting, Last Seen and folder-tags upsells, Premium results in Settings search, the Gift Market row in Settings, and the Premium bars in limit sheets.
- **Tap-triggered promotions**: the topic-icon emoji bulletin, the mini-app and emoji-status Premium sheets, the "only accepts messages from Premium" View buttons, and the emoji Unlock buttons and bulletins.
- **The "Trending Premium Stickers" row** and its fallback tab: 0 px, so their covers still download.

Left visible on purpose: PSA rows, the Subscribe button in the invite-restricted limit sheet, the "What is Telegram Premium?" link under Privacy › Messages, the remaining per-feature locks, and on a contact's birthday the gift hints (hiding them would skip the automatic 🎂 download).

## Channel ads and Telegram's terms

Telegram's API terms (3.3) forbid interfering with channel sponsored messages, and its rules ask for a view report once the ad text is fully on screen. Valegram keeps the whole pipeline with the card collapsed: it requests the ads, preloads the advertised post, downloads ad media and reports each view. The only sanctioned ways to stop ads entirely are Premium's "Do not show ads" switch, a successful report, and the owner switch for one's own channel.

## Gates not to reuse

- `premiumFeaturesBlocked()` and `premiumPurchaseBlocked()` also strip Premium stickers from panels, which changes downloads, and change video-ad logic.
- `BuildVars.IS_BILLING_UNAVAILABLE` wraps `payments.getStarGifts` on profile open.
- `isSponsoredDisabled()` and `disableAds()` stop the ad requests themselves, and `disableAds(true)` sends `account.toggleSponsoredMessages`.

## Leave alone

These aren't promotions, and their dismiss requests depend on being shown: NEWCOMER_TICKS, AUTOARCHIVE_POPULAR, CONVERT_GIGAGROUP, VALIDATE_*, BIRTHDAY_SETUP, the gift-auctions hint, gift and giveaway service messages, the app update popup, Telegram Ads info sheets and channel monetization screens.

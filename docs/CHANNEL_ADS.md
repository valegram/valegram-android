# Channel sponsored messages (13.4.6)

Paths are relative to `TMessagesProj/src/main/java/org/telegram/`; line numbers are for `a5fbd58f3`, before Valegram touched any of this code, so the behavior is upstream's. Valegram's hide (`a571edfaa`) is summarized in [ADS.md](ADS.md), Status.

## Summary

Telegram's API terms (ToS 3.3, quoted in §10) forbid interfering with channel sponsored messages. The sanctioned ways to stop seeing ads are the Premium setting, an owner switch and a per-ad report (§11 H1–H3).

## 1. Lifecycle

§2–§8 trace one channel ad step by step; §9 lists all resulting traffic.

## 2. Loading: `messages.getSponsoredMessages`

### Who calls it

`ChatActivity.addSponsoredMessages` (`ui/ChatActivity.java:26310`) is the only caller for channel ads. Its gate at `26311` returns early if any of these holds:

| Condition | Meaning |
| --- | --- |
| `sponsoredMessagesAdded` | Ads already inserted in this chat screen |
| `chatMode != 0` | Scheduled, pinned, saved, quick-reply and search modes |
| `!ChatObject.isChannel(currentChat) && !UserObject.isBot(currentUser)` | Only channels, supergroups (`isChannel` is true for them too) and bots |
| `!forwardEndReached[0]` | Newest posts not loaded yet |
| `isPremium() && isSponsoredDisabled()` | A Premium user turned ads off (§8.4) |
| `isReport()` | Chat open in report mode |

Comment threads and forum topics pass this gate: their `currentChat` is a supergroup and `chatMode` is 0. The server decides whether to send ads for them. A channel opened at an old unread post far from the bottom requests no ads until the user scrolls down to the newest post.

Call sites:
- the `messagesDidLoad` handler at `22812`, `22865` and `23022`, after each history batch;
- the `didLoadSponsoredMessages` notification at `23367-23368` (observer registered at `2953`). Without a fresh cache entry, the first call only sends the request and returns; this notification call then inserts the ads.

### The request and the cache

`MessagesController.getSponsoredMessages(long)` (`messenger/MessagesController.java:19906`):

- **Cache**: returns the cached entry while it is loading or under 5 minutes old (`19908`). Map: `sponsoredMessages` (`321`); entry type: `SponsoredMessagesInfo` (`945-950`: `messages`, `posts_between`, `loadTime`, `loading`).
- **Peer gate**: channels and bots only (`19911`).
- **Request**: `TL_messages_getSponsoredMessages` (`tgnet/TLRPC.java:58696`, constructor `0x3d6ce850`) with only `peer` set (`19919`). Only video ads set `msg_id` (`messenger/video/VideoAds.java:205`).
- **Empty answer or error**: removes the entry (`19992`) and posts no notification, so a channel without ads is asked once per qualifying load, not once per 5 minutes.
- **Non-empty answer**: stores users and chats (`19935-19938`). On the network thread, each `TL_sponsoredMessage` becomes a `TL_message` with ids counting down from `-10000000` (`19951`) and today's date, wrapped in a `MessageObject` (`19968-19983`). The UI thread then caches them and posts `didLoadSponsoredMessages` (`19998`).

### Response fields and what the client does with them

`TL_sponsoredMessage` (`tgnet/TLRPC.java:35709`, constructor `0x7dbf8673`), copied at `MessagesController.java:19969-19979`:

| Field | Used for |
| --- | --- |
| `random_id` | `sponsoredId`, the key for view, click and report |
| `title` | Card title |
| `message`, `entities` | Card text, including custom emoji |
| `url` | Link opened by taps; also parsed for the §3 preload |
| `button_text` | Card button label (`ui/Cells/ChatMessageCell.java:6997`) |
| `photo` | Small round sponsor image (`ChatMessageCell.java:7387`) |
| `media` | Large photo or video (`7392-7402`) |
| `color` | Accent color and background emoji (`ui/Components/ReplyMessageLine.java:313-316`) |
| `recommended` | "Recommended" label instead of "Sponsored" (`ChatMessageCell.java:7377`) |
| `can_report` | "Ad" label, "what's this?" link, ⋯ button, Report/Remove ads menu items |
| `sponsor_info`, `additional_info` | Menu header (§8.1) |
| `min_display_duration`, `max_display_duration` | Unused for channel ads; they belong to video ads |

`messages.sponsoredMessages` (`tgnet/TLRPC.java:10334`, `0x9aa4ce9f`) can also carry `posts_between`, `start_delay`, `between_delay` and `first_after_posts`. Channel ads use only `posts_between` (`MessagesController.java:19930`).

## 3. Preload of the advertised post

Before inserting ads, `addSponsoredMessages` matches each `url` against `https://t.me/<username>[/<post>]` (`ui/ChatActivity.java:26324`). If the username resolves to a user or chat already in memory (the response's own `chats`/`users`), it calls `MessagesController.ensureMessagesLoaded(did, postId, null)` (`26343`).

`ensureMessagesLoaded` (`messenger/MessagesController.java:21349`) loads 20 messages (30 on tablets) around the post, local database first (`21433-21437`). If the database has fewer than half, it fetches the history from the server (`loadMessagesInternal` with `fromCache = false`, `21408-21410`).

## 4. Insertion and placement

`addSponsoredMessages` sets `sponsoredMessagesAdded` (`26350`), stores `posts_between` (`26355`), and passes the ads to `processNewMessages(res.messages, false)` (`26359`), which adds them like incoming messages:

- **`posts_between` is 0 or absent**: the ad goes at index 0, the bottom of the chat, below the newest post.
- **`posts_between` is greater than 0**: `findAdPlace()` (`27227`, body `47100-47210`) picks a place between posts, starting at the unread marker, at least `posts_between + 1` posts and one screen height away from other ads. With no valid place, the ad is queued in `notPushedSponsoredMessages` (`27229-27236`) and retried after the next real messages arrive (`27556-27557`).
- **New posts arriving later** in a broadcast channel go above the ads, so the ads stay at the bottom (`27297-27300`, `getSponsoredMessagesCount` at `27766`).
- **Removal**: ads leave the list only after a report or hide (§8), through `removeFromSponsored` (`26363`) and `removeMessageWithThanos`.

`MessagesController.markSponsoredAsRead(long, MessageObject)` (`21452`) is a no-op upstream; its only line is commented out.

## 5. Rendering and render traffic

### What is drawn

The ad is a text message drawn as an "instant view" card: `drawInstantView = true; hasLinkPreview = true; drawInstantViewType = 1` (`ui/Cells/ChatMessageCell.java:6994-6998`). The card has:
- a label: "Ad" with a "what's this?" link when `can_report` is set, otherwise "Sponsored" or "Recommended" (`7372-7379`);
- the title, text and button (§2 Response fields);
- a small sponsor photo, or a large media item when `media` is present (`7387-7402`);
- side buttons: ✕ always, plus ⋯ when `can_report` is set (`6460-6464`).

### Visibility is a draw-time alpha

`ChatMessageCell.draw` reads `isSponsoredMessageHidden` and returns without drawing while its alpha is 0 (`17554-17557`); otherwise it draws through an alpha layer (`17561-17562`). The side buttons use the same alpha (`19127-19130`). `setSponsoredMessageVisible` (`549-551`) sets the state, with a 380 ms fade (`554-555`).

A cell laid out below the §6 line already takes its full height while transparent.

### Traffic caused by the cell

The cell builds its content only once attached to the window: `setMessageObject` defers `setMessageContent` until attach (`11953-11963`, then `5989-5993` on attach), and `photoImage` loads only while attached (`1893`). RecyclerView prefetch binds rows ahead of time without attaching them, so an unattached row loads no media.

| Traffic | When | Code |
| --- | --- | --- |
| Large photo download, always | Attach | `ChatMessageCell.java:8288-8296`; the condition ends with `\|\| currentMessageObject.isSponsored()` |
| Video autoplay stream | Attach | `8243-8254`, via `canDownloadMedia` (`8248`) |
| GIF or round-video download | Attach | `8262-8286`, via `canDownloadMedia` (`8268`, `8270`) |
| Ad media ignores auto-download settings | n/a | `messenger/DownloadController.java:619-621` (`canDownloadMedia`), `662-664` and `680-682` (`canDownloadMediaType`): `sponsoredMedia != null` wins over the user's presets |
| Small sponsor photo (`photo`) | Attach | Same `photoImage` path, small-image layout at `7387-7388` |
| Custom emoji in the text | Layout | `AnimatedEmojiSpan.update` at `7732` |
| Background emoji from `color.background_emoji_id` | Draw | `ui/Components/ReplyMessageLine.java:313-316`, via `ui/Cells/ChatMessageLinkPreview.java:150` |

All of this is **render** traffic: an attached cell causes it while still transparent, in upstream too, for example when the user stops scrolling with the ad just below the line.

## 6. Impression: `messages.viewSponsoredMessage`

The check runs in `ChatActivity.updateMessagesVisiblePart` (`ui/ChatActivity.java:16799`), called on every scroll and layout pass, for every visible cell (`16943-16949`):

```java
final float rTop = ViewPositionWatcher.computeYCoordinateInParent(messageCell, contentView);
final boolean isVisible = messageObject.viewsReloaded || rTop < contentView.getMeasuredHeight() - dp(9 + 32) - <bottom inset> - <bottom topic tabs> - inputIslandHeightCurrent;
messageCell.setSponsoredMessageVisible(isVisible, isVisible);
if (isVisible) markSponsoredAsRead(messageObject);
```

Showing the ad and reporting the impression are the same event.

- **Condition**: positional only; the cell's top edge is at least 41 dp above the input area. Alpha, pixels, duration and how much text is visible are not checked.
- **Request**: `markSponsoredAsRead(MessageObject)` (`38513-38525`) sends `TL_messages_viewSponsoredMessage{random_id}` (`tgnet/TLRPC.java:58681`, `0x269e3643`) and ignores the response.
- **Deduplication**: `MessageObject.viewsReloaded` (`messenger/MessageObject.java:252`), one view per ad object. Reopening the channel within the 5-minute cache reuses the object, so no second view is sent; after expiry, new objects come back and the next impression is sent again.
- **Visibility latch**: `viewsReloaded` also keeps the ad visible afterwards, even if it scrolls back below the line.

For a tall ad, the top-edge check fires earlier than Telegram's docs require (§10).

## 7. Clicks: `messages.clickSponsoredMessage`

`ChatActivity.logSponsoredClicked(MessageObject, boolean media, boolean fullscreen)` (`38271-38281`) sends `TL_messages_clickSponsoredMessage{flags, random_id}` (`tgnet/TLRPC.java:65325`, `0x8235057e`); the caller then opens the link, causing that link's usual traffic: a browser load, or for `t.me` links, resolving and loading the target chat or bot.

| User action | Flags | Code |
| --- | --- | --- |
| Card button | none | `didPressInstantButton` `43457`, sponsored branch `43604-43605` |
| Link or mention in the text | none | `didPressMessageUrl` `38306`, `38403`; `openClickableLink` `37919`, `37989`; long-press "Open" `45984` |
| Photo or GIF | `media` | `didPressImage` `43196`, branch `43302-43305`; then opens `url` |
| Video | `media` | `43328-43329`; then opens the video player |
| Video in the fullscreen viewer | `media`, `fullscreen` | `ui/PhotoViewer.java:20994` |
| Button in the fullscreen viewer | `fullscreen` | `ui/PhotoViewer.java:23212`, `23366` |
| URL in the menu header | none | `ui/ChatActivity.java:33358-33359` |

The app config key `sponsored_links_inapp_allow` (`messenger/AppGlobalConfig.java:342`) decides whether non-Telegram links open in the in-app browser.

## 8. Menu, info, report and hide

### 8.1 Menu

The menu opens from ⋯ (`didPressSponsoredInfo` → `createMenu`, `ui/ChatActivity.java:41356-41358`) or a long press. Items are built at `47287-47307`:

| Item | Shown when | Action | Traffic |
| --- | --- | --- | --- |
| Header with sponsor URL, `sponsor_info`, `additional_info` | Any of them is set (`32714`) | Tap opens the URL; long press copies | A click (§7) on the URL |
| Hide ad | Non-Premium, `!can_report`, Premium not blocked | `hideAds()` | §8.3 |
| About these ads | `can_report` | `RevenueSharingAdsInfoBottomSheet.showAlert` (`35968-35970`) | None until a link inside is tapped |
| Report ad | `can_report` | `ReportBottomSheet.openSponsored` (`35972-35974`) | §8.2 |
| Remove ads | `can_report`, Premium not blocked | `hideAds()` (`35976-35978`) | §8.3 |

The card's "what's this?" link opens the same info sheet (`ui/Cells/ChatMessageCell.java:3039` → `ui/ChatActivity.java:43903-43907`).

### 8.2 Report: `messages.reportSponsoredMessage`

`ReportBottomSheet.openSponsored` (`ui/ReportBottomSheet.java:977`) sends `TL_messages_reportSponsoredMessage{random_id, option=empty}` (`tgnet/TLRPC.java:35878`, `0x12cbf0c4`; `ReportBottomSheet.java:988-991`). The server replies with one of:
- **`sponsoredMessageReportResultChooseOption`**: the sheet shows the options, and each choice is sent again with its `option` bytes (`submitOption`, `273-279`).
- **`sponsoredMessageReportResultReported`**: an "Ad reported" bulletin; the ad is removed from the chat.
- **`sponsoredMessageReportResultAdsHidden`**: `disableAds(false)` updates the local flag without sending anything (`338`, `1057`), and the ad is removed.

### 8.3 ✕ button, Hide ad and Remove ads: `hideAds()`

`hideAds()` is at `ui/ChatActivity.java:36076-36087`. The ✕ reaches it through `didPressSponsoredClose` (`41339-41342`; cell `3125`, `4785`):

- **Premium**: an "Ad hidden" bulletin, then `disableAds(true)`, which sends `account.toggleSponsoredMessages{enabled=false}` (`messenger/MessagesController.java:22718-22728`). The ad is removed.
- **Not Premium**: opens `PremiumFeatureBottomSheet(PREMIUM_FEATURE_ADS)` (`36085`). Building that sheet downloads the "no_ads" Premium promo video (`ui/Components/Premium/VideoScreenPreview.java:226-264`), a tap-triggered promo of the kind the fork already suppresses elsewhere ([ADS.md](ADS.md), Status).

### 8.4 Turning ads off for the account

- **Flag**: `isSponsoredDisabled()` returns `!UserFull.sponsored_enabled` for the user's own `UserFull` (`messenger/MessagesController.java:22730-22734`).
- **Who can change it**: Premium users. The switch on the Premium Business screen (`ui/PremiumPreviewFragment.java:1454-1457`, toggle handler `843-859`) sends `account.toggleSponsoredMessages{enabled}`.
- **Effect**: the §2 gate (`ChatActivity.java:26311`) skips the whole channel-ad pipeline, so nothing in §2–§7 happens. The flag also gates video ads (`messenger/video/VideoAds.java:199`) and search ads (`ui/Adapters/DialogsSearchAdapter.java:1135`).

### 8.5 Turning ads off for a channel

An owner whose channel's boost level is at least `channel_restrict_sponsored_level_min` (default 30, `messenger/AppGlobalConfig.java:309`) can send `channels.restrictSponsoredMessages{restricted=true}` from the monetization screen (`ui/ChannelMonetizationLayout.java:1063-1065`). The client never checks the resulting `ChatFull.restricted_sponsored` before asking for ads; the server returns none.

## 9. All traffic for one channel ad

| # | Request or download | Class | When |
| --- | --- | --- | --- |
| 1 | `messages.getSponsoredMessages{peer}` | load | History reaches the newest post with no fresh cache entry (§2) |
| 2 | Local database, then server history around the linked post | load | Ads are inserted and the `url` points to a `t.me` post (§3) |
| 3 | Sponsor photo, ad photo/video/GIF, custom emoji | render | The cell is attached or laid out (§5) |
| 4 | Background emoji | render | The cell is drawn (§5) |
| 5 | `messages.viewSponsoredMessage{random_id}` | render (position) | Top edge passes the input line, once per ad object (§6) |
| 6 | `messages.clickSponsoredMessage{media?, fullscreen?, random_id}` and the link's own traffic | action | Taps (§7) |
| 7 | `messages.reportSponsoredMessage{random_id, option}` | action | Report flow (§8.2) |
| 8 | `account.toggleSponsoredMessages{enabled=false}` or the "no_ads" promo video | action | ✕, Hide ad, Remove ads (§8.3) |

The client sends no `help.saveAppLog` or other analytics for channel ads; requests 5–7 are the only ad-specific reports.

## 10. What Telegram requires

From [Telegram API Terms of Service](https://core.telegram.org/api/terms), fetched 2026-12-14:

> 3.3. If your app allows accessing content from Telegram channels, you must include support for official sponsored messages in Telegram channels and may not interfere with this functionality.

> 4.2. If you do not update the app to fix the highlighted issues within 10 days, we will have to discontinue your access to Telegram API ...

From [Sponsored messages](https://core.telegram.org/api/sponsored-messages):

> Each time the user opens a channel or a chat with a bot, messages.getSponsoredMessages must be called ... The result must be cached for 5 minutes.

> In channels, they must be displayed below all other posts in the channel, after the user scrolls further down, past the last message.

> Once the entire text of the ad is shown on the screen (excluding the button for channel ads), messages.viewSponsoredMessage must be called with the random_id of the sponsored message.

> ... Telegram cannot financially sustain third-party apps that do not display sponsored messages and they will have to be disconnected.

Documented ways for a user to stop seeing ads: the Premium setting (§8.4), a successful report that returns `AdsHidden` (`PREMIUM_ACCOUNT_REQUIRED` otherwise), and, for an owner, the channel switch (§8.5).

For Valegram: the ToS enforcement path is per app (`api_id`), and this fork sends the official `api_id` 4 and, since `a9878f4bf`, the official cert hash as `params.data` ([AUDIT.md](AUDIT.md) §1.1–1.2). A re-signed build still sends `__FIREBASE_FAILED__` as `device_token` (not fork-specific, [AUDIT.md](AUDIT.md) §1.5), and a server-requested Play Integrity verdict exposes the real cert ([AUDIT.md](AUDIT.md) §9), so a build whose ad traffic differs from the official client's can be linked to those signals.

## 11. Ways to hide an ad, and what each changes

Compared with upstream (§9 rows 1–5):

| # | Change | 1 load | 2 preload | 3–4 media | 5 view | Notes |
| --- | --- | --- | --- | --- | --- | --- |
| H1 | Premium "Do not show ads" (no code change) | gone | gone | gone | gone | Same traffic as any official Premium user with ads off |
| H2 | Owner switch for your own channel (no code change) | sent, empty answer | gone | gone | gone | Boost level ≥ 30 |
| H3 | Report each ad (no code change) | same | same | same | same | Server-side; may hide ads for Premium users |
| H4 | Keep the cell, never draw it: 0 px height, or alpha 0 forever | same | same | 3 same; 4 gone (draw-only) | **sent for an ad nobody saw** | The §6 position check ignores drawing, so a view is reported anyway; a 0 px ad at the bottom never passes the §6 line, so that form also needs `isVisible` forced (as `a571edfaa` does) |
| H4b | H4, plus skip `markSponsoredAsRead` | same | same | 3 same; 4 gone (draw-only) | gone | Media is downloaded and never shown. Breaks ToS 3.3 |
| H5 | Keep the request, don't insert: return before `processNewMessages` at `26359` | same | same if the return comes after the loop | gone | gone | Breaks ToS 3.3 |
| H6 | Skip `addSponsoredMessages` entirely | gone | gone | gone | gone | Looks like H1 on the wire, but `sponsored_enabled` stays true and the account isn't Premium. Breaks ToS 3.3 |
| H7 | Keep the ad; make ✕ / Hide ad / Remove ads do nothing for non-Premium users | same | same | same | same | Removes only the promo sheet and its "no_ads" video download (§8.3) |

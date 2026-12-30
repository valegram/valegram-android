# Valegram Android

A bullshit-free Telegram fork: secure, reproducible, invisible to Telegram servers.

- All ads removed
- Premium emojis hidden
- Premium stickers hidden
- All app icons unlocked
- Profile picture animations disabled
- Account limit raised to 32
- Premium annoyances removed
- Gifts, rating system and crypto balance hidden
- Screenshots and screen recording allowed in all chats and channels
- Recognized text of voice messages is not sent unless you turn it on (checkbox next to the text of a paused recording)
- Messages and chats deleted by others, by a timer or in a secret chat stay on your device, still unread until you read them, and Telegram is never asked about them again (Chat Settings, Keep Deleted Messages)
- Stories hidden by default: no stories row and no rings around avatars (Chat Settings, Hide Stories)

**[Download Valegram for Android](https://git.valegram.org/valegram/valegram-android/releases/latest)** · **[See fork's commits](https://git.valegram.org/valegram/valegram-android/compare/upstream...main)**

> [!IMPORTANT]
> Valegram uses the upstream Telegram Android code and **official api\_id and api\_hash**. Valegram spoofs client checks where possible and falls back to emulating a de-Googled Android phone where not possible. Still, **beware that Telegram might randomly ban your account** simply over Durov's childish kicks, as it so often does for plenty of other ambiguous reasons. If that bothers you, migrate to [Telement](https://git.hloth.dev/telement/telement-desktop), which also doesn't leak your non-e2ee messages to the Russian FSB[\[1\]](https://istories.media/stories/2025/06/10/kak-telegram-svyazan-s-fsb/)[\[2\]](https://rys.io/en/179.html)[\[3\]](https://t.me/vchk_ogpu/588).

> [!NOTE]
> Updates: Valegram merges upstream updates as soon as possible, but only after a thorough diff investigation and supply chain audit to exclude any new client detection surface.

## Known issues

- Paid SMS login and account registration do not work because of Play Integrity and other hardware attestation
- SIM verification by SMS, which Telegram can require for Indian numbers, does not work; verify the SIM in the official app
- With more than 4 accounts signed in, push registration links them in a way the server can detect
- With both apps installed, Android asks which one opens `tg:` links, and both show Telegram's name and icon
- With contact sync on in both apps, each can import people the other wrote to the phone book
- On Android 10 and older both apps use the same `Telegram` folder, so clearing the cache in one also deletes the other's downloads
- Cast from one app at a time

## Building

Follow the [upstream guide](https://github.com/TelegramMessenger/Telegram-Android/tree/master#compilation-guide) and [docs/AUDIT.md](docs/AUDIT.md).

## License

[GPL-2.0](./LICENSE)

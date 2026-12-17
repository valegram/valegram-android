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

**[Download valegram-13.4.6.apk](https://git.hloth.dev/valegram/valegram-android/releases/download/valegram-13.4.6-2/valegram-13.4.6.apk)** · **[See fork's commits](https://git.hloth.dev/valegram/valegram-android/compare/upstream...master)**

> [!Important]
> Valegram uses the upstream Telegram Android codebase and **the official client's api\_id and api\_hash**, and spoofs every way Telegram servers can detect it. Where spoofing is impossible (Play Integrity and other hardware attestation), it pretends your device is a de-Googled Android phone, so Valegram does not support paid SMS login and account registration. Still, **beware that Telegram might randomly ban your account** simply over Durov's childish kicks, as it so often does for plenty of other ambiguous reasons. If that bothers you, migrate to [Telement](https://git.hloth.dev/hloth/telement), which also doesn't leak your non-e2ee messages to the Russian FSB[\[1\]](https://istories.media/stories/2025/06/10/kak-telegram-svyazan-s-fsb/)[\[2\]](https://rys.io/en/179.html)[\[3\]](https://t.me/vchk_ogpu/588).

Valegram merges upstream updates as soon as possible, after a thorough diff investigation and supply chain audit to exclude any new client detection surface.

## Building

Follow the [upstream guide](https://github.com/TelegramMessenger/Telegram-Android/tree/master#compilation-guide) and [docs/AUDIT.md](docs/AUDIT.md).

## License

[GPL-2.0](./LICENSE)

# Glyphboard

An Android keyboard built around fast access to special characters. The layout and colours follow the
classic "symbol hints on every key" style: every letter carries a symbol you can long-press or swipe up
for, and a symbol panel holds pages of punctuation, brackets, arrows, maths, numbers, shapes, currency,
Greek and accented letters.

## Features

- **QWERTY with symbol hints**: `q`–`p` carry `1`–`0`; `a s d f g h j k l` carry `@ * + - = / # ( )`;
  `z x c v b n m` carry `' : " ? ! ~ …`.
- **Long-press panels**, as on the reference keyboard: the hint symbol is pre-selected next to the
  uppercase letter; `a e i o u s c v b n` also offer accents (`ã å æ ā á ǎ à â ä`, `ç`, `ñ`, `ß`, `œ ø`,
  `¿ ¡`, …). Slide to choose, release to type. Long-press delay goes down to 120 ms.
- **Swipe up** on a letter to type its hint at once.
- **Symbol panel** (`?123`): category tabs (recent, `1?#`, `( )`, arrows, maths, ①, shapes, currency, Greek,
  accented letters). Swipe sideways to change page; `(` and `)` hold `[ < {` and `] > }`.
- **Number pad** (`12 34` key, or long-press `?123`); number fields open it automatically.
- **Emoji**: every emoji the phone can draw, by category, with skin tones on long-press and a recent tab.
  Long-press or swipe up on the `☺,` key.
- **Word suggestions** for English and Brazilian Portuguese (accent-insensitive: `nao` → `não`), with simple
  typo correction and learning of your own words (on the device only; long-press a suggestion to forget it).
- **Clipboard history** (kept for an hour, pinned clips stay; passwords are never kept), with undo on delete.
- **Editing panel**: arrows, selection mode, select all, copy, cut, paste, undo, redo, Home, End.
- **Gestures**: slide on the space bar to move the cursor; swipe left on backspace to select words to delete;
  long-press space to show or hide the top bar (tools and suggestions; hidden by default); double-space types `. `; double-tap or long-press shift for caps lock.
- Auto-capitalisation, the Enter key adapts to the field (search, send, next, done), themes
  (blue grey, black, light, follow system), key height, number row, vibration and sound.

## Build

Requires JDK 17+ and the Android SDK (platform 37, build-tools 37).

Updates only install over an existing copy (keeping its settings) when they are signed with the same key.
Release builds use the key named in `keystore.properties` (not in git):

```properties
storeFile=/path/to/glyphboard.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Without that file, release builds fall back to the local debug key.

```sh
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Then open **Glyphboard** from the launcher and follow the two setup steps.

## Data sources

- Word lists: [FrequencyWords](https://github.com/hermitdave/FrequencyWords) by Hermit Dave,
  CC BY-SA 4.0, derived from OpenSubtitles. Regenerate with `tools/gen_dict.py`.
- Emoji: Unicode [emoji-test.txt](https://unicode.org/Public/emoji/latest/emoji-test.txt). Regenerate with
  `tools/gen_emoji.py`.
- Icons: Material icon shapes (Apache 2.0).

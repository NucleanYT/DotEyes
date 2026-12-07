# Dot Eyes 👀

Two big Nothing-style dot-matrix eyes that watch you through the front camera and react.
The same eyes also show on the back **Glyph Matrix** of the Nothing Phone (4a) Pro.

## What they do

| You… | The eyes… |
|---|---|
| move around | follow you |
| tilt your head | tilt too |
| **wave** (beside your face, a few times) | **wave back** with a dot hand and look happy |
| smile | smile back (^ ^) |
| wink / close your eyes | copy you |
| get really close | look surprised |
| shake your head "no" | look sad |
| nod "yes" | bounce happily |
| walk away | look around, get sleepy, fall asleep (Zzz) |
| come back | wake up surprised, then happy |
| tap the screen | giggle |
| shake the phone | get dizzy and grumpy |

Everything runs on the phone: the camera picture never leaves it, no internet needed.

## Update button

Tap **↻ update** (top-right). The app checks the newest
[release](https://github.com/NucleanYT/DotEyes/releases/latest), downloads it and installs it
over itself (Android asks you to confirm; the first time it also asks to allow "install unknown apps").

## Build

Every push to `main` builds the APK on GitHub Actions and publishes it as a release
(`build-<number>`), which is what the Update button downloads.
You can also grab `DotEyes.apk` from the [Releases page](https://github.com/NucleanYT/DotEyes/releases).
The workflow downloads Nothing's Glyph Matrix SDK by itself.

## Tweaks

| Want to… | Change |
|---|---|
| Dot size / count | `DOTS_ACROSS` in `DotEyesView.java` |
| Eye size/spacing | `EyeRenderer.screen()` |
| How fast it falls asleep | timings in `Brain.update()` |
| Wave sensitivity | `ReversalCounter(0.05f, …)` and `DIFF` in `WaveDetector.java` |
| Glyph brightness | `2047` in `MainActivity.drawGlyph()` |

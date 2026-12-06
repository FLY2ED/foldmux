# foldmux

**Your tmux workspace, made for foldables.**
Fold it for one pane. Unfold it for the whole layout.

![foldmux demo: fold for one pane, unfold for the real tmux split](docs/demo.gif)

foldmux is an Android tmux client built for foldable phones like the Galaxy Z Fold.
It connects straight to your machine over SSH and drives tmux in control mode,
so every pane is a real terminal, not a screenshot.

Direct SSH. No account, no relay. Credentials stay in the Android Keystore.

[한국어](README.ko.md)

## Features

- **Fold → one pane, full width.** On the cover screen the pane you're looking at is zoomed with tmux, so it gets the whole width. Swipe for the next window.
- **Unfold → the real split.** Open the phone and you see the exact tmux layout, with every pane live. Drag the dividers to resize.
- **Keys you actually need.** Esc, Tab, Ctrl-C, arrows and a tmux prefix key in a bar you can edit. A shortcut sheet for tmux, shell and coding-agent commands.
- **Write, then send.** Compose longer input in a real text field (Korean IME friendly) and send it to the pane in one go.
- **See who's waiting.** The session list marks panes whose program is asking for approval.
- **Stays connected.** Reattaches the moment you reopen the phone, keeps the last screen while reconnecting, and tells you right away when the network or Tailscale is off instead of retrying forever.
- **Works with Tailscale.** Password, SSH key, or Tailscale SSH. Host keys are checked and pinned on first connect.

## Requirements

- Android 10 or newer. Designed for foldables, works on any phone.
- A machine you can SSH into with tmux 3.x installed.

## Install

Early beta. Grab the APK from [Releases](../../releases). A Play Store test track is on the way.

## Build

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/app-debug.apk`.

## License

MIT. Bundled fonts keep their own licenses (see `app/src/main/assets/fonts` and `licenses`).

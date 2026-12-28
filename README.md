<div align="center">

<img src="assets/brand/out/logo-256.png" width="120" alt="Apsis Client logo">

# Apsis Client

A Minecraft launcher and client for Mac and Windows, with built-in mods, music and friends.

**[Download the latest version](https://github.com/ApsisClient/apsis-client/releases/latest)** · **[Connect your apps](CONNECT.md)** · **[Is it safe?](#is-it-safe)**

<img src="docs/images/play.png" width="800" alt="The Play page with three Minecraft profiles">

</div>

## What it does

- **Any Java version.** Play releases, snapshots and old versions, with Fabric or Forge.
- **Built-in mods.** Keystrokes, CPS, FPS, zoom, waypoints, armor status, a custom crosshair and more. Press **Right Shift** in the game to change them.
- **More mods.** Search Modrinth and install with one click.
- **Bedrock on Mac.** Download and play Bedrock from the same app, with its own mods and menu. Press **⌘⇧B** in the game to change them, and set your own key for any mod. Every screen can have the Apsis look.
- **Friends.** See who's online and send messages.
- **Music.** Control Spotify from the launcher or in the game (needs Spotify Premium).
- **Automatic updates.** Apsis tells you when a new version is ready.

| Java mods | Bedrock mods |
|---|---|
| <img src="docs/images/mods-java.png" alt="Switches for the Java mods"> | <img src="docs/images/mods-bedrock.png" alt="Graphics presets and switches for the Bedrock mods"> |

## Install

You need your own copy of Minecraft. You sign in on Microsoft's own page.

### Mac (Apple Silicon: M1 or newer)

1. Download the file ending in `mac-arm64.dmg` from the [latest release](https://github.com/ApsisClient/apsis-client/releases/latest).
2. Open it and drag **Apsis Client** to Applications.
3. Open Apsis. The first time, macOS blocks it because it isn't registered with Apple. If you trust this download, go to **System Settings → Privacy & Security** and click **Open Anyway**.

### Windows 10 or 11 (64-bit)

1. Download the file ending in `win-x64-Setup.exe` from the [latest release](https://github.com/ApsisClient/apsis-client/releases/latest).
2. Run it. Windows may show "Windows protected your PC" because the app isn't code-signed. If you trust this download, click **More info → Run anyway**.

To use it without installing, download `win-x64.zip` instead.

## Is it safe?

You don't have to take our word for it: **Apsis is open source**, and all the code is right here. Anyone can read it or [build it](docs/DEVELOPMENT.md).

- **No ads, analytics or tracking.** See [what Apsis stores and which services it uses](PRIVACY.md).
- **Your passwords.** You type them on Microsoft's, Spotify's or Discord's own page, and Apsis doesn't store them.
- **Signed updates.** Apsis refuses an update that wasn't signed with the project's key.
- **Why there's a warning the first time.** Apsis doesn't have a paid Apple or Microsoft certificate. [Here's how to check your download](SECURITY.md).

## Connect your apps

The **[connection guide](CONNECT.md)** shows how to connect Microsoft, Spotify, Discord, Friends and Bedrock, and how to bring your settings from Lunar Client (if you have it).

## Which versions have the built-in mods?

| Minecraft | Built-in mods |
|---|---|
| Java 26.1 to 26.4.1 | Yes (Fabric) |
| Java 1.20 to 1.21.11 | Yes (Fabric) |
| Java 1.8.9 and 1.7.10 | Yes (Forge) |
| Other Java versions | No, but they still play |
| Bedrock on Mac | Yes, a separate set. Needs macOS 15 or newer and an internet connection |
| Bedrock on Windows | No. Apsis opens the normal Minecraft for Windows |

## Good to know

- **Servers have their own rules.** Check them before you join. Freelook is off on servers until you allow it, because some servers, like Hypixel, don't.
- **Your sign-ins stay on your computer.** Your Minecraft and Xbox sign-ins are stored encrypted.
- **Something not working?** [Open an issue](https://github.com/ApsisClient/apsis-client/issues) and say which version and computer you have. Issues are public, so don't post passwords or sign-in codes.

---

Apsis Client is open source under the [MIT licence](LICENSE). It isn't made by or connected to Mojang, Microsoft, Spotify, Discord or Lunar Client.

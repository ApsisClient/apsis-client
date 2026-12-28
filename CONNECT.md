# Connect your accounts and apps

Only a Microsoft account is needed to play. Everything else is optional.

| App | What you get | Time |
|---|---|---|
| [Microsoft](#microsoft-java-edition) | Play Java Edition | 1 minute |
| [Bedrock on Mac](#bedrock-on-mac) | Play Bedrock in Apsis | A few minutes, plus downloads |
| [Spotify](#spotify) | Control your music from Apsis and in the game | 5 minutes |
| [Discord](#discord) | Show what you're playing on your profile | 2 minutes |
| [Friends](#friends) | See who's online and send messages | 1 minute |
| [Lunar Client](#lunar-client) | Copy your settings and mods | 1 minute |

> **Stay safe:** never send anyone a password, a sign-in code or a "client secret". Apsis never asks for a client secret.

## Microsoft (Java Edition)

You need an account that owns Minecraft: Java Edition.

1. In Apsis, open **Play** and click **Sign in with Microsoft**.
2. Sign in on the Microsoft page that opens.
3. Choose a profile and click **Play**.

To add another account, go to **Settings → Microsoft account → Add account**.

## Bedrock on Mac

You need an Apple Silicon Mac (M1 or newer) with macOS 15 or newer, and an account that owns Minecraft for Windows. On Windows, you don't need these steps: Apsis opens the normal Minecraft for Windows.

1. Open **Settings** and find **Bedrock**.
2. Next to **Set up**, click **Set up** and wait for the download.
3. Next to **Microsoft Store**, click **Sign in**. This lets Apsis download the game you own.
4. Next to **Xbox**, click **Sign in**, then **Copy code and open page**. Paste the code on Microsoft's page, and use the same account. You need this for servers, Realms and friends.
5. Open **Play**, switch to **Bedrock** at the top right, click **Download** next to a version, then **Play**.

Only enter a code that you asked for yourself in Apsis.

## Spotify

You need **Spotify Premium**. Spotify asks each person to make a small free "app" on its website. You don't have to write any code.

**On Spotify's website**

1. Open the [Spotify developer dashboard](https://developer.spotify.com/dashboard) and log in with your normal Spotify account.
2. Click **Create app**.
3. For the name and description, type anything, such as "My Minecraft music".
4. Under **Redirect URI**, add this exactly:

   ```
   http://127.0.0.1:8888/callback
   ```

5. If it asks which API you'll use, choose **Web API**.
6. Read and accept Spotify's terms, then click **Save**.
7. Copy the **Client ID**. Leave the client secret alone.

**In Apsis**

1. Go to **Settings → Spotify**.
2. Paste the Client ID and click **Save**.
3. Click **Sign in** and allow access on Spotify's page.
4. Play a song in Spotify. It now shows under **Music**.

<img src="docs/images/settings.png" width="800" alt="The Spotify and Discord sections in Apsis Settings">

**Sharing with a friend:** a friend can use your Client ID if you first add them under **User Management** in your Spotify app. Spotify allows up to five people besides you.

## Discord

This shows "Playing Apsis Client" on your Discord profile. The Discord app must be open on the same computer.

1. Open the [Discord Developer Portal](https://discord.com/developers/applications) and click **New Application**.
2. Name it **Apsis Client**. Discord shows this name on your profile.
3. On **General Information**, copy the **Application ID**.
4. In Apsis, go to **Settings → Discord**, paste the ID and click **Save**.
5. Make sure **Enable Discord Rich Presence** is ticked.

To keep your server private, tick **Hide the server address**.

An Application ID isn't secret, so friends can use the same one for this.

### Voice controls (optional)

These show who's talking and let you mute from the game. Discord limits this feature, so it might not work for you.

1. In your application on Discord's website, open **OAuth2** and turn on **Public Client**.
2. Add this redirect and save:

   ```
   http://127.0.0.1
   ```

3. In Apsis, go to **Settings → Discord** and click **Connect voice**.
4. Click **Authorize** in the Discord window.

Use your own application for this. Discord only lets the application's owner and invited testers try it.

## Friends

You don't need another account.

1. Sign in with Microsoft if you haven't yet, open **Friends** and click **Join Friends**. Your name there is your Minecraft username.
2. Type a friend's username or friend code and click **Add**.
3. Your friend opens **Friends** and clicks **Accept**.

To keep your server private, tick **Hide which server I'm on**.

## Lunar Client

This copies your things into Apsis. Nothing in Lunar is changed.

- **Settings, keybinds, resource packs and servers:** go to **Settings → Import from Lunar Client**.
- **Mods:** go to **Mods** and click **Import Mods from Lunar Client**.

## Something not working?

| Problem | Try this |
|---|---|
| Spotify says the redirect URI is wrong | It must be exactly `http://127.0.0.1:8888/callback`. `localhost` doesn't work. |
| Spotify signs in, but nothing plays | Open Spotify and play any song once, then try again. |
| Spotify buttons don't work | Check that the account has Premium. If you use someone else's Client ID, ask them to add you under **User Management**. |
| Discord doesn't show the game | Open the Discord app, not the website. Check the Application ID, and that activity sharing is on in Discord's settings. |
| Apsis says your Microsoft session ended | Sign in again. This happens after a password change or a long break. |
| Bedrock won't start | Check your internet connection. Bedrock checks that you own the game each time it starts. |

Still stuck? [Open an issue](https://github.com/ApsisClient/apsis-client/issues). Issues are public, so don't post passwords or codes.

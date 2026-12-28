# Privacy

Apsis has no ads, analytics or tracking.

## What stays on your computer

- Your Minecraft, Xbox, Spotify and Discord sign-ins, encrypted with the macOS Keychain or Windows DPAPI.
- Your profiles, worlds, mods and settings.
- On Mac, the Microsoft Store sign-in used to download Bedrock. It's a private file kept by the downloader (`xodus-cli`), and it isn't encrypted.

You type your password on Microsoft's, Spotify's or Discord's own page. Apsis doesn't store it.

## What Apsis connects to

| Service | Why |
|---|---|
| Microsoft, Xbox and Mojang | Sign-in, checking that you own the game, downloading it |
| Fabric, Forge and Modrinth | Mod loaders and mods |
| GitHub | Apsis updates, and the Bedrock engine on Mac |
| Spotify | Only if you connect it |
| Discord | Only through the Discord app on your computer, and Discord's own sign-in for voice controls |
| Supabase | Friends, only if you pick a username |

## Friends

If you use Friends, this is stored on the project's Supabase database:

- your username and friend code
- whether you're online, your Minecraft version, and the server you're on (you can hide the server)
- your friends list and messages

Only you and your friends can see your status, and only the two people in a chat can read it through the app. Messages are **not end-to-end encrypted**: the person who runs Apsis could read them in the database. Don't send passwords or anything secret.

The code for this is in [`src/friends.js`](src/friends.js) and the access rules are in [`supabase/schema.sql`](supabase/schema.sql).

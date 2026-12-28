# Security

## Check it yourself

- **Read the code.** Sign-in is in [`src/launcher/auth.js`](src/launcher/auth.js), updates are in [`src/updater.js`](src/updater.js), and [PRIVACY.md](PRIVACY.md) lists every service Apsis uses.
- **Build it yourself** instead of using a download. The steps are in the [README](README.md#run-build-and-install).
- **Check a download.** GitHub shows a SHA-256 code next to each file on the [releases page](https://github.com/ApsisClient/apsis-client-releases/releases). Compare it with your copy:
  - Mac: `shasum -a 256 <file>`
  - Windows: `certutil -hashfile <file> SHA256`

Updates are signed, and Apsis refuses one that wasn't signed with the project's key. The first download isn't signed with an Apple or Microsoft certificate, which is why your computer shows a warning.

Only download Apsis from [ApsisClient/apsis-client-releases](https://github.com/ApsisClient/apsis-client-releases/releases/latest).

## Report a problem

Found a security problem? Please report it privately: open the **Security** tab of this repository and click **Report a vulnerability**. Don't put it in a public issue.

// Project settings that ship inside every build. Everything here is PUBLIC: never put a GitHub token,
// a Supabase "service_role" / "sb_secret_" key or any other secret in this file.
module.exports = {
  updates: {
    // The GitHub repository whose Releases hold the downloads, as "owner/name". Empty = updater off.
    // `npm run release:setup -- owner/name` fills in both values.
    repo: 'ApsisClient/apsis-client-releases',
    // Checks the signature on latest.json. The matching private key stays in your macOS Keychain.
    publicKey: 'MCowBQYDK2VwAyEAIFH5FhTcO9uNFIEHqrKErw6ADczEADpB1v7g7J4OVbE=',
  },
  friends: {
    // Supabase → Project Settings → API. Empty = the Friends tab runs in offline demo mode.
    supabaseUrl: 'https://ejwvvghpfvxctcjquqza.supabase.co',      // https://abcdefghijkl.supabase.co
    supabaseAnonKey: 'sb_publishable_DI3xETLDnkLJG5LuxpfHwQ_fo-UHqcy',  // the public "anon" (eyJ…) or "publishable" (sb_publishable_…) key
  },
};

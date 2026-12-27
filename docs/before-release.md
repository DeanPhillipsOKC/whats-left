# Before release

What's Left is a personal prototype for one phone, so some things are deliberately loose. This list records them. Nothing here blocks work now. Go through it before anyone else gets the app, including through Google Play.

When you take a shortcut that is only fine for one person, add it here in the same change.

| Shortcut | Why it is fine now | Before release |
| --- | --- | --- |
| The app has the internet permission. ML Kit's telemetry library (`transport-backend-cct`) adds it; the game itself makes no network calls | Only Dean uses it | Decide whether to remove it in the manifest merge. If it stays, disclose what the library sends in the privacy policy and the Play data safety form |
| Minimum API 36, tested on a Pixel 10 Pro XL only | One target phone | Pick supported phones, lower the minimum, and test phones without on-device AI |
| The planned check on AI text is only a blocked-word list | Only Dean reads it | Review Google Play's rules for AI-generated content |
| Debug builds. GitHub signs them with one shared debug key, kept in the repo's `DEBUG_KEYSTORE_BASE64` secret. Any other machine uses its own | Installed by hand | Create a release key, store it safely, and never commit it |
| The probe app calls Anthropic's API straight from the phone, with a key that Dean types in. The game itself has no AI, key or backend | Only Dean uses the probe, with his own key and a stop at $5 | If the game gets AI, a public release needs a small backend that holds the API key, a daily cap for each player, an overall spending cap, and a privacy policy that says what is sent |
| No license file in the public repo | Nobody else is contributing | Choose a license, or keep all rights reserved on purpose |

# Before release

What's Left is a personal prototype for one phone, so some things are deliberately loose. This list records them. Nothing here blocks work now. Go through it before anyone else gets the app, including through Google Play.

When you take a shortcut that is only fine for one person, add it here in the same change.

| Shortcut | Why it is fine now | Before release |
| --- | --- | --- |
| Minimum API 36, tested on a Pixel 10 Pro XL only | One target phone | Pick supported phones, lower the minimum |
| Debug builds. GitHub signs them with one shared debug key, kept in the repo's `DEBUG_KEYSTORE_BASE64` secret. Any other machine uses its own | Installed by hand | Create a release key, store it safely, and never commit it |
| No license file in the public repo | Nobody else is contributing | Choose a license, or keep all rights reserved on purpose |

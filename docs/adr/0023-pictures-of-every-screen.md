# 0023: Pictures of every screen

Date: 2026-12-27
Status: Accepted

**Context.** Agents cannot run the app, so nobody but Dean saw a screen before it was merged.

**Decision.**
- `ScreensTest` in `:app` draws eight moments with Robolectric and compares them with `docs/screens`. It is part of `./gradlew build`. `-PdrawScreens` redraws them.
- Robolectric, Compose's test library and JUnit's vintage engine are used in tests only. There is no screenshot library: comparing two pictures takes a few lines, and a plugin would be one more thing to keep in step with the Android Gradle plugin.
- The moments come from real runs, played by tapping any button. A search from seed 1 takes the first moment that fits, such as four of the dead in the room. It always finds the same one, and still finds one after the rules or numbers change. The price is that such a change can also change pictures.
- A color may differ by 3 out of 255, because machines can round differently. Anything more fails, and the new picture is saved in `app/build/screens`. GitHub uploads it.
- The size is that of a Pixel 10 Pro XL, at two thirds of its pixels. The clock and navigation bars are left blank, at a rough 48 and 24 dp. Their real sizes have not been measured on the phone.
- Gradle fetches the Android that Robolectric runs, so it is cached and the test needs no network. Its version in `libs.versions.toml` has to change together with Robolectric's. If it is wrong, the test names the file it wants.

**Consequences.** The pictures show layout, not touch, speed or how it feels. Robolectric brings its own fonts, which can differ a little from the phone's.

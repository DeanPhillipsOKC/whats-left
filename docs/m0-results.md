# Milestone 0 results

Measured on Dean's phone with the probe app, `:tools:probe`. **Partly measured.**

## How to run it

1. Note the battery level.
2. Tap **Check the model**. If the status is "not downloaded yet", tap **Download the model** on Wi-Fi, then check again.
3. Turn on airplane mode, with Wi-Fi off too, and tap **Speed test**. It sends 60 requests and can be stopped at any time without losing results.
4. Tap **Quota test** and leave the app open. If you leave, it pauses until you come back. It stops by itself at the first busy or battery-quota error, or after 300 requests.
5. Tap **Copy results** and paste them below.

Run the speed test before the quota test. Once the quota is used up, the speed test cannot run until the phone allows more.

## Results

### First run, 2026-12-26

Partial: both tests ended when the app left the screen, and airplane mode was off.

- **Known:** model name, token limit, features, and that requests are refused when the app is not on screen.
- **Early sign only:** speed, from 7 timed requests.
- **Still missing:** the full speed test, airplane mode, and the usage limit.
- **Odd:** the status was "not downloaded yet", but requests worked within minutes and no download was logged in the probe.

```
== Model check, 2026-12-26T13:22 ==
Pixel 10 Pro XL, Android 17 (CP4A.261205.008.B3), AICore 26.11.12.4.release.prod_aicore_20261112.00_RC04
Airplane mode: off, network: connected
Status: not downloaded yet
Base model: nano-v4-full
Token limit: 32768
Features: FUNCTION_CALLING, PREFIX_CACHING, STRUCTURED_OUTPUT, SYSTEM_PROMPT, THINKING_MODE
Structured output: supported

== Speed test, 2026-12-26T13:22 ==
Pixel 10 Pro XL, Android 17 (CP4A.261205.008.B3), AICore 26.11.12.4.release.prod_aicore_20261112.00_RC04
Airplane mode: off, network: connected
small 1/20: 248 in, 233 out, first words 0.6 s, total 7.4 s, 34.2 tokens/s
medium 1/20: 741 in, 218 out, first words 0.6 s, total 7.2 s, 33.1 tokens/s
large 1/20: 1483 in, 271 out, first words 0.7 s, total 8.4 s, 35.2 tokens/s
small 2/20: 248 in, 260 out, first words 0.4 s, total 7.2 s, 38.0 tokens/s
medium 2/20: 739 in, 226 out, first words 0.5 s, total 7.0 s, 35.1 tokens/s
large 2/20: 1465 in, 274 out, first words 0.7 s, total 7.9 s, 38.3 tokens/s
small 3/20: 254 in, 326 out, first words 0.3 s, total 9.2 s, 36.5 tokens/s
medium 3/20: FAILED after 0.1 s, BACKGROUND_USE_BLOCKED ([ErrorCode 30] Background usage is blocked. Please use the API when your app is in the foreground instead.)
Speed summary (ended by BACKGROUND_USE_BLOCKED)
small: 3 of 3 worked, failures: none, cut off: 0
  middle value: 248 in, 260 out, first words 0.4 s, total 7.4 s, 36.5 tokens/s
  slowest total: 9.2 s
medium: 2 of 3 worked, failures: 1 BACKGROUND_USE_BLOCKED, cut off: 0
  middle value: 740 in, 222 out, first words 0.5 s, total 7.1 s, 34.1 tokens/s
  slowest total: 7.2 s
large: 2 of 2 worked, failures: none, cut off: 0
  middle value: 1474 in, 273 out, first words 0.7 s, total 8.2 s, 36.8 tokens/s
  slowest total: 8.4 s

== Quota test, 2026-12-26T13:25 ==
Pixel 10 Pro XL, Android 17 (CP4A.261205.008.B3), AICore 26.11.12.4.release.prod_aicore_20261112.00_RC04
Airplane mode: off, network: connected
quota 1: 756 in, 310 out, first words 0.5 s, total 9.0 s, 36.5 tokens/s
quota 2: 737 in, 285 out, first words 0.5 s, total 7.9 s, 38.7 tokens/s
quota 3: 720 in, 264 out, first words 0.5 s, total 7.5 s, 37.9 tokens/s
quota 4: 733 in, 289 out, first words 0.5 s, total 8.9 s, 34.6 tokens/s
quota 5: FAILED after 0.1 s, BACKGROUND_USE_BLOCKED ([ErrorCode 30] Background usage is blocked. Please use the API when your app is in the foreground instead.)
Quota summary: Gave up before any limit: BACKGROUND_USE_BLOCKED
Requests that worked: 4, other failures: 1, time: 33.4 s
```

# Milestone 0 results

> **Closed on 2026-12-29.** There is no AI in the game ([ADR 0056](adr/0056-no-ai.md)), and the probe app is gone. This page stays as history.

Measured on Dean's phone with the probe app, `:tools:probe`. **Complete for plain text.** Structured output is supported but has not been tried.

## How to run it

1. Note the battery level.
2. Tap **Check the model**. If the status is "not downloaded yet", tap **Download the model** on Wi-Fi, then check again.
3. Turn on airplane mode, with Wi-Fi off too, and tap **Speed test**. It sends 60 requests and can be stopped at any time without losing results.
4. Tap **Quota test** and leave the app open. If you leave, it pauses until you come back. It stops by itself at the first busy or battery-quota error, or after 300 requests.
5. Tap **Copy results** and paste them below.

Run the speed test before the quota test. Once the quota is used up, the speed test cannot run until the phone allows more.

## Results

### Airplane mode, 2026-12-26

The model works offline at the same speed: 4 of 4 requests worked, each in 7.9 to 9.1 s. Dean stopped the run on purpose after these.

```
== Speed test, 2026-12-26T14:12 ==
Pixel 10 Pro XL, Android 17 (CP4A.261205.008.B3), AICore 26.11.12.4.release.prod_aicore_20261112.00_RC04
Airplane mode: on, network: none
small 1/20: 232 in, 318 out, first words 0.5 s, total 9.1 s, 36.7 tokens/s
medium 1/20: 728 in, 257 out, first words 0.5 s, total 7.9 s, 34.9 tokens/s
large 1/20: 1471 in, 244 out, first words 0.7 s, total 8.0 s, 33.7 tokens/s
small 2/20: 257 in, 275 out, first words 0.4 s, total 8.0 s, 36.2 tokens/s
Speed summary (stopped early)
small: 2 of 2 worked, failures: none, cut off: 0
  middle value: 245 in, 297 out, first words 0.4 s, total 8.6 s, 36.5 tokens/s
  slowest total: 9.1 s
medium: 1 of 1 worked, failures: none, cut off: 0
  middle value: 728 in, 257 out, first words 0.5 s, total 7.9 s, 34.9 tokens/s
  slowest total: 7.9 s
large: 1 of 1 worked, failures: none, cut off: 0
  middle value: 1471 in, 244 out, first words 0.7 s, total 8.0 s, 33.7 tokens/s
  slowest total: 8.0 s
```

### Second run, 2026-12-26

Both tests finished. Airplane mode was off.

| Measured | Result |
| --- | --- |
| Speed | 6.5 to 10.3 s for a full reply, about 8 s in the middle, at 36 to 37 tokens/s |
| Prompt size | Small effect: 7.8 s at 253 tokens in, 8.5 s at 1,463 |
| Requests in a row before `BUSY` | 13 in the speed test, 12 in the quota test, each about 100 s of work |
| Wait given with `BUSY` | None |
| After the first `BUSY` | 24 requests worked over 23 waits of 10 s, about one every 18 s |
| Recovery | A full run of 12 worked about 10 minutes after the speed test |
| `PER_APP_BATTERY_USE_QUOTA_EXCEEDED` | Never seen |

- **Status is not reliable:** it said "not downloaded yet" in both runs, while requests worked.
- **Not known:** whether the limit counts requests or working time, and the daily limit, if there is one.

The repeated phone line and the repeated `BUSY` message are shortened below. The message was: "Request cannot be processed. Either your app is out of usage quota (try again later) or the request is from disallowed background usage (use the API while the app is in the foreground)."

```
== Model check, 2026-12-26T13:30 ==
Pixel 10 Pro XL, Android 17 (CP4A.261205.008.B3), AICore 26.11.12.4.release.prod_aicore_20261112.00_RC04
Airplane mode: off, network: connected
Status: not downloaded yet
Base model: nano-v4-full
Token limit: 32768
Features: FUNCTION_CALLING, PREFIX_CACHING, STRUCTURED_OUTPUT, SYSTEM_PROMPT, THINKING_MODE
Structured output: supported

== Speed test, 2026-12-26T13:30 ==
Airplane mode: off, network: connected
small 1/20: 253 in, 281 out, first words 0.5 s, total 7.8 s, 38.7 tokens/s
medium 1/20: 750 in, 305 out, first words 0.5 s, total 8.7 s, 37.3 tokens/s
Paused: the app was not on screen
large 1/20: 1437 in, 295 out, first words 0.8 s, total 9.1 s, 35.5 tokens/s
small 2/20: 232 in, 262 out, first words 0.3 s, total 7.3 s, 37.7 tokens/s
medium 2/20: 734 in, 251 out, first words 0.5 s, total 7.9 s, 33.9 tokens/s
large 2/20: 1442 in, 275 out, first words 0.7 s, total 8.6 s, 34.9 tokens/s
small 3/20: 255 in, 300 out, first words 0.4 s, total 8.5 s, 37.1 tokens/s
medium 3/20: 727 in, 317 out, first words 0.5 s, total 8.9 s, 37.8 tokens/s
large 3/20: 1446 in, 259 out, first words 0.7 s, total 8.2 s, 34.5 tokens/s
small 4/20: 255 in, 247 out, first words 0.4 s, total 6.8 s, 38.2 tokens/s
medium 4/20: 756 in, 220 out, first words 0.6 s, total 7.0 s, 34.5 tokens/s
large 4/20: 1468 in, 268 out, first words 0.7 s, total 8.4 s, 34.9 tokens/s
small 5/20: 255 in, 260 out, first words 0.4 s, total 7.7 s, 35.9 tokens/s
medium 5/20: FAILED after 0.0 s, BUSY
large 5/20: 1488 in, 256 out, first words 0.7 s, total 7.6 s, 37.4 tokens/s
small 6/20: FAILED after 0.0 s, BUSY
medium 6/20: 750 in, 274 out, first words 0.6 s, total 7.9 s, 37.4 tokens/s
large 6/20: FAILED after 0.0 s, BUSY
small 7/20: 254 in, 295 out, first words 0.4 s, total 8.1 s, 38.7 tokens/s
medium 7/20: FAILED after 0.0 s, BUSY
large 7/20: 1453 in, 245 out, first words 0.8 s, total 7.5 s, 36.5 tokens/s
small 8/20: FAILED after 0.0 s, BUSY
medium 8/20: 722 in, 294 out, first words 0.6 s, total 8.1 s, 38.7 tokens/s
large 8/20: FAILED after 0.0 s, BUSY
small 9/20: 245 in, 296 out, first words 0.3 s, total 8.2 s, 37.7 tokens/s
medium 9/20: 730 in, 297 out, first words 0.6 s, total 7.9 s, 40.8 tokens/s
large 9/20: FAILED after 0.0 s, BUSY
small 10/20: 250 in, 270 out, first words 0.5 s, total 7.9 s, 36.4 tokens/s
medium 10/20: FAILED after 0.0 s, BUSY
large 10/20: 1472 in, 317 out, first words 0.9 s, total 10.3 s, 33.5 tokens/s
small 11/20: FAILED after 0.0 s, BUSY
medium 11/20: FAILED after 0.0 s, BUSY
large 11/20: 1455 in, 264 out, first words 0.7 s, total 8.1 s, 35.6 tokens/s
small 12/20: FAILED after 0.0 s, BUSY
medium 12/20: 718 in, 297 out, first words 0.5 s, total 8.5 s, 37.3 tokens/s
large 12/20: FAILED after 0.0 s, BUSY
small 13/20: 253 in, 257 out, first words 0.4 s, total 7.5 s, 36.5 tokens/s
medium 13/20: FAILED after 0.0 s, BUSY
large 13/20: 1457 in, 281 out, first words 0.7 s, total 8.9 s, 34.2 tokens/s
small 14/20: FAILED after 0.0 s, BUSY
medium 14/20: 740 in, 231 out, first words 0.5 s, total 7.3 s, 34.3 tokens/s
large 14/20: FAILED after 0.0 s, BUSY
small 15/20: 251 in, 247 out, first words 0.4 s, total 6.5 s, 40.7 tokens/s
medium 15/20: 736 in, 248 out, first words 0.4 s, total 7.1 s, 37.5 tokens/s
large 15/20: FAILED after 0.0 s, BUSY
small 16/20: 254 in, 274 out, first words 0.3 s, total 7.8 s, 36.9 tokens/s
medium 16/20: FAILED after 0.0 s, BUSY
large 16/20: 1476 in, 299 out, first words 0.8 s, total 9.1 s, 36.0 tokens/s
small 17/20: FAILED after 0.0 s, BUSY
medium 17/20: 730 in, 224 out, first words 0.6 s, total 7.0 s, 34.8 tokens/s
large 17/20: FAILED after 0.0 s, BUSY
small 18/20: 248 in, 276 out, first words 0.3 s, total 8.1 s, 35.6 tokens/s
medium 18/20: FAILED after 0.0 s, BUSY
large 18/20: 1480 in, 271 out, first words 0.8 s, total 8.3 s, 36.0 tokens/s
small 19/20: FAILED after 0.0 s, BUSY
medium 19/20: 752 in, 301 out, first words 0.6 s, total 8.9 s, 36.0 tokens/s
large 19/20: FAILED after 0.0 s, BUSY
small 20/20: 260 in, 270 out, first words 0.4 s, total 8.0 s, 35.4 tokens/s
medium 20/20: FAILED after 0.0 s, BUSY
large 20/20: 1482 in, 360 out, first words 0.8 s, total 10.1 s, 38.5 tokens/s
Speed summary (finished)
small: 13 of 20 worked, failures: 7 BUSY, cut off: 0
  middle value: 253 in, 270 out, first words 0.4 s, total 7.8 s, 37.1 tokens/s
  slowest total: 8.5 s
medium: 12 of 20 worked, failures: 8 BUSY, cut off: 0
  middle value: 735 in, 284 out, first words 0.5 s, total 7.9 s, 37.3 tokens/s
  slowest total: 8.9 s
large: 12 of 20 worked, failures: 8 BUSY, cut off: 0
  middle value: 1463 in, 273 out, first words 0.8 s, total 8.5 s, 35.6 tokens/s
  slowest total: 10.3 s

== Quota test, 2026-12-26T13:50 ==
Airplane mode: off, network: connected
quota 1: 730 in, 300 out, first words 0.5 s, total 8.9 s, 35.9 tokens/s
quota 2: 736 in, 260 out, first words 0.5 s, total 7.4 s, 37.5 tokens/s
quota 3: 723 in, 287 out, first words 0.5 s, total 8.5 s, 35.7 tokens/s
quota 4: 726 in, 255 out, first words 0.5 s, total 7.6 s, 35.6 tokens/s
quota 5: 737 in, 296 out, first words 0.5 s, total 8.9 s, 35.2 tokens/s
quota 6: 744 in, 259 out, first words 0.5 s, total 7.3 s, 38.0 tokens/s
quota 7: 727 in, 281 out, first words 0.4 s, total 7.9 s, 37.4 tokens/s
quota 8: 733 in, 300 out, first words 0.5 s, total 8.9 s, 35.6 tokens/s
quota 9: 732 in, 281 out, first words 0.4 s, total 8.3 s, 35.6 tokens/s
quota 10: 740 in, 282 out, first words 0.5 s, total 8.3 s, 36.0 tokens/s
quota 11: 736 in, 260 out, first words 0.5 s, total 8.0 s, 34.8 tokens/s
quota 12: 739 in, 268 out, first words 0.6 s, total 8.8 s, 32.5 tokens/s
quota 13: FAILED after 0.0 s, BUSY
Quota summary: Limit reached: BUSY, wait given: none
Requests that worked: 12, other failures: 0, time: 99.0 s
```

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

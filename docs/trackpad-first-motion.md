# Trackpad first motion

<!-- Purpose: Record the evidence for initial touchscreen delay and the limits of app-side fixes. -->

A tiny, slow swipe started at touchdown can leave the pointer still for about 0.4 seconds on the upper pad and 0.32 seconds on the lower pad. Fast swipes and swipes after a short rest behave differently. These measurements come from one AYN Thor running `Thor_V1.0.0.377_20260206_165408_user`.

## What ThorUtil can change

ThorUtil processes the first reported displacement and accumulates fractional movement. Tap tolerance only affects click recognition. Unbuffered dispatch and waking the flat cursor at touchdown help it appear promptly. Sensitivity scales movement after the touchscreen reports it.

Keep the current input path. Predicting direction from the sensor grid risks moving a resting cursor or starting in the wrong direction. A smoothing filter can reduce jitter once coordinates change. It cannot recover motion while both coordinates stay constant.

## Device measurements

Time starts at kernel touchdown and ends at the first changed X/Y sample. Physical motion onset was not measured independently. The test used one finger to nudge the upper screen about 1–2 mm immediately, then hold and lift. Five stock nudges had a median onset of 392.8 ms and a spread of 1.7 ms. The driver cache showed no earlier movement in five paired traces. The flat cursor took its first step on the changed sample and drew within 7 ms in the app trace.

| Upper report-rate setting | Median interrupt rate | Median first movement |
| --- | ---: | ---: |
| Stock `0x0C` | 94.1 Hz | 392.54 ms |
| `0x12` | 114.4 Hz | 323.21 ms |
| `0x18` | 100.4 Hz | 324.44 ms |
| `0x24` | 114.3 Hz | 323.30 ms |

All five stock trials took 37 interrupt intervals. Host interrupts are a timing proxy. The `0x18` run fell from about 114 to 94 Hz despite unchanged readback. Faster reporting saved about 69 ms at best. Changes to `0x85` on either panel and glove mode on the lower panel did not reliably shorten onset. All temporary settings were restored and verified. ThorUtil ships no controller tuning.

## Controller evidence

The upper driver bundles `FT3519+TM598` with vendor `0x8D` and version `0x21`. Those identifiers match the running panel. Byte identity is unverified. The bundled lower images have versions `0x0A` and `0x03`, while the lower panel reports `0x01`. Treat the mechanism below as an upper-panel model.

- The bundled upper movement filter limits gain for small displacements during the first 36 updates. Larger movements can escape early. A partial offline replay reproduced motion on update 37, consistent with both measured rates.
- The gain setting `0x85` preserved the delay across all 256 simulated values on the representative swipe. No normal-mode setting was found that disables the counter.
- In simulation, an internal contact-size value above 16 can restart stabilization. A single spike on update 18 moved onset to update 54. The live summaries cannot establish whether this occurred on hardware or how the value relates to finger pressure.
- The offline normal-mode reader covered 256 addresses with each of two alternating buffers. No pre-filter X/Y source was found. All 354 live extended X/Y samples matched the standard packet. Factory matrix tests interrupt touch reporting. Live matrix streaming remains unverified.

## Early direction test

The upper panel exposes coarse grid indices and estimates of signal strength and contact size. Strength and size also changed during a still hold. The apparent 17 × 30 grid spans roughly 64 display pixels per cell. A small swipe can stay inside a cell.

Four still holds, four right nudges and four left nudges produced 225 valid samples. Each rule used only samples before the first X/Y change, capped at 400 ms. The first prediction counted even if a later one corrected it.

| Rule | Correct early | Wrong direction | Missed | False on holds |
| --- | ---: | ---: | ---: | ---: |
| One grid change | 2/8 | 1/8 | 5/8 | 0/4 |
| Two matching samples | 3/8 | 0/8 | 5/8 | 0/4 |
| Two matches plus strength and size checks | 3/8 | 0/8 | 5/8 | 0/4 |

Two matches saved a median 285 ms on the three successes. All four left nudges were missed. A separate still hold produced a repeated false transition after 74 ms. The sample is too small to infer a directional bias or a safe prediction rule.

The most useful vendor question is whether either panel supports a shorter initial stabilization period while preserving normal touch reporting. For firmware comparisons, repeat the immediate nudge and still-hold trials on each panel. Record timing and aggregate displacement only.

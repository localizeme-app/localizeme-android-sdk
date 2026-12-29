# Changelog

## 1.2.2

- Fixes a crash in apps that format a string themselves. `getString(id)` and
  `getText(id)` returned a translation whose placeholders differ from the
  shipped string's, so `String.format(getString(id), name)` could throw. They
  now keep the shipped string, as `getString(id, args…)` and plurals do.
- A plural form with a percent sign in ordinary text, like `50% off`, is no
  longer refused when it is read without arguments.

## 1.2.1

- A language that is in the release but not downloaded yet shows the app's own
  strings until it is. The SDK used to answer in another language it had on
  disk, most often English, which covered the app's own translation after a
  language switch: until the next redraw online, and for as long as the device
  was offline. A language the release does not have still shows the next one
  in the device's list.
- `LocalizeMe.setLanguage` has swapped the strings when it returns, also while
  a check is waiting for the network, so you can `recreate()` right after it.
  It reads the language's strings from disk on the calling thread, as `start`
  does.
- `LocalizeMe.string(key, null)` no longer reports the key as missing while no
  over-the-air language is in use.

## 1.2.0

- Key reports now include the app's strings the live release does not have, so
  the app showed its own text: through `getString`, `getText`, plurals,
  inflated layouts, `stringResource` and `LocalizeMe.string(key, fallback)`.
  The Mobile SDK tab lists them with why the release left each one out, and can
  add the ones the project lacks.
- **New data sent by default.** These reports carry the key and the app's own
  text for it, unformatted, once per start and only at `Consent.FULL`. They
  follow `reportMissingKeys`, which is on by default: set it to `false` to send
  none. If you pass `LocalizeMe.string` a fallback with user data already in
  it, pass the template instead. See "Key reports" in the README.

## 1.1.0

- Plurals over the air. `getQuantityString` and `getQuantityText` (and so
  Compose's `pluralStringResource`) read the release's `<name>_<category>`
  keys, picking the CLDR category for the quantity in the resources'
  locale. Each form is checked against the shipped item for the same
  quantity; a missing form, or one whose placeholders differ, keeps the
  shipped item for that quantity. Markup and CDATA are handled as in
  `getText`.

## 1.0.2

- `getDisplayMetrics()` and `getConfiguration()` keep the 1.0.1 guard on
  while they read, so on MIUI a call syncs once instead of twice. Every
  `obtainStyledAttributes` and every new View reads the metrics.
- The guard exists before the object is registered, so a configuration
  change that arrives while another thread is still constructing one no
  longer trips over it.

## 1.0.1

- Fixes a crash on launch on Xiaomi phones (MIUI / HyperOS, Android 14–16):
  a `StackOverflowError` in `OtaResources.sync`. MIUI's
  `Resources.getDisplayMetrics()` reads `getConfiguration()`, which synced
  again and called back into the same getter until the stack ran out.

## 1.0.0

- The first stable release. From here on, only a new major version breaks
  source compatibility.
- Consent levels for apps that ask the user first (Usercentrics, OneTrust,
  Didomi…): full, strings only, and off, set in the configuration and with
  `LocalizeMe.setConsent`. See "Consent" in the README.
- **Source-breaking:** a new error kind, `ErrorKind.CONSENT_OFF`, for checks skipped while
  consent is off. A `switch`/`when` that lists every kind needs a branch for it.

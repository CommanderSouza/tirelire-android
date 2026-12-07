# Tirelire for Android: plan

The phone side of [Tirelire](https://git.disroot.org/souzaricardo/tirelire). Both apps read and
write the same folder of CSV files, and Navette (desktop and Android) keeps the folder in sync
through Disroot's WebDAV. Tirelire itself does no syncing.

The contract is the desktop repo's
[`docs/FORMAT.md`](https://git.disroot.org/souzaricardo/tirelire/src/branch/main/docs/FORMAT.md):
the files, the month arithmetic and the payroll rules. A change there is made in both apps.

## What the phone is for

The desktop is where the month gets planned. The phone is for what happens away from it:

1. **Log a card purchase in seconds**: card, amount, name, and who owes it back, if anyone.
   This is the main reason for the app.
2. **Mark things paid or received** as they happen: bills, card bills, salary, repayments.
3. **See the month**: what is left (FREE), what is still to pay, the next due dates.
4. Everything else the desktop does (payslip, vacations, bonuses, fixed charges, the overview)
   is also there, but it comes after the three above.

## Decisions

- **Stack**: native Kotlin, Jetpack Compose, Material 3 Expressive with the device's dynamic
  colours, Material Symbols Rounded as `res/drawable/sym_*.xml`. AndroidX only, with no Google
  services (F-Droid clean, works on LineageOS with or without microG). Same toolchain as Navette
  for Android: `mise.toml` (Temurin 21, Gradle 9.9.3), AGP 9.5.3, compileSdk 37.1, minSdk 34.
- **Ids**: `local.tirelire.android`; debug builds `local.tirelire.android.debug` ("Tirelire
  debug"), so they install beside the release.
- **The core is a port, not shared code**: `money`, `ym`, `date`, `tax`, `payroll`, `data`
  (CSV) and `budget` are translated from the Rust sources into a pure Kotlin package
  (`local.tirelire.core`) with no Android imports, so its unit tests run on the JVM. Money is
  whole cents in a `Long`; rounding and truncation follow FORMAT.md exactly.
- **Both cores must give the same answers**: the desktop repo gets a `testdata/` folder (a
  made-up data folder and the expected totals per month as a small CSV). Its Rust tests check
  it, and this repo copies it and checks it too, as Navette for Android copies
  `webdav_server.py`. A rule change updates the vectors in both repos.
- **Files**: the data folder is a real folder on the phone (by default `Documents/Tirelire`,
  where Navette's pair puts it), read and written with plain file I/O. That needs **All files
  access**, as Navette has, and it lets every write go to a temporary file and be renamed over
  the old one, as FORMAT.md asks. The Storage Access Framework was considered: it needs no
  broad permission, but it cannot replace a file atomically, and a half-written CSV could be
  synced. The folder is chosen once in the first run.
- **Changes from elsewhere**: a `FileObserver` on the folder reloads when Navette brings in an
  edit from the desktop. Only changed files are written, so a sync moves little. If a file
  fails to parse, the app shows which file and line and does not write anything until it is
  fixed.
- **Undo**: a snackbar with Undo after every change, keeping the last 50 states, like the
  desktop's `u`.
- **Language**: English, like the desktop. Amounts shown as `R$ 1.234,56`; input accepts
  either decimal mark.
- **Releases**: signed APK on Disroot and Codeberg releases, installed and updated by
  Obtainium from Codeberg, as Navette for Android. One release key for life,
  `~/.secrets/tirelire-android.jks` with a random password in `tirelire-android.pass`, never
  in the repo or the cloud; Ricardo keeps a copy in his password vault.

## Screens

A bottom bar with four destinations; the month opens first.

- **Month** (default: the current month; swipe or arrows for others). A large FREE figure with
  In, Out and "Still to pay" under it, then the sections as on the desktop: Income (payroll
  lines, bonuses, repayments), Bills (with the card bills), One-off payments, Maybe. Each line
  has a checkbox for paid or received and its due day. Tapping a line opens its details: the
  payslip breakdown for the salary, the vacation receipt, the bonus tax, the card bill's fixed
  part and spending, who owes what. A missing month offers "Create from the payslip".
- **Add** (the floating button, on every screen): a bottom sheet that starts on **card
  purchase**: card (the last used one first), amount (numeric keypad), name, and an optional
  "owed by" with share. Other kinds from a segmented button: bill, one-off, maybe, income,
  bonus (gross). A home-screen shortcut opens it straight away.
- **Cards**: one tab per card with the bill for the chosen month at the top, fixed charges
  (n/N, monthly, prepaid, owed by) and the month's spending.
- **Plan**: the overview (months with In, Out, Result, Balance and the instalments that end),
  the payslip model with dependants, the monthly bill template and the vacations.

## Launcher integration (Kvaesitso)

Ricardo's launcher is [Kvaesitso](https://github.com/MM2-0/Kvaesitso). Checked against its docs
and source (2026-12-07): third-party apps cannot add a new kind of Kvaesitso widget or new kinds
of search results; plugins can be weather, file, place, contact or calendar providers. Two
integrations fit, both inside the Tirelire APK (one install through Obtainium):

- **Calendar plugin** (`de.mm20.launcher2:plugin-sdk`, `CalendarProvider`, an exported content
  provider with the `de.mm20.launcher2.action.PLUGIN` intent filter). Each unpaid bill, card
  bill and expected repayment of the current and next month is an all-day **task** on its due
  day (`includeTime = false`, `isCompleted` = paid or received), in a "Tirelire" calendar list
  with its own colour. They appear in Kvaesitso's calendar widget next to the real events, with
  the checkmark when done, and in search ("nubank" finds the Nubank bill). Tapping one opens
  Tirelire on that line through its `uri` (`tirelire://month/2027-01/...`), where it can be
  marked paid. Read only: the launcher cannot tick a task itself.
- **App widget** (Jetpack Glance, dynamic colours) that looks like Kvaesitso's own cards: the
  month's FREE large, "still to pay" and the next due bill under it, and an **Add purchase**
  button. Kvaesitso hosts app widgets with borderless, background and theme-colour options, so
  with the background on and theme colours it sits among the weather and music widgets like one
  of them. It works in any other launcher too.
- **App shortcuts**: "Add card purchase" (opens the Add sheet) on a long press of the icon,
  which Kvaesitso also lists in search.

## Milestones

1. **Core and vectors**: the Kotlin port with JVM unit tests: the tax and payroll cases of
   the desktop tests and the shared `testdata/` vectors. Add `testdata/` to the desktop repo
   first.
2. **Read-only app**: folder setup and permission, the Month screen with details, reload on
   change.
3. **Editing**: paid and received checkboxes, the Add sheet (card purchase first), edit and
   delete with confirmation for deletes, undo.
4. **The rest**: Cards and Plan screens, creating months, bonuses, vacations, payslip and
   template editing.
5. **Launcher**: the app widget, the shortcut and the Kvaesitso calendar plugin.
6. **Release**: icon (the desktop's pixel piggy bank on a Material adaptive background),
   README with a screenshot from his phone, Credits (Kvaesitso's plugin SDK, Apache-2.0), signed 0.1.0 on Disroot and Codeberg, Obtainium.

## Decided

- The Add sheet remembers the last card and the people who owe money, and suggests names from
  past purchases (Ricardo, 2026-12-07: try it, remove it if it gets in the way).
- Launcher integration as above: calendar plugin, app widget and shortcut (2026-12-07).

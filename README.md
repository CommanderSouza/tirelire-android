# Tirelire for Android

Tirelire for Android is the phone side of [Tirelire](https://github.com/CommanderSouza/tirelire),
a budget for a salaried month in Brazil: the payslip with INSS and IRRF, vacations, bonuses and
the 13º, one view per month, credit cards with instalments and subscriptions, and the money
people pay back. Both apps share one folder of plain CSV files, kept in sync by
[Navette](https://github.com/CommanderSouza/navette-android).
Under its icon it is called Budget (Orçamento in Portuguese).

<img src="docs/screenshot.png" alt="Tirelire for Android: Month, Cards and Plan" width="720">

## Features

- **Month**: what is left (Free), what came in and went out, and what is still to pay, with
  the payslip worked out as the desktop does it (INSS, IRRF with dependants, vacations,
  bonuses, the 13º). Tick bills, card bills, pay and repayments as they happen; tap a line for
  its breakdown or to edit it. Months not created yet show as a plan.
- **Add**: a purchase in a few taps: card, amount, name, and who owes it back; give it
  Instalments (2 or more, the amount being each instalment or the total) and it becomes a
  fixed charge on that card from the chosen month. It remembers
  the last card and the people, and suggests past purchases as you type. Bills, one-offs,
  income, "maybe" purchases and bonuses (at their gross value) from the same page.
- **Cards**: each card's bill for the month, its instalments and subscriptions (3/12,
  monthly, paid off early, owed by) and the month's spending.
- **Plan**: savings, a year ahead month by month, the payslip model, the bill template and the
  vacations.
- **Closing a month**: say how much of Free goes to savings; the rest carries over. A closed
  month keeps its figures when the payslip, taxes or cards change, until you reopen it. Plan
  shows the savings balance, and money can be put in or taken out.
- **Home screen**: a month widget (arrows between months, +, In and Out on one tile and Free on
  an accent tile, with their parts when tall), made to sit in Kvaesitso with Borderless on; and
  an "Add card purchase" shortcut on the icon.
- **Settings** (⋮): the folder and the number of dependants for the IRRF.
- In English and Brazilian Portuguese, and in the look of [Escale](https://github.com/CommanderSouza/escale):
  its colours, corners and cards.
- Undo after every change. Files are written atomically, only when they change, and reloaded
  when Navette brings in an edit from the computer.

## Setting it up

0. Install it with [Obtainium](https://obtainium.imranr.dev) from
   `https://github.com/CommanderSouza/tirelire-android`, or download the APK from the releases.
1. Sync the desktop's data folder to the phone with Navette (by default Tirelire looks in
   `Cloud/Documents/Tirelire`).
2. Open Tirelire and allow **All files access**, so it can read and write that folder.

With [Escale](https://github.com/CommanderSouza/escale) as the launcher, the month is also a native widget there. Only
Escale can ask for it: Tirelire checks its signing certificate.

## Build

```
mise exec -- gradle testDebugUnitTest assembleDebug
```

`testdata/` comes from the desktop repo: the tests check that both apps compute the same
months. The design is in [docs/PLAN.md](docs/PLAN.md). `fish tools/release.fish` publishes the
version in `app/build.gradle.kts` (signed with the key in `~/.secrets/`).

## License

GPL-3.0-or-later. See [LICENSE](LICENSE).

## Credits

Thanks to these open source projects:

- [Jetpack Compose, Material 3 and Glance](https://developer.android.com/jetpack/androidx) (Apache-2.0): the interface and the widget.
- [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0): the icons.
- [Kotlin coroutines](https://github.com/Kotlin/kotlinx.coroutines) (Apache-2.0): background work.

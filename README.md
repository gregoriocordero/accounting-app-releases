# Accounting

An Android app that tracks your personal money: balances, spending, earnings and investments. Your data stays on the phone.

## What it does

- **Home**: the balance of your bank account, cash and any accounts you add, with buttons to add an expense, an earning, a transfer or a trade. Tap an account to see its movements; with *Pots* on, its page first shows how its money is divided. Each account can hold several currencies, and Home shows the total in your main currency. The gear at the top right opens *Settings*.
- **Accounts**: the bank account and cash are always there. Add your own, such as savings or a prepaid card, and name them. Close an account once its balance is zero; delete it if it has no entries. A *Transfer* moves money between two accounts, in the same currency or in two currencies. Tap an account and choose its currencies in *Currencies*.
- **Summary**: a donut chart of what you spent or earned, per category, for a month or a year. Switch between *Spent* and *Earned*; the period stays the same. Tap a category to see its entries. Under *Spent*, the payment methods show how you paid, and *Budgets* shows how much of each budget is used: for a month (*Monthly budgets*), or for a year (*Yearly budgets*, the monthly budget times 12).
- **Budgets**: a monthly limit for each expense category, set in *Settings*, *Data*, *Monthly budgets*, or from *Summary*. Refunds lower the spending. Tap a budget on *Summary* to see its expenses and change it. The switch is in *Settings*, *App*.
- **Pots**: set money aside in your accounts, for example for an emergency fund. Add money from one or more accounts, take it out again, and pay an expense from a pot. Setting money aside never changes a balance. The tab is off by default; turn it on in *Settings*, *App*, *Pots*.
- **Trends**: bar or line charts per month or per year, for the balance, earned, spent and saved (earned minus spent). Show all accounts together or one at a time. Credit-card spending is two series, personal and corporate. *By category* shows one category over time. One period is always selected, and its value sits beside the chart title. Tap the title line to see the movements behind it.
- **Activity**: every movement of a month, filterable: all, spent, earned, or moves between accounts. The search icon finds entries in every month by description, category, account or payment method, and amount, and the results can be filtered by category. Type several words in any order, a piece of a word, or an amount; a star stands for any text and a question mark for one character. Above the results, a total of the rows found is shown until you close the search; tap it to see the total of each year.
- **Expenses and refunds**: the *Expense / Refund* switch above the amount turns an entry into a refund, which lowers spending in its month and category. The date is today unless you change it. The *Duplicate* button on the form of a stored entry opens a copy of it, dated today, that you can change and save.
- **Currencies**: the main currency of the totals is euro at first; change it in *Settings*, *Data*, *Main currency*. An amount in another currency keeps its own value and is turned into the main currency with the exchange rate of the day before its date. A rate that is not final yet is recalculated after the next refresh. A value you type yourself stays typed; when the main currency changes, it is converted at the rate of its date.
- **Categories**: a set of defaults is created on first run. Add, rename or delete any category; the entries of a deleted one move to "Other".
- **Investments**: stocks and ETFs, entered as ticker, quantity and price per share, with average cost and realized and unrealized gains (gains in green, losses in red, the sign always shown). A stock you received as a gift uses the *Received as a gift* switch: its cost is the price on the day, and no account changes. Prices are typed by hand, or fetched from Yahoo Finance when *Market prices* is on (see [Privacy](#privacy)). When a price is not found, a grey card under the title lists the tickers; tap it to search Yahoo Finance for each symbol and pick the match yourself. Each stock page has *Open on Yahoo Finance*, which opens the page of its symbol in the browser when you tap it. The tab can be hidden in *Settings*.
- **Crypto**: a sub-tab of *Investments* with its own summary. You enter coins, and the deposits and withdrawals on the exchange, which are booked on the account you choose. Crypto is kept apart from stocks, Home, Summary and Trends. Quantities show up to 8 decimals.
- **Opening balances**, **import** from an Excel workbook or from a Cashew export, and **export and restore** of all your data (see below).
- **First-run tour**: on an empty app, a short *Your options* dialog comes after the welcome, then a tour adds a practice expense and walks through every tab. The practice expense is deleted at the end. *Settings*, *Show the tour* replays it.
- **Tab tours**: each tab has a question mark (?) button at the top right that shows a short tour of that tab.
- **Swipe**: swipe left or right on the tab bar at the bottom for the next or previous tab. On *Summary*, *Trends* (monthly) and *Activity*, swipe anywhere on the page to change the month or year. The page slides in from the side when the tab, month or year changes. A double tap on a tab brings its page back to the default view, at the top.
- **Settings**: *Data* (accounts and their currencies, main currency, categories, monthly budgets, opening balances, import and export), *Investments* (the Investments tab and Market prices switches), *App* (the language, the budgets, pots, button vibration and app lock switches), *Help* (the tour, the user manual and the app documentation) and *About*.
- **Languages**: English and Italian. The app follows the phone's language, or the one you choose in *Settings*, *App*, *Language*: *Phone language*, *English* or *Italiano*.

The app uses the internet to check for a newer release when you ask for it, or once a day if you turn on *Check for updates automatically* in *Settings*. Only when *Market prices* is on does it fetch prices from Yahoo Finance, and it fetches exchange rates from there only while the app uses another currency (an account or an entry in a currency other than the main one), sending only currency codes and dates. With one currency, nothing is sent for rates. The *Open on Yahoo Finance* row opens that page in the browser only when you tap it; the app sends nothing for it. The two manuals in *Settings*, *Help* open online, in the browser (see [Privacy](#privacy)).

## Screenshots

Synthetic data only.

| Home | Summary (spent, by month) | Trends (monthly) | Trends (cards) |
|---|---|---|---|
| ![Home](docs/screenshots/home.png) | ![Spending by month](docs/screenshots/spending_month.png) | ![Monthly trends](docs/screenshots/trends_monthly.png) | ![Card trends](docs/screenshots/trends_cards.png) |

| Summary (earned, by month) | Summary (earned, by year) |
|---|---|
| ![Earnings by month](docs/screenshots/earnings_month.png) | ![Earnings by year](docs/screenshots/earnings_year.png) |

| Activity | Investments | New expense | Import |
|---|---|---|---|
| ![Activity](docs/screenshots/activity.png) | ![Investments](docs/screenshots/investments.png) | ![New expense](docs/screenshots/expense_new.png) | ![Import](docs/screenshots/import.png) |

| Bank account movements | Stock page |
|---|---|
| ![Bank account movements](docs/screenshots/movements_account.png) | ![Stock page](docs/screenshots/investments_stock.png) |

| Summary with budgets | Monthly budgets | Activity search | Market prices |
|---|---|---|---|
| ![Budgets on Summary](docs/screenshots/summary_budgets.png) | ![Monthly budgets](docs/screenshots/budgets.png) | ![Activity search](docs/screenshots/activity_search.png) | ![Market prices](docs/screenshots/investments_prices.png) |

| Crypto sub-tab | Cash on the exchange | Deposit or withdrawal form | Crypto trade |
|---|---|---|---|
| ![Crypto sub-tab](docs/screenshots/investments_crypto.png) | ![Cash on the exchange](docs/screenshots/crypto_cash.png) | ![Deposit or withdrawal form](docs/screenshots/crypto_transfer_new.png) | ![Crypto trade](docs/screenshots/howto_crypto_trade_filled.png) |

## Manuals

Two PDF manuals come with every release. The app opens them in the browser, from the releases page, through *Settings*, *Help*:

- [docs/how-to.pdf](docs/how-to.pdf): the step-by-step user manual (source: [docs/how-to.typ](docs/how-to.typ)).
- [docs/app-documentation.pdf](docs/app-documentation.pdf): the reference of every screen and feature (source: [docs/app-documentation.typ](docs/app-documentation.typ)).

## Install

New users: download the APK of the highest version number on the [releases page](https://github.com/gregoriocordero/accounting-app-releases/releases) (`accounting-<version>.apk`) and install it on an Android phone (Android 8.0 or later). Install the release APK, not a debug build: later updates cannot be installed over a debug build. The release marked *Latest* on GitHub is 2.5.2, which is only for phones that already have the app (2.5.1 or older).

Moving from 2.5.1 or older: install 2.5.2 like an update (your data is kept). Then the app offers the new app, version 3.0.0, which has a new application ID (`io.github.gregoriocordero.accounting`). It installs next to the old app, with the same name and icon. Open it and tap *Move my data* when it asks; it copies the data and settings itself. Set *Automatic backup* again with a file, compare the balances, and uninstall the old app only after that, because uninstalling deletes its data. The user manual (*Move to version 3.0.0*) has the details.

The app checks for a newer release when you tap *Settings*, *Check for updates*, and offers to download it. The switch *Check for updates automatically*, in *Settings*, *About*, is off by default; turn it on to check once a day when the app opens. While it is off, the app reminds you once a week to check. Updates keep your data.

## Requirements and build

- JDK 21. If it is not the default `java`, set `JAVA_HOME` to its folder.
- Android SDK with platform `android-36` and build-tools `36.1.0`.
- A `local.properties` file in the project root with `sdk.dir=/path/to/Android/Sdk`, or set `ANDROID_HOME` instead.
- The Gradle wrapper (`./gradlew`) is included; it runs Gradle 8.14.3.
- The version (`versionName`, `versionCode`) and the application ID are plain values in `app/build.gradle.kts`. `./gradlew assembleRelease` without the four `RELEASE_*` signing variables gives an unsigned APK, which anyone can build from the public source.

```sh
./gradlew assembleDebug          # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit tests (Robolectric included)
```

Two opt-in checks are skipped unless their environment variables are set. Both print counts only.

- `RealFileImportCheck` runs against a local workbook. Set `REAL_XLSX` to its path and, optionally, `REAL_RULES` to a rules CSV.

```sh
REAL_XLSX=/path/to/file.xlsx REAL_RULES=/path/to/rules.csv \
  ./gradlew testDebugUnitTest --tests 'app.accounting.importer.RealFileImportCheck' -i | grep REALCHECK
```

- `RealBackupRoundTripCheck` runs against the same workbook: it imports it, exports, restores into a second database and compares the tables.

```sh
REAL_XLSX=/path/to/file.xlsx \
  ./gradlew testDebugUnitTest --tests 'app.accounting.backup.RealBackupRoundTripCheck' -i | grep REALCHECK
```

- `ScreenshotCapture` renders the app with synthetic data and regenerates the pictures in `docs/screenshots/`. Set `SCREENSHOTS_DIR` to the output folder.

```sh
SCREENSHOTS_DIR=$PWD/docs/screenshots \
  ./gradlew testDebugUnitTest --tests 'app.accounting.ui.ScreenshotCapture'
```

Rebuild a manual's PDF with the Python package `typst` 0.15.2: `pip install typst==0.15.2`, then `python -c "import typst; typst.compile('docs/app-documentation.typ', output='docs/app-documentation.pdf')"` (the same for `how-to`).

## Import format

Import is done in the app: *Settings*, *Import from Excel*. Pick the `.xlsx` file and, optionally, a rules CSV. A preview with counts and skipped rows is shown before anything is saved. The workbook is in euro; with another main currency its amounts are converted with the rate of their day.

Cashew: *Settings*, *Import from Cashew* reads the CSV file of the Cashew budget app (*Export CSV File*, with the period *All Time*), on the phone, and shows the same kind of preview. Money out is an expense and money in an earning, except in a category with more money out than money in, where it is a refund. Transfers between your accounts, balance corrections and loans change only balances, and each row keeps its own currency. Rows in a currency the app does not offer are skipped and counted, and the import stops if a rate it needs is missing. A new Cashew import replaces the earlier Cashew entries and keeps everything else. Cashew's starting balances come in as balance corrections, so no opening balance is needed.

Workbook rules:

- Year sheets are the sheets named with four digits (for example `2024`). Other sheets are ignored, except `Titoli`, read for investments, and `Kraken`, read for crypto.
- `Kraken` (optional): header row with `Data`, `Movimento`, `Importo`, `Corrispettivo` (other columns ignored); rows are read until the first empty `Movimento`. `Movimento` `Deposito` or `Prelievo` is a deposit or withdrawal (signed `Importo`, positive = money into the exchange). Any other `Movimento` is a coin name: negative `Importo` = purchase, positive = sale, `Corrispettivo` = number of coins (negative for a sale). A row without a date takes the date of the row above, and the preview counts those rows.
- Columns are found by the header text in row 1: `Conto Corrente` (bank), `Contanti` (cash), `Libretto Postale` (postal account, created if needed), `Conto Investimento` (bank). The description of each amount is the cell to its right.
- `Saldo iniziale` rows are opening balances. The app reconciles each store's running balance with them and lists any adjustment.
- Positive and negative amounts are both imported as ledger rows (earnings, refunds, expenses, transfers, investments and loans). Cells that are not numbers, and zero amounts, are skipped and counted. Rows whose first column is text (such as totals) are ignored.
- Transfers, cash withdrawals, investments and loans are balance-only movements: they change balances but not spending or earnings. Bank fees (commission, stamp duty) are kept as expenses.
- Credit card: in a bank column, a description matching `carta di credito` (case-insensitive, with close spelling variants) is a credit-card payment; the marker is removed from the stored description.
- Corporate card: in a bank column, a description containing `amex` is a corporate-card payment; the description is kept as written.
- Dates: if a row's year differs from its sheet's year, the day and month are kept and the sheet's year is used. An empty date takes the previous row's date. Every such fix is listed in the summary.
- Titoli trades: an amount cell whose formula points to a Titoli row (`-Titoli!E<n>` for a purchase, `Titoli!D<n>` for a sale) becomes the account row of that trade. Such trades are edited and deleted together with their bank row; trades without such a cell are read-only.
- Re-importing replaces the earlier imported rows and trades in one step. Rows entered by hand are kept.

Example workbook: every release has `workbook-example.xlsx` under Assets, a small synthetic workbook in this format (year sheets, `Titoli`, `Kraken` with two deposits and six trades of three made-up coins, opening balances, card payments, a transfer, ETF trades and a sale). It works with `rules-example.csv`. The source is `docs/examples/workbook-example.xlsx`, built by `scripts/make-example-workbook.py` (standard library only); `ExampleWorkbookTest` imports it on every test run.

Rules CSV, one rule per line, `pattern;target`. An example with every category key, `rules-example.csv`, is attached to each release and kept at `docs/examples/rules-example.csv`.

```csv
pattern;category
supermarket;GROCERIES
coffee bar;DINING
```

- A header line `pattern;category` is optional. Blank lines and lines starting with `#` are ignored.
- Matching is a case-insensitive substring match. When several patterns match, the longest pattern wins.
- Rules are sign-aware. Negative rows use expense rules. Positive rows with refund words (`rimborso`, `reso`, `storno`) are refunds. Other positive rows use earning rules first, then expense rules (as refunds).
- A target is a default category key or a custom category name, created if missing. The target `TRANSFER` makes the matching rows balance-only.
- Rows with a blank description, or with no matching rule, go to "Other" (or "Other income") and are counted in the summary.
- If no CSV is chosen, the rules saved by the last import are used.

## Back up and restore

*Settings*, *Export and restore*: **Export** saves all the data (every ledger row, accounts, categories with their monthly budgets, rules, trades, prices, crypto deposits and withdrawals, pots with the money set aside in them) in one zip file, `accounting-backup-<date>.zip`. Inside are two files: `accounting-backup.xlsx`, an Excel file with a `Backup` sheet and one sheet per table (it opens in Excel or LibreOffice), and `rules.csv`, your rules, which Import can read. The zip holds your whole financial history, so keep it private. **Restore from a file** replaces all the data with a zip saved by Export, or with an Excel `.xlsx` backup from an older version, after a confirmation, in one step. A wrong or damaged file, or a file from a newer app version, changes nothing. The app settings (the Investments tab, Budgets, Market prices and Pots switches, the button vibration and app lock switches, the *Pots* switch, the chart style, the tour and the market symbols) are not in the file. A backup made with version 2.2.0 cannot be restored by an older version of the app. A backup made with version 3.2.0 holds the pots, so older versions refuse it; a backup made with an older version still restores, with no pots.

**Automatic backup** (same page, *Automatic backup*): choose every day, every week or every month. The first time, the app asks for one file: a phone folder, Google Drive or another storage app. The suggested name is `accounting-backup.zip`. Each backup replaces the last one in that file, and the app shows the date of the last backup or of a failed one. If the file you pick already holds a backup, the app asks first. While the app holds no entries of yours, it does not replace a backup that has some. *Back up now* (same section) makes one backup at once, and *Save to Google Drive* shows how to keep the file in Google Drive with the Drive app. The file is a zip like Export and is not encrypted, so keep it private. Restore it with *Restore from a file*.

## Project layout

- `app/src/main/java/app/accounting/model`: enums, default category keys, investment model.
- `app/src/main/java/app/accounting/importer`: xlsx reader, import rules, Titoli reader, rules CSV parser and writer.
- `app/src/main/java/app/accounting/data`: Room entities, DAOs, database and repository.
- `app/src/main/java/app/accounting/backup`: the backup format (a zip with the Excel .xlsx backup and rules.csv; validated restore, which also reads older .xlsx backups) and the xlsx writer.
- `app/src/main/java/app/accounting/ui`: Compose screens, charts, shared components and the app shell.
- `fastlane/metadata/android/` (`en-US` and `it-IT`): the store texts and pictures for F-Droid. Each release has a `changelogs/<versionCode>.txt` in both languages, at most 500 characters; `scripts/release.sh` checks it.
- `docs/`: the manuals and their PDFs, the examples, the release notes and the screenshots. The development notes are kept in the private development repository, not here.

## Privacy

The app has four Android permissions. Internet is used for the update check, which asks GitHub for the latest release of the public releases repository and sends no personal data. It runs when you tap *Check for updates*, and once a day when the app opens only if *Check for updates automatically* is on. The weekly reminder makes no request. When *Market prices* is on (it is off by default), the app asks Yahoo Finance for the prices of your holdings, when you open the Investments tab or tap *Refresh prices*, never in the background; only the ticker symbols (or the market symbols you set) are sent, and the text you type when you search for a symbol. The exchange rates are asked from Yahoo Finance only while the app uses another currency (an account or an entry in a currency other than the main one), and then only the currency codes and the dates are sent. With one currency, nothing is sent for rates. The two manuals in *Settings*, *Help* open their PDFs in the browser, which fetches them; the app sends nothing for them. The two biometric permissions (USE_BIOMETRIC, USE_FINGERPRINT) let the app lock show the phone's unlock prompt. The app never receives fingerprint or face data, only whether the unlock succeeded. RECEIVE_BOOT_COMPLETED lets the automatic backup schedule survive a phone restart. Entries, balances, rules and files never leave the phone, except a backup file that you save to Google Drive or another storage app. The move to version 3.0.0 hands the data only to an app signed with the same key, on the phone.

Personal spreadsheets, extracts and rules files are never committed. `.gitignore` blocks `*.xlsx`, `*.xls`, `*.csv` and `*.zip`, except the two example files. Tests use synthetic data only.

## Releasing

For maintainers. Releases are built and signed on the owner's computer and published in the public repository `gregoriocordero/accounting-app-releases` (APK, examples, manuals and notes), where the app looks for updates. The signing key never leaves that computer and is never committed.

Each release also publishes the source of its tag to that repository. The source is a copy of the tag's files, without git history, and without the notes kept in the private development repository (every `CLAUDE.md`, `docs/PROJECT_MEMORY.md` and `scripts/private-name-scan.py`). The public tag `vX.Y.Z` points at that source commit.

1. Write the release notes in `docs/release-notes/X.Y.Z.md` and merge them into `main`. They are public: no personal data. Also write `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and the `it-IT` one (at most 500 characters each).
2. On a clean `main` equal to `origin/main`, run `scripts/release.sh X.Y.Z`, with X.Y.Z higher than the latest release (minor and patch below 100).

The script runs the unit tests and builds the signed APK from a clean checkout of the release commit. It then checks that the Room schema in `app/schemas` is unchanged and that the signing certificate matches `release-cert-sha256.txt`. It then tags the commit `vX.Y.Z`, pushes the tag, copies its source to the releases repository, and creates the release with `accounting-X.Y.Z.apk`, `rules-example.csv`, `workbook-example.xlsx`, `how-to.pdf` and `app-documentation.pdf`. If the tag already exists on GitHub, the script builds that tag. `scripts/release.sh X.Y.Z --build-only` stops before tagging and publishing and leaves the APK in `build/release/`.

It needs `gh` logged in as the owner, JDK 21 (`JAVA_HOME`, default `~/.local/opt/jdk-21`), the Android SDK (`ANDROID_HOME`, default `~/Android/Sdk`) and the key folder `~/Documents/accounting-app-release-key` (or `RELEASE_KEY_DIR`) holding `accounting-release.p12` and `password.txt`.

Never change the signing key. Updates install only over an app signed with the same key, so a new key would stop every installed copy from updating.

If the database schema changes, bump `AppDatabase.VERSION`, add a `Migration` to `ALL_MIGRATIONS`, and commit the new schema JSON in `app/schemas`. Never use a destructive migration: it deletes the user's data.

## License

Accounting is free software under the GNU General Public License v3.0 only (SPDX `GPL-3.0-only`). See [LICENSE](LICENSE).

## Project history

The decisions, the analysis of the source spreadsheet and the open items are kept in the private development repository. This public copy holds the app source only, without git history.

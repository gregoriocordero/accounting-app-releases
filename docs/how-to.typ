#import "index.typ": *
#set document(title: "Accounting App: User manual")
#set page(paper: "a4", margin: 2cm, numbering: "1")
#set text(size: 11pt, lang: "en")
#set par(justify: true)
#set heading(numbering: "1.")
#set figure(gap: 0.6em)

// Phone screenshot, about 45% of the text width, and a side-by-side pair.
#let shot(file, caption, width: 7.5cm) = figure(
  image("screenshots/" + file, width: width),
  caption: caption,
)
#let pair(a, b) = grid(columns: (1fr, 1fr), gutter: 0.8cm, a, b)

// ---------------------------------------------------------------- title block
#align(center)[
  #v(2.5cm)
  #text(size: 24pt, weight: "bold")[Accounting App: User manual]
  #v(0.4cm)
  #text(size: 12pt)[Version 3.2.4 for Android]
  #v(1.2cm)
]

#outline(title: [Contents], depth: 2)

#pagebreak()

This manual shows you how to use the Accounting app, one task at a time. Read the chapters in order the first time, then open the one you need. Every task has numbered steps, and most end with the result you should see.

Bold words are the buttons, tabs and titles on the screen, written as in the English version of the app. The first time a label comes up in a chapter, its Italian name follows in brackets. The second manual, *App documentation* (*Documentazione dell'app*) in *Settings*, *Help*, describes every screen and every rule of the app.

// ---------------------------------------------------------------- 1 Getting started
= Getting started

== What the app does <howto-overview>

Accounting tracks your money on your Android phone: the balance of each account (your bank account, your cash and any other account you add, such as savings), what you spent and earned by category, month and year, your refunds, your stock and crypto investments, and charts of how it all changes. You type your entries by hand, or import them from your Excel workbook or from a Cashew export. An account can hold other currencies too (see *Other currencies*).

Your data stays on the phone. The app needs no account and no internet connection, apart from the check for a new version, which runs only when you ask or, if you turn it on, once a day (see *Update the app*), the two manuals in *Help*, which open online (see *Settings and language*), and the prices of your holdings if you turn on *Market prices* (*Prezzi di mercato*) (see *Turn on market prices*), the exchange rates, only while you use a currency other than the main one (see *Other currencies*), and the Yahoo Finance page of a holding, which opens in the browser when you tap *Open on Yahoo Finance* (*Apri su Yahoo Finance*) (see *Open a stock on Yahoo Finance*).

== Install the app <howto-install>

+ On the phone, open the releases page at #link("https://github.com/gregoriocordero/accounting-app-releases/releases")[github.com/gregoriocordero/accounting-app-releases/releases] in the browser.
+ Under the release with the highest version number, tap the file `accounting-<version>.apk` to download it. Chrome may say "File might be harmful" for any app file that does not come from the Play Store: tap *Download anyway*. The release marked *Latest* is 2.5.2, which is only for phones that already have version 2.5.1 or older.
+ If Android asks whether this browser may install apps, allow it, then open the downloaded file.
+ Tap *Install*#idx("Install the app"), then open *Accounting* from the list of apps.

The app needs Android 8.0 or later. On a phone the app stays upright when you turn it sideways; on a tablet it can still turn, and the file picker belongs to the phone, so it may turn.

*Warning:* install only the release file from the releases page, never a debug build (`app-debug.apk`). A debug build is signed with another key, so the official releases cannot be installed over it. To switch, uninstall the debug build first. Uninstalling deletes all the data on the phone, so import your workbook again afterwards (see *Import step by step*).

*Result:* the app opens on the *Home* tab. At the first start you also meet the Welcome card, the *Your options* dialog and the tour (see the next section).

== The first-start tour <howto-tour>

The tour#idx("Tour") teaches the main steps with a practice entry, then shows you every tab. It starts by itself the first time you open the app. A Welcome card explains it: tap *Start the tour* (*Inizia la guida*) to begin or *Skip* (*Salta*) to close it.

#pair(
  shot("tutorial_welcome.png", [The Welcome card, with *Start the tour* and *Skip*.]),
  shot("tutorial_home.png", [Step 1 of 23 on the *Home* tab, with *Add expense* lit and the hint card at the bottom.]),
)

Either button leads to *Your options* (*Le tue opzioni*)#idx("Your options"), shown only at the first start. Its seven switches are the ones in *Settings*, and they take effect at once:

- *Investments tab* (*Scheda Investimenti*), on: shows the *Investments* tab (see *Settings and language*).
- *Budgets* (*Budget*), on: shows the budgets on *Summary*, for the month and the year (see *Check your budgets on Summary*).
- *Market prices* (*Prezzi di mercato*), off: fetches the prices of your holdings from the internet (see *Turn on market prices*).
- *Button vibration* (*Vibrazione dei pulsanti*), on: a brief vibration when you press a button (see *Turn button vibration on or off*).
- *App lock* (*Blocco dell'app*), off: asks for your fingerprint, face or PIN (see *Lock the app*). It needs a screen lock on the phone, and the app asks you to unlock the phone first.
- *Check for updates automatically* (*Controlla gli aggiornamenti automaticamente*), off: checks for a newer release once a day, when the app opens. Off, the app asks GitHub only when you tap *Check for updates* (see *Update the app*).
- *Pots* (*Salvadanai*), off: shows the *Pots* tab (see *Turn pots on or off*).

#shot("tutorial_options.png", [The *Your options* dialog, with the seven switches and *Continue*.])

Tap *Continue* (*Continua*). After *Start the tour*, the tour goes on with step 1. After *Skip*, the app opens without it.

The tour has two steps with the practice entry, then one or more stops for each tab, and a last stop on *Home*. The first card reads *Step 1 of 23* with the default options. The number of stops depends on the switches: without the *Investments* tab there are no Investments stops, without *Budgets* there is no budget stop, and with *Pots* on there are two more stops, on the *Pots* tab. Each stop dims the screen except the part it explains, and a card at the bottom says what that part is for.

+ On *Home*, tap *Add expense* (*Aggiungi spesa*). Only this button responds.
+ In the form, type an amount such as `12.50`, choose a category and an account, then tap *Save* (*Salva*). The date is today; tap it to change it.
+ Read each stop. Tap *Next* (*Avanti*) to go on, and *Back* (*Indietro*) to go back one stop. The stops go through *Home*, *Summary* (*Riepilogo*), *Trends* (*Andamento*), *Activity* (*Movimenti*), *Investments* (*Investimenti*) and, when it is on, *Pots* (*Salvadanai*), in that order, and the tabs cannot be tapped while the tour runs.
+ On the last stop, which is on *Home* at the question mark (see *Tour of a tab*), tap *Finish* (*Fine*).

#shot("tutorial_tour.png", [A middle stop of the tour, on *Summary*: the chart is lit and the card says what it is.])

#pair(
  shot("tutorial_form.png", [Step 2 of 23, with the hint above the form.]),
  shot("tutorial_finish.png", [The last stop, with *Finish*.]),
)

During the tour the bottom bar, the tabs, the swipes and the screen behind the dimming take no tap. You can leave at any stop with *Skip* (*Salta*), which ends the tour and deletes the practice entry. *Finish* does the same. The practice entry#idx("Tour", "practice entry") is deleted when the tour ends, so enter nothing personal during the tour.

*Result:* the practice entry is gone and you start with a blank sheet. *Finish* ends with "That was the tour. Your practice expense is gone." and the tour does not start by itself again. To replay it, tap the gear at the top right of *Home*, open *Settings* (*Impostazioni*) and tap *Show the tour* (*Mostra la guida*). Replaying skips *Your options* and never touches your own entries.

== Tour of a tab <howto-tab-tour>

Each tab has a short tour#idx("Tab tour") of its own parts. Its button is a question mark (?), at the top right of the tab: on *Home* it sits to the left of the gear, and on the other tabs it sits above the title.

+ Open the tab, for example *Trends* (*Andamento*).
+ Tap the question mark. The card at the bottom shows *Step 1 of 4* (the number of stops of that tab) and the first explanation.
+ Tap *Next* (*Avanti*) and *Back* (*Indietro*) to move between the stops. On the last stop the button reads *Done* (*Fine*).
+ Tap *Close* (*Chiudi*) to end the tour at any stop. The phone's Back button ends it too.

*Result:* the tour shows only that tab, and the tabs and the content take no tap while it is open. When it closes, the tab works as before.

== Find your way around <howto-tabs>

The five tabs at the bottom of the screen are *Home* (*Home*), *Summary*, *Trends* (*Andamento*), *Activity* and *Investments* (*Investimenti*). If you do not invest, turn off the *Investments* tab#idx("Investments tab") in *Settings* and the bar shows four. With the *Pots* switch on in *Settings*, a sixth tab, *Pots* (*Salvadanai*), is added at the end of the bar.

*Settings* is not a tab. It opens from the gear at the top right of *Home* and has five groups, *Data*, *Investments*, *App*, *Help* and *About* (see *Settings and language*). Many totals are buttons: tap one to see the entries behind it (see *See the movements behind a total*).

- *Home* shows the total balance and the balance of each account: *Bank account* (*Conto corrente*), *Cash* (*Contanti*) and the accounts you added. At the bottom are *Add expense* (*Aggiungi spesa*) and, under it, *Earning* (*Entrata*), *Transfer* (*Trasferimento*) and *Trade* (*Operazione*), in one row.
- *Summary* is a donut chart of what you spent or earned, by category. *Spent* (*Speso*) and *Earned* (*Entrate*) beside the title switch between the two, and *Month* (*Mese*) and *Year* (*Anno*) set the period.#idx("Period")
- *Trends* charts balance, earnings, spending and savings over time.
- *Activity* lists the entries of one month, with the filters *All* (*Tutti*), *Spent* (*Spese*), *Earned* and *Transfers* (*Trasferimenti*).
- *Investments* has the chips *Stocks* (*Azioni*) and *Crypto* (*Cripto*) beside its title. The *Investments* row on *Home* opens it, and with its switch off the tab, *Trade* and that row are hidden.
- *Pots* (*Salvadanai*) shows the money you set aside in your accounts, and what each pot holds. It is there only when its switch is on (see *Turn pots on or off*).

#pair(
  shot("home.png", [The *Home* tab.]),
  shot("spending_month.png", [The *Summary* tab, with *Spent* chosen, for one month.]),
)

#shot("home_no_investments.png", [Home with the Investments tab turned off.])

#pair(
  shot("trends_monthly.png", [The *Trends* tab, with *Month* chosen and bars.]),
  shot("activity.png", [The *Activity* tab, with its filters.]),
)

The entry form, the transfer form, *Settings*, *Accounts*, *Categories*, *Opening balances*, *Import from Excel*, *Import from Cashew* and the trade form cover the whole screen. A back arrow at the top left closes them, and so does the Android Back button. *Accounts*, *Categories*, *Opening balances*, *Import from Excel* and *Import from Cashew* return to *Settings*.

== Swipe between tabs and periods <howto-swipe>

Move to the next or previous tab, or to another month or year, with a swipe instead of a tap.

+ Swipe#idx("Swipe") left or right on the bottom bar, the row of tabs at the foot of the screen, to move to the next or previous tab.
+ On *Summary* (*Riepilogo*), on *Trends* (*Andamento*, in the month view) and on *Activity* (*Movimenti*), swipe left or right anywhere on the page, to move to the previous or next period.
+ The arrows next to the month or year still work as before.

*Double tap a tab.*#idx("Double tap", "tab") Tap a tab at the bottom twice quickly to bring its page back to the default view, scrolled to the top. *Summary* (*Riepilogo*) goes back to *Spent* (*Speso*) and *Month* (*Mese*) for the current month; *Trends* (*Andamento*) goes back to *Month* and *All* (*Tutti*) for the current year, and keeps your *Bars* or *Lines* choice; *Activity* (*Movimenti*) goes back to the current month, *All* and no search; *Investments* (*Investimenti*) shows *Stocks* (*Azioni*); *Pots* (*Salvadanai*) and *Home* only scroll to the top. A single tap works as before. Nothing you entered or set changes.

*Result:* the tab or the period changes at once. A tab change slides the whole page. A new month or year slides only the period name and its figures; the title row and the chips stay where they are. The budget bars of *Summary* move to their new values over about half a second. A double tap brings the page back to its default view.

== Update the app <howto-update>

+ To check for a newer release#idx("Update the app"), tap the gear at the top right of *Home*, then *Check for updates* (*Controlla aggiornamenti*). If there is one, the dialog *Update available* (*Aggiornamento disponibile*) shows the new version and yours. The app answers "You have the latest version" when there is none, or "Could not check for updates. Check your connection." when the check fails.
+ Tap *Download* (*Scarica*), open the downloaded file and tap *Update* in the Android installer.

*Later* (*Più tardi*) in that dialog skips this version, and the app offers a newer one later.

After an update, the app shows once what is new in the version you installed: the dialog *What's new in version 3.2.4* (*Novità della versione 3.2.4*) with the notes, in your language, without an internet connection. Tap *OK* to close it.#idx("Update the app", "what's new")

The switch *Check for updates automatically* (*Controlla gli aggiornamenti automaticamente*), in *About* (*Informazioni*) in *Settings*, is off by default, also after an update. Turn it on to check once a day, when the app opens. While it is off, the app contacts GitHub only when you tap *Check for updates*. It also reminds you once a week: a dialog *Check for updates?* (*Controllare gli aggiornamenti?*) offers *Check now* (*Controlla ora*), which runs the check, or *Later* (*Più tardi*), which waits another week. The reminder does not show at the first start or while the tour runs.

#shot("settings.png", [The *Settings* page: the groups *Data*, *Investments* and *App*. The row *Main currency* is the second one of *Data*.])

*Result:* an update keeps your data. Before each update the app saves a copy of its database in its own folder, and keeps the three most recent copies. The check reads only the public list of releases and sends no personal data. Version 2.5.2 installs over 2.5.1 and older like any update. Version 3.0.0 is the one exception: see the next section.

=== Move to version 3.0.0 <howto-move-version>

Version 3.0.0 is a new app for the phone. Download it from the releases page as in *Install the app*; Chrome may say "File might be harmful" for it too, so tap *Download anyway*. It has a new application ID, so it installs next to the old app, with the same name and icon, and it does not update it. Your data moves in one step. The move is needed once; from version 3.0.0 on, updates keep your data as usual.#idx("Update the app", "version 3.0.0")#idx("Backup", "moving to version 3.0.0")

*Version 2.5.2* prepares the move. It installs over 2.5.1 or older like any update, and keeps your data. From then on, a window *A new app replaces this one* (*Una nuova app sostituisce questa*) shows at the start, and again every 7 days: *Download* (*Scarica*) opens the new app, *Later* (*Più tardi*) closes it. *Check for updates* in *Settings* offers the new app too. If your app is older than 2.5.2, the new one says so: open the old app, check for updates, install 2.5.2, then come back.

+ Open the new app for the first time. It finds the old app on the phone and asks *Move your data here?* (*Trasferire qui i tuoi dati?*). Tap *Move my data* (*Trasferisci i miei dati*), or *Not now* (*Non ora*).
+ Before anything is copied, the app shows the numbers of rows, trades, deposits or withdrawals and categories. The move restores everything in one step and compares the result with the old app's data.
+ The move also takes over the settings: *App lock* (*Blocco dell'app*, the app asks for the unlock first if it was on), *Market prices* (*Prezzi di mercato*), *Budgets* (*Budget*), *Investments tab* (*Scheda Investimenti*), *Button vibration* (*Vibrazione dei pulsanti*), *Check for updates automatically* (*Controlla gli aggiornamenti automaticamente*), the *Bars* (*Barre*) or *Lines* (*Linee*) choice in *Trends* (*Andamento*), and the market symbols you set by hand for a stock or ETF.
+ Set *Automatic backup* (*Backup automatico*) again, and choose a file. A file permission cannot pass from one app to another. The old app stops its own automatic backup; its last file stays where it is.
+ Compare the balances on *Home* with the old app. The old app shows *Your data is in the new app* (*I tuoi dati sono nella nuova app*). Nothing is deleted there, but entries you add to the old app after the move do not reach the new app.
+ When the balances match, uninstall the old app.

*Warning:* uninstalling the old app deletes all its data. Do it only after step 5.

*Later.* After *Not now* (*Non ora*), in the new app, *Settings*, *Export and restore* (*Esporta e ripristina*), then *Move from the previous app* (*Trasferisci dall'app precedente*). This row is there only while the old app is installed.

*If the move does not work:* in the old app, *Export* (*Esporta*) a file; in the new app, *Restore from a file* (*Ripristina da un file*) and choose it. The settings are then set again by hand, as in *Back up and restore your data*.

*Result:* the new app has your data, the old app is unchanged until you uninstall it.

// ---------------------------------------------------------------- 2 Workbook
= Bring in your data

Your money can come into the app from an Excel workbook#idx("Excel workbook") or from a Cashew export. The Excel import reads the year sheets, the opening balances and the investment sheet, and never changes your workbook. The workbook is in euro: with another main currency, its amounts are converted with the rate of their day. The Cashew import reads the CSV file that Cashew saves, and does not change it either. Both are in *Settings*, under *Data*.

== Start from the example <howto-example>

Every release on the releases page has the file `workbook-example.xlsx`#idx("Example files") under *Assets*, next to `rules-example.csv`. It is a small workbook of made-up amounts: year sheets *2025* and *2026*, ETF trades linked to the sheet *Titoli*, and a sheet *Kraken* with two deposits and six trades of three made-up coins (*Alphacoin*, *Betacoin* and *Gammacoin*).

+ Download `workbook-example.xlsx` and open it in a spreadsheet program to see the layout.
+ To try the app with it, copy it to the phone together with `rules-example.csv` (see *Copy the files to the phone*) and import it with that rules file (see *Import step by step*).

*Result:* the app shows the made-up entries. Importing your own workbook later replaces them, and your own entries stay (see *What an import replaces and what it keeps*).

== What the workbook must look like <howto-workbook>

Check your file against this list before you import.

- *Year sheets.* A year sheet#idx("Year sheet") is named with exactly four digits, for example `2024`. The importer reads them from the oldest to the newest and ignores other sheets, except *Titoli* and *Kraken*.
- *Column headers.* The headers are in row 1. Capitals and spaces at the start or end do not matter. The importer uses `Conto Corrente` (bank account), `Contanti` (cash), `Libretto Postale` (postal account) and `Conto Investimento` (bank account, for investment movements). The description of an amount is the cell right next to it, on its right. If the workbook has amounts under `Libretto Postale`, the app creates a postal account for them, unless you already have one.
- *Rows.* Rows start at row 2, with the date in column A. A row whose column A holds text, such as a totals row labelled `totali`, is not an entry.
- *Amounts.* Negative is money out, positive is money in. Empty cells and zeros are skipped, and so is a text cell, which is counted as "Not a number".
- *Opening balances.* When the description next to an amount says exactly `saldo iniziale`#idx("Opening balance", "from the workbook"), that amount is the balance of its account at the start of the year, and the importer adds an opening balance row dated 1 January.
- *Sheet Titoli.*#idx("Titoli sheet") It lists your investment trades in two blocks: purchases with the headers `Data`, `Ticker`, `Investito` and `Quantità`, then below them sales with `Data`, `Ticker`, `Importo` and `Quantità`. Each row with a date and a ticker becomes a trade. Prices are not imported: type them in *Investments* (see *Update the price of a stock*).
- *Sheet Kraken.*#idx("Kraken sheet") This optional sheet lists your crypto exchange movements. Row 1 holds the headers `Data`, `Movimento`, `Importo` and `Corrispettivo`, other columns are ignored, and rows are read until the first empty `Movimento`.
  - `Deposito` or `Prelievo` is a deposit or a withdrawal, and a positive `Importo` is money into the exchange.
  - Any other `Movimento` is the name of a coin, for example `Alphacoin`. A negative `Importo` is a purchase and a positive one a sale. `Corrispettivo` is the number of coins, negative for a sale.
  - A row without a date takes the date of the row above, and the preview counts these rows.

== How rows are sorted into categories <howto-classify>

The importer checks these rules in order, and the first one that applies wins. Words are matched whole, whatever their capitals.

+ *Linked investment cell.* An amount cell whose formula points to a purchase or sale row of *Titoli* is a transfer, linked to that trade.
+ *Transfers, investments and loans.* A description with a transfer word (`trasferimento`, `prelievo`, `versamento`, `spostamento`, `giroconto`, `chiusura conto`) becomes a transfer, unless it also contains `commission` or `bollo` (bank fees). An investment word (`PAC`, `ETF`, `titoli`, `azioni`, `fondo pensione`, `compravendita`) or a loan word (`prestito`, `prestiti`) always makes a transfer. A transfer is neither spending nor earning.
+ *Negative amounts.* The first matching rule of the rules file applies. With no match, the row is a spending entry in *Other*.
+ *Positive amounts with a refund word* (`rimborso`, `reso`, `storno`) are refunds. They take the first matching rule, or go to *Other*.
+ *Other positive amounts.* The first matching earning rule applies. Failing that, a matching spending rule applies and the row becomes a refund. With no match, the row is an earning in *Other income*.

In a bank column only, a description with `carta di credito` is stored with the payment method *Credit card* and those words are removed from it, and one with the word `amex` is stored as *Corporate credit card*.

If a date#idx("Dates") falls in a different year from its sheet, the importer keeps the day and month and uses the year of the sheet. If a date is empty or not a date, it uses the date of the row above. The preview lists each corrected date.

== The rules file <howto-rules>

The rules file#idx("Rules file") decides the category of each kind of row, so that fewer rows land in *Other*. It is an optional text file with one rule per line, a pattern and a category separated by a semicolon. This is a synthetic example:

```text
pattern;category
supermarket;GROCERIES
coffee;DINING
fuel;FUEL_TOLLS
gym;SPORT
```

- The first line, `pattern;category`, is optional. Lines that start with `#` and blank lines are ignored.
- A pattern#idx("Rules file", "pattern") is a piece of text that matches any description containing it, whatever the capitals. If several match, the longest wins, and between equal lengths the one written first.
- The category is a default key from the list in the chapter *Categories*, in capitals as listed (`GROCERIES`; a key such as `SALARY` applies the rule to earnings), or `TRANSFER`, which makes the matching rows transfers. Any other text is a custom category with that name, created if it does not exist, and a custom earning category makes the rule apply to earnings.
- A line in the wrong format stops the analysis, and the message names it, for example "Line 7: expected 'pattern;target'".

`rules-example.csv`, under *Assets* on every release, has all category keys and some example rules in Italian. Change them to the words of your own workbook and choose the file at import. Its rules replace the rules saved by the last import, and with no file chosen the saved rules are used. To make your own file, use a plain text editor, or a spreadsheet that saves CSV with the `;` separator, and give it the extension `.csv`.

== Copy the files to the phone <howto-copy>

+ Copy the `.xlsx` workbook, and the rules file if you use one, to the phone: with a USB cable, through the Downloads folder or Google Drive, or as an email attachment that you save.
+ In the file picker of the app, open the menu (☰) and choose *Downloads*, or wherever you saved the files.

If the picker does not show a file, check its extension: `.xlsx` for the workbook and `.csv` for the rules. Old Excel files ending in `.xls` cannot be read, so save them again as `.xlsx`.

== Import step by step <howto-import-steps>

+ Open *Settings* (the gear at the top right of *Home*) and tap *Import from Excel* (*Importa da Excel*).#idx("Import from Excel")
+ Tap *Choose Excel file* (*Scegli file Excel*) and select the workbook.
+ Optional: tap *Choose rules file (optional)* (*Scegli file regole (facoltativo)*) and select the rules file.
+ Tap *Analyze* (*Analizza*).#idx("Analyze") The app reads the workbook and shows a preview. Nothing is stored yet, and choosing another file clears the preview.
+ Read the preview (explained below).
+ Tap *Import* (*Importa*).#idx("Import") A dialog says "Rows imported before will be replaced. Rows you added by hand stay." Tap *Import* again to confirm, or *Cancel* (*Annulla*) to stop.

#pair(
  shot("settings.png", [The *Settings* page, with *Import from Excel*.]),
  shot("import.png", [The *Import from Excel* page.]),
)

Each line of the preview#idx("Import", "preview") appears only when it applies:

- *Rows to import*, *Expenses* (with how many are refunds), *Earnings* and *Transfers, investments and loans*: the counts of what will be stored.
- *Investments*: the trades, with purchases and sales. *Trades linked to account rows* counts those with a matching account row, which moves with its trade. *Investment rows skipped* gives the cell references of *Titoli* rows that could not be read.
- *Crypto (Kraken sheet)*: the crypto trades and deposits or withdrawals, and the rows that took the date of the row above. Unreadable rows are under *Kraken rows skipped*.
- *Opening balance adjustments*: the opening balance rows the import creates, and each account whose hand-typed balance the workbook will replace.
- *Skipped rows*#idx("Skipped rows"), by reason ("Not a number", "Zero amounts (no money moved)"), and *Dates corrected*#idx("Dates", "corrected"), with sheet and cell, for example `2024!A12`.
- *Rows without a matching rule*#idx("Rules file", "no matching rule"): the rows that went to *Other* or *Other income*. *Rules*: how many, from the chosen file or from the last import.

*Result:* a message such as "40 expenses imported" appears. Check *Home* and *Activity*. If the file cannot be opened you see "Cannot open the selected file", and if the import fails "Import failed". Nothing changes in either case.

== What an import replaces and what it keeps <howto-import-keeps>

An import#idx("Import", "what it replaces") replaces what came from an earlier import of the same kind and keeps what you typed by hand. The Excel import and the Cashew import are separate: each replaces only its own entries.

- *Replaced:* all entries of the earlier Excel import (spending, earnings, transfers and opening balances) and all its trades with their account rows, including any you edited afterwards.
- *Kept:* every entry and trade you added by hand, and all your categories, even if no entry uses them.
- *Opening balances:* if the workbook sets the opening balance of an account, it replaces the one you typed for that account. The preview shows which.
- *Rules:* the rules of the chosen file are stored for the next Excel import.

Import again whenever you update the workbook. The import is a single step: either all of it is stored or nothing changes.

== Import from Cashew <howto-cashew>

Cashew is another budget app. It can save your entries as a CSV file, and the app reads that file on the phone. Nothing is sent anywhere.#idx("Cashew")

+ In Cashew, open *Settings & Customization* (*Impostazioni e personalizzazione*), then *Import & Export* (*Importazione ed esportazione*), then *Export CSV File* (*Esporta file CSV*).
+ Choose *All Time* (*Sempre*) as the period, so that the file holds every entry. With several accounts, Cashew asks which of them go in the file: select the ones you want to bring in.
+ Keep the file on the phone, in *Downloads* or in another folder.
+ In the app, open *Settings* (the gear at the top right of *Home*) and tap *Import from Cashew* (*Importa da Cashew*).#idx("Import from Cashew")
+ Tap *Choose Cashew file* (*Scegli il file di Cashew*) and select the file. The preview appears at once. Nothing is stored yet, and choosing another file clears it.
+ Under *Cashew accounts* (*Conti di Cashew*)#idx("Cashew", "accounts") there is one row for each Cashew account. Each goes to the account with the same name, or to a new one. Tap a row to choose another account. *New account* (*Nuovo conto*) creates an account with that name, or uses the account that already has it.
+ If the app already holds entries, export a backup first (see *Back up and restore your data*): an import cannot be undone with one tap.
+ Tap *Import* (*Importa*). A dialog says that the entries of an earlier Cashew import are replaced and that the entries you added by hand or from Excel stay. Tap *Import* again to confirm, or *Cancel* (*Annulla*) to stop.

#shot("import_cashew.png", [The *Import from Cashew* page: the file, the preview, the account rows and a skipped row with an unknown currency.])

The preview shows, when they apply: the rows to import, the expenses (with how many are refunds), the earnings, *Transfers, balance corrections and loans*, one row for each Cashew account, the *New categories* that will be created, and *Skipped rows*: rows whose amount is not a number, zero amounts, unreadable dates, and rows whose currency the app does not offer, shown as *Unknown currency*.

How the rows are read:

- *Expenses and earnings.* Money out is an expense. Money in is an earning, unless its category has more rows of money out than of money in: then it is a refund#idx("Cashew", "refunds") and lowers the spending of that category. The rule looks at the whole file, not at each month.
- *Transfers.* Transfers between your accounts, balance corrections and loans marked as lent or borrowed change only the balances. Long-term loans cannot be told apart from other entries, so they count as expenses or earnings.
- *Descriptions.* The title, the subcategory and the note become the description, separated by " · ".
- *Categories.* A Cashew category with the same name as a category of the app, in the language of the phone, uses that category. Other names become new categories.
- *Currency.* Each row keeps its own currency, and its account gets that currency. Rows whose currency the app does not offer are counted under *Skipped rows*, as *Unknown currency* (*Valuta sconosciuta*). The import reads the exchange rates first; if one is missing, nothing is imported.
- *Not read.* Budgets, goals, and unpaid or future entries are not in the CSV file, so they are not imported.

*Starting balance.*#idx("Cashew", "starting balance") Cashew saves the starting amount of a new account as a balance correction (*Balance Correction*, or *Correzione saldo* in Italian). The import brings it in as a balance change, so no opening balance is needed. After the import, compare the balance of each account with Cashew. If you typed an opening balance for that account in the app, set it to zero (see *Set the opening balances*).

*What a Cashew import replaces.*#idx("Cashew", "replaces") A new Cashew import replaces all the entries of the earlier Cashew import, including any you edited afterwards. So export *All Time* each time. Entries you added by hand, Excel entries, trades, rules and opening balances stay. An Excel import does not touch the Cashew entries.

*Result:* a message such as "12 entries imported" appears. Check *Home* and *Activity*, and compare the balances as described above. The entries from Cashew show the note "Imported from Cashew. The next Cashew import replaces it."


== Back up and restore your data <howto-backup>

A backup#idx("Backup") keeps all your data in one file that you can load again on the same phone or on a new one.

*Export*

+ In *Settings* (*Impostazioni*), tap *Export and restore* (*Esporta e ripristina*).#idx("Export and restore")
+ Tap *Export* (*Esporta*).#idx("Backup", "export") The save dialog of the phone opens with the name `accounting-backup-<date>.zip`.
+ Choose the folder and name, then tap *Save*. A message such as "Saved: 40 rows, 6 trades, 2 deposits or withdrawals." tells you what was saved.

The zip holds#idx("Backup", "contents") `accounting-backup.xlsx`, a workbook with every row, your accounts (with their names and whether they are closed), the categories, the rules, the trades, the prices, the crypto data and the pots with the money set aside in them, and `rules.csv`, your rules in the form *Import from Excel* reads.

*Warning:* the file holds your whole financial history and is not encrypted. Keep it private, and never send it to anyone you do not trust.

*Restore.* Use it on a new phone, after you reset the app, or to go back to an earlier copy.

+ Install the app (see *Install the app*) and open it. It starts empty.
+ In *Settings*, tap *Export and restore*, then *Restore from a file* (*Ripristina da un file*).#idx("Restore from a file")
+ Select the `.zip` you saved with *Export*. A backup from an older version of the app is accepted, and so is a `.xlsx` file.
+ The dialog "Replace all your data?" (*Sostituire tutti i tuoi dati?*) shows the date of the backup, the version of the app that made it, and its numbers of rows, trades, deposits or withdrawals and categories. It warns that this cannot be undone, so export first if you may still need your current data.
+ Tap *Restore* (*Ripristina*) to replace all the data in the app, or *Cancel* to stop.

*Result:* "Restored: 40 rows." appears, and *Home* and *Activity* show the restored data. The restore is a single step: either all the data is replaced or nothing changes.

The settings of the app are not in the file#idx("Backup", "settings not included"): the switches *Investments tab* (*Scheda Investimenti*), *Budgets* (*Budget*), *Pots* (*Salvadanai*), *Market prices* (*Prezzi di mercato*), *Button vibration* (*Vibrazione dei pulsanti*), *App lock* (*Blocco dell'app*) and *Check for updates automatically* (*Controlla gli aggiornamenti automaticamente*), the chart style (*Bars* or *Lines*), the *Language* (*Lingua*) choice, the first-start tour, the file and the schedule of *Automatic backup* (*Backup automatico*), and the market symbol you set by hand for a stock or ETF (see *Set the market symbol of a stock*). Set them again after a restore if you need them, and choose the file of *Automatic backup* again. The move to version 3.0.0 takes the settings over (see *Move to version 3.0.0*). The monthly budgets of your categories are in the file, so they come back with the restore.

The app refuses a file that is not a backup of this app or is damaged, and a file saved by a newer version ("Update the app and try again"). Your data stays as it was. A workbook from *Import from Excel* is not a backup either. A backup saved by this version cannot be restored in an older version of the app, which refuses it with the same message about a newer version. Restore it with this version, or update the older app first. A backup made with version 3.2.0 holds the pots, which is why older versions refuse it. A backup from an older version restores as before, with no pots.

#shot("backup.png", [The *Export and restore* page: *Export* saves everything in one zip file and *Restore from a file* loads it back.])

== Back up automatically <howto-auto-backup>

The app can save a backup by itself#idx("Backup", "automatic") every day, week or month, into one file that you choose.

+ In *Export and restore*, go to the section *Automatic backup* (*Backup automatico*).
+ Tap how often you want it: *Every day* (*Ogni giorno*), *Every week* (*Ogni settimana*) or *Every month* (*Ogni mese*). The Android file picker opens with the name `accounting-backup.zip`.
+ Choose where the file goes: a folder on the phone such as *Downloads*, *Google Drive* (only if its app is installed and you are signed in) or another storage app.
+ If the file already holds a backup, the app asks "Replace the backup in this file?" (*Sostituire il backup in questo file?*) and shows its date and counts. To keep that backup, close the message and use *Restore from a file* (*Ripristina da un file*) first. *Replace* (*Sostituisci*) goes on, and *Choose another file* (*Scegli un altro file*) opens the file picker again. While the app is empty, *Replace* does not change the file yet: the first backup after you have added something replaces it.
+ Confirm the file. The app writes the first backup at once, and the page shows *File:* with its name, a *Change file* (*Cambia file*) button, and *Last backup:* (*Ultimo backup:*) with the date and time.

*Result:* Android runs the backup in the background at the frequency you chose, when the battery is not low, so the time can vary. Each backup replaces the previous one in the same file, and the schedule survives a restart. The file is as private as any backup, so a shared Google Drive folder is not a safe place.

Choosing another frequency keeps the same file. *Off* (*Disattivato*) stops the backups and forgets the file, and cancelling the picker leaves the backup *Off*.

If a backup fails, for example because the file was moved or the storage app took back the access, the page shows in red "The last automatic backup failed on ...". Check that the file still exists, or tap *Change file* and choose it again. The app builds the whole backup before it opens the file, so most failures leave the last good backup as it was. It then writes over the file without emptying it first, where the storage app allows it, and reads it back. A break while the file is being written can still damage it: export a copy from time to time.

While the app holds nothing of yours, for example just after a reinstall or on a new phone, it does not replace a backup that holds entries. The page says "there is nothing to back up yet, so the backup in the file was kept." (*non c'è ancora niente da salvare, quindi il backup nel file è stato conservato.*)

#shot("backup_auto.png", [The *Automatic backup* section with *Every week* chosen and a file: *Back up now* is above *Change file*, and *Save to Google Drive* is above the choices.])

== Save the backup to Google Drive <howto-drive>

The app does not sign in to your Google account and has no access to Google Drive#idx("Google Drive")#see-also("Drive", "Google Drive")#see-also("Cloud", "Google Drive"). The *Google Drive* app saves the file: the app only writes the backup to the place you choose in the phone's file picker.

The app shows these steps under *Automatic backup* (*Backup automatico*), in *Save to Google Drive* (*Salva su Google Drive*):

+ Install the *Google Drive* app and sign in.
+ Choose how often to back up. If a file is already chosen, tap *Change file* (*Cambia file*).
+ In the file picker, open the menu at the top left and choose *Drive*.
+ Choose a folder and save.

*Result:* the backup file is in the folder you chose, in Google Drive. When the *Google Drive* app uploads it is up to that app. The app cannot see the upload, so check the folder in the *Google Drive* app from time to time.

*What goes to Drive.* Only the backup file goes to Drive: the zip with your data and your rules. Nothing else from the phone goes with it. Each backup replaces the file in the folder. The file is not encrypted and holds your whole financial history, so do not choose a shared folder.

#shot("backup_drive_guide.png", [The *Save to Google Drive* guide, opened from *Automatic backup*.])

== Back up now <howto-back-up-now>

*Back up now* (*Esegui backup ora*) makes a backup at once, for example after you enter many entries, without waiting for the schedule.#idx("Backup", "back up now") It does not change the schedule.

+ In *Export and restore*, under *Automatic backup* (the figure in *Back up automatically* shows it), check that the page shows *File:* with the file name. The button is shown only when a file is chosen, that is, when the frequency is not *Off* (*Disattivato*).
+ Tap *Back up now* (*Esegui backup ora*). The button is greyed out while the backup runs.

*Result:* "Backup saved." (*Backup salvato.*) appears, and *Last backup:* (*Ultimo backup:*) shows the new date and time. The file now holds this backup.

*If it fails:* the red line "The last automatic backup failed on ..." appears under the section, and no "Backup saved." message is shown. For what a failure does to the file, see *Back up automatically* above.


== Fix rows that landed in Other <howto-other-fix>

*Quick fix.* Open *Activity*, tap the row, change its category and tap *Save*. The next import replaces an imported row, though, and the change is lost.

*Lasting fix.* Add a rule for the words of the row to the rules file, for example `coffee;DINING`, and import again with that file. The rule is saved, so later imports use it too. Transfer and investment rows need no rule, because the app recognises their words first.

// ---------------------------------------------------------------- 3 Accounts and opening balances
= Accounts and opening balances

== Add an account <howto-add-account>

Your *Bank account* (*Conto corrente*)#idx("Bank account") and *Cash* (*Contanti*)#idx("Cash") are always there. Add any other account#idx("Account") you use, such as a savings account or a prepaid card, and give it its own name.

+ Open *Settings* (the gear at the top right of *Home*) and tap *Accounts* (*Conti*)#idx("Accounts page").
+ Tap *Add account* (*Aggiungi conto*) at the bottom, type a *Name* (*Nome*) and tap *Save*.
+ To change the name later#idx("Account", "renaming"), tap the account, type the new name in the dialog *Rename account* (*Rinomina conto*) and tap *Save*.

A name cannot be empty, and it can have up to 30 characters. It also cannot match the name of another account, whatever the capitals, including the short names *Bank* and *Cash*. "You already have an account with this name." appears in that case.

#shot("accounts.png", [The *Accounts* page, with the bank account, cash and *Savings*, and the closed *Prepaid card* under *Closed* (*Chiusi*), with *Reopen*.])

A *Postal account* (*Conto postale*)#idx("Postal account") is listed there only if you already had one: it had entries before this version, or your workbook has amounts under `Libretto Postale` (see *Import step by step*). Otherwise it does not appear.

*Result:* the new account appears in *Accounts*, on *Home* with a balance of zero, and in the forms under *Account* (*Conto*). Give it its starting amount in *Opening balances*, or move money into it with a transfer (see *Move money between accounts*).

== Close, reopen or delete an account <howto-close-account>

Close an account#idx("Account", "closing") you no longer use. Once its balance is zero, a closed account disappears from *Home* and from the forms, but its entries stay in *Activity*, *Summary* and *Trends*, and you can reopen it. The app closes an account only when its balance is zero, so that the total on *Home* stays right. If a later change, such as an import or an edited old entry, gives a closed account a balance again, it comes back on *Home* until its balance is zero.

+ Open *Settings*, tap *Accounts* (*Conti*), and find the account in the list.
+ Tap *Close* (*Chiudi*) at the end of its row.
+ If its balance is not zero, the dialog "*Name* is not empty" says the balance and asks you to bring it to zero with a transfer from *Home*, then close it. Tap *OK*. Move the money with a transfer (see *Move money between accounts*), then close the account again.
+ If its balance is zero, the dialog "Close *Name*?" appears. Confirm with *Close* (*Chiudi*). The account moves to the *Closed* (*Chiusi*) section.
+ To use a closed account again, tap *Reopen* (*Riapri*) in its row. There is no dialog.

*Delete* (*Elimina*) replaces *Close* at the end of a row#idx("Account", "deleting") when the account has no entries at all. The dialog "Delete *Name*?" says "It has no entries.", and confirming with *Delete* removes the account for good. An account with entries can only be closed, so its history is never lost.

*Result:* a closed account is hidden from *Home* and the forms and can be reopened at any time. If a pot still set aside money in the account, closing takes that money out of the pot. The confirmation says so whenever a pot holds money in that account, whether or not *Pots* is on. A deleted account is gone from the app. The bank account and cash cannot be renamed, closed or deleted.

== Set the opening balances <howto-opening>

Use this when you do not import a workbook, to record the money each account held before your first entry.#idx("Opening balance")

+ In *Settings*, tap *Opening balances* (*Saldi iniziali*).
+ Type the amount for each account listed: *Bank account*, *Cash* and each account you added, with a minus sign for a negative balance. An empty amount counts as zero.
+ For each account, tap *Date* (*Data*), pick the day and confirm with *OK*, then tap *Save*.

#pair(
  shot("opening_balances.png", [The *Opening balances* page, empty.]),
  shot("howto_opening_filled.png", [The same page with three amounts and dates.]),
)

*Result:* the balances on *Home*#idx("Home", "account balances") start from these amounts. A new account starts at zero, and its starting amount is typed here. Each account has one opening balance for each currency it holds: saving a new value replaces the old one, and zero removes it. An import replaces the opening balance of any account the workbook sets (see *What an import replaces and what it keeps*).

// ---------------------------------------------------------------- 3b Other currencies
= Other currencies <howto-currencies>

An account can hold money in more than one currency. Your totals are always in one currency, the *main currency* (*Valuta principale*)#idx("Main currency"), which is euro at first. An amount in another currency is turned into the main currency with an *exchange rate* (*tasso di cambio*)#idx("Exchange rate") from Yahoo Finance. If you use only euro, nothing here applies to you, and the app works as before.#idx("Currencies")

== Add a currency to an account#idx("Accounts page", "currencies") <howto-currency-add>

+ Open *Settings* (the gear at the top right of *Home*) and tap *Accounts* (*Conti*). Tap an account. The dialog opens for every account, the bank account and cash too.
+ Tap *Currencies* (*Valute*)#idx("Currencies", "of an account"). In the picker, search by name or code, tap the currencies you want, and tap *Save* (*Salva*).
+ Tap *Save* (*Salva*) in the account dialog.

#shot("account_currencies.png", [The *Currencies* picker of an account: *Euro* and *US Dollar* are ticked, and both say *Has entries*.])

The currencies you chose are listed in the order you chose them. The first one is the one the forms start with. A currency that already has entries says *Has entries* (*Ha voci*) and cannot be removed.

*Result:* the account holds the currency, with a balance of its own. Each currency of an account has its own balance.

== Use an account in one other currency only#idx("Currencies", "one currency only") <howto-currency-only>

+ Open *Settings*, tap *Accounts* (*Conti*), tap the account and tap *Currencies* (*Valute*).
+ Untick the euro and choose the other currency only. Tap *Save* (*Salva*) in the picker, then in the account dialog.

*Result:* the account holds only that currency. Its entries and its balance are in that currency, and its row on *Home* shows its own amount, with the value in the main currency under it. A currency with entries cannot be unticked, so do this before the first entry of the account.

== Enter an expense in another currency#idx("Currencies", "expense") <howto-currency-expense>

+ On *Home*, tap *Add expense* (*Aggiungi spesa*). Choose the account.
+ If the account holds more than one currency, the chips *Currency* (*Valuta*) appear under the account chips. Tap the currency you paid in.
+ Type the amount. The label shows the symbol of the currency, for example *Amount (\$)* (*Importo (\$)*).
+ Read the row *In EUR* (*In EUR*)#idx("Currencies", "value in the main currency"), with EUR as main currency. It shows the value in the main currency and the rate, for example `1 USD = €0.9371 · Dec 18, 2026`. The date uses the medium date style of the phone language. The rate is the one of the day before the date of the entry, so an entry of 19 December uses the rate of 18 December.
+ Tap *Save* (*Salva*).

#shot("expense_currency.png", [An expense of 50 US dollars: the row *In EUR* shows €46.86 at the rate of 18 December, for an entry of 19 December.])

*Result:* the entry counts in *Spent*, in its category and in the balance of its account, in the main currency. The entry keeps its own amount: its row in *Activity* shows its own amount, and the line under it starts with ≈ and the value in the main currency. If the row says *Rate not final yet* (*Tasso non ancora definitivo*)#idx("Not final yet"), the rate of that day is not complete yet. The app recalculates the entry after the next refresh of the rates.

== Correct the value by hand, or go back to the rate#idx("Currencies", "typed value")#idx("Use the rate") <howto-currency-correct>

Sometimes the amount that left your account is not the one the rate gives, for example because of the card fee. Then type the value.

+ On the entry form, tap the row *In EUR* (with another main currency, its code). The dialog *Value in EUR* (*Valore in EUR*) opens.
+ Type the value in the main currency, and tap *Save* (*Salva*).
+ To go back to the rate, open the dialog again and tap *Use the rate* (*Usa il tasso*). This button is shown only when you have typed a value.

*Result:* the row says *Typed by you* (*Inserito da te*). A refresh of the rates never changes a value you typed. The value counts in *Activity*, *Summary* and the budgets. *Home* shows each balance at the newest rate, so a typed value does not change *Home*. Without a rate, for example without an internet connection, the row says *No rate: enter the value in EUR* (*Nessun tasso: inserisci il valore in EUR*), and *Save* stays off until you type the value.

== Move money between two currencies#idx("Transfer", "between currencies")#idx("Currencies", "transfer") <howto-currency-transfer>

+ On *Home*, tap *Transfer* (*Trasferimento*). Choose the *From* account and its currency, then the *To* account and its currency.
+ Type *Amount sent (€)* (*Importo inviato (€)*), in the currency of the *From* account. The field shows the symbol of that currency.
+ If the two currencies differ, *Amount received* (*Importo ricevuto*) is filled in with the exchange rate. Type it if the bank gave you another one.
+ Tap *Save* (*Salva*).

#shot("transfer_currency.png", [A transfer inside the *Travel card* account, from euro to US dollars: 100 sent and 106.71 received.])

*Result:* the *From* account goes down by the amount sent, and the *To* account goes up by the amount received, each in its own currency. A transfer is neither spending nor earning. When one side is in the main currency, both rows book the amount of that side. The two rows are linked, and you change or delete the transfer as any other transfer (see *Move money between accounts*).

The two sides can be the same account. To change money inside one account, for example from euro to US dollars, choose that account as *From* and as *To*, each with its currency.

== Buy or sell in another currency#idx("Trade", "another currency")#idx("Currencies", "trade") <howto-currency-trade>

+ Open *Investments* (*Investimenti*) and tap *Add trade* (*Aggiungi operazione*), or tap *Trade* (*Operazione*) on *Home*.
+ Choose *Buy* (*Acquisto*) or *Sell* (*Vendita*), then type the ticker or the coin, the quantity and the price.
+ If the account holds more than one currency, tap the currency of the price under *Currency* (*Valuta*). The price label shows its symbol, for example *Price per share (\$)* (*Prezzo per azione (\$)*). A coin takes one of the currencies its exchange holds cash in, with the main currency first.
+ Tap *Save* (*Salva*).

#shot("trade_currency.png", [A purchase of 10 shares at \$25 in US dollars: the total is \$250.00, and the row *In EUR* shows €234.28 at the rate of 18 December.])

*Result:* the trade is booked in its currency: a stock trade on its account, a coin trade on the cash of the exchange in that currency. The costs and gains are shown in the main currency, and the cost of a trade is at the rate of the day before it. A gift has no currency and is always in the main currency.

== Set the opening balance of each currency#idx("Opening balance", "each currency") <howto-currency-opening>

+ Open *Settings*, then *Opening balances* (*Saldi iniziali*).
+ Each account shows one line for each currency it holds. Type the amount in that currency. The date of the account is the same for all its lines.
+ A foreign amount takes the value of its date's rate, unless you typed the value in the main currency, as in the entry form. Without a rate, *Save* waits for that line.
+ A zero clears the opening balance of that currency.

#shot("opening_currency.png", [The *Opening balances* page: the lines *Travel card · EUR* and *Travel card · USD*, one for each currency of the account.])

*Result:* the balance of each currency starts from its own opening balance.

== Read Home with several currencies#idx("Home", "several currencies") <howto-currency-home>

+ An account with only the main currency looks as before.
+ An account with one other currency shows its own amount. Under its name, the value in the main currency is shown with *≈* (for example `≈ €46.86`).
+ An account with several currencies shows its total in the main currency. Under its name, the amount of each currency is listed, for example `€500.00 · $1,200.00`.
+ When another currency is in use, a line under the total says *Rates: Yahoo Finance, Dec 19* (*Tassi: Yahoo Finance, 19 dic*). It is the earliest date up to which the rates of the currencies in use are complete.
+ A currency with no rate is left out of the total, and the line *No rate for USD: not in the total* (*Nessun tasso per USD: non incluso nel totale*) names it.

#shot("home_currencies.png", [*Home* with the *Savings* account in euro and US dollars: the total, the amounts under the name, and the rates line.])

*Result:* the total uses the newest rate of each currency. A rate that was final never changes a saved entry. An entry with *Rate not final yet* is recalculated after the next refresh.

== Change the main currency#idx("Main currency", "change") <howto-main-currency>

The main currency is the one of all totals, budgets and prices. Before you change it, export a backup (see *Back up and restore your data*). A backup made with this version cannot be restored with an older version of the app.

+ Open *Settings*, tap *Main currency* (*Valuta principale*), the second row of the *Data* group (see the figure of *Settings*), and choose the new currency. If the ledger holds entries, budgets or prices, the dialog *Change to USD?* (*Passare a USD?*) asks first. It says: *Totals, budgets and prices are converted from EUR to USD: each entry with the rate of the day before its date, from Yahoo Finance. Your accounts keep their currencies. Export a backup first.* (*I totali, i budget e i prezzi sono convertiti da EUR a USD: ogni voce con il tasso del giorno precedente alla sua data, da Yahoo Finance. I tuoi conti mantengono le loro valute. Esporta prima un backup.*) Its buttons are *Change* (*Cambia*), *Backup* (*Backup*) and *Cancel* (*Annulla*). Without stored data the change is made at once.
+ Wait for *Converting…* (*Conversione in corso…*). The app reads the rates of every currency in use.
+ If a rate is missing, nothing changes. The dialog says *No exchange rates for USD. Nothing was changed. Check the internet connection and try again.* (*Nessun tasso di cambio per USD. Non è cambiato nulla. Controlla la connessione a Internet e riprova.*), with the missing codes separated by commas.


*Result:* the totals, budgets and prices are shown in the new currency. Every entry keeps its own currency, and its value in the new main currency comes from the rate of its date. A value you typed by hand on an entry in another currency is converted too, at the rate of its date, and stays marked *Typed by you*. An entry already in the new main currency loses its typed value, since it has no second value any more. Changing back gives that entry the rate of its date, not the mark *Typed by you*: only a backup made before the change brings such a typed value back. Budgets and prices are converted at the newest rate. A transfer with one side in the new main currency books the amount of that side on both rows. Your accounts keep their currencies.

// ---------------------------------------------------------------- 4 Everyday entries
= Everyday entries

== Add an expense <howto-expense>

+ On *Home*#idx("Home"), tap *Add expense* (*Aggiungi spesa*)#idx("Home", "add an expense"). The form opens with *Expense* (*Spesa*)#idx("Expense") selected.#idx("Add expense")
+ Tap *Amount (€)* (*Importo (€)*) and type the amount#idx("Amount"), for example `12.50`. A comma works too (`12,50`).#idx("Amount", "decimal separator")
+ Optional: tap *Description* (*Descrizione*) and type a short text, for example `Supermarket`.
+ Tap *Category* (*Categoria*)#idx("Category") and choose one. If you choose none, the entry goes to *Other* (*Altro*).#idx("Other category") The list has the field *Search categories* (*Cerca categorie*): type a piece of the name to narrow the list. The search works as in *Search for an entry*.
+ Under *Account* (*Conto*), choose *Bank* (*Banca*), *Cash* (*Contanti*) or one of your other accounts, shown under its own name. *Postal* (*Posta*) is there only if you have a postal account.
+ For *Bank*, choose a *Payment method* (*Metodo di pagamento*)#idx("Payment method"): *Direct* (*Diretto*), *Credit card* (*Carta di credito*)#idx("Credit card") or *Corporate card* (*Carta aziendale*). Only the bank account has payment methods: entries on any other account are always *Direct*, and the choice is hidden.
+ If *Pots* (*Salvadanai*) is on and a pot holds money in the account you chose, tap *Paid from* (*Pagato da*) and choose the pot, or *No pot* (*Nessun salvadanaio*). See *Pay an expense from a pot*.
+ Tap *Date* (*Data*), choose the day in the calendar and confirm with *OK*. It starts as today.
+ Tap *Save*.

#pair(
  shot("expense_new.png", [The *Add expense* form with the default values.]),
  shot("howto_expense_filled.png", [The form filled in, ready to save.]),
)

#pair(
  shot("howto_category_picker.png", [The category list with the field *Search categories*, opened from *Category*.], width: 5.84cm),
  shot("howto_date_picker.png", [The date calendar, with *Cancel* and *OK*.]),
)

Categories are sorted by name, with *Other* last. *Activity* shows the description, or the category name when you left it empty. The date decides which month the entry counts in. Card payments also appear in the *Cards* view of *Trends* and under *By payment method* in *Summary*.

*Result:* the expense appears in *Activity* and counts in *Summary* for its month and category, and the balance of its account goes down. If a pot paid for it, the pot goes down by the part it covers.

== Record a refund <howto-refund>

A refund#idx("Refund") is money you got back on a purchase. It is not an earning: it lowers your spending.

+ Open the entry form as in *Add an expense*, or open the expense the refund belongs to (see *Edit or delete an entry*).
+ Above the amount, tap *Refund* (*Rimborso*).#idx("Refund") The amount field becomes *Refund (€)* (*Rimborso (€)*).
+ Type the amount, and set *Category*, *Account*, *Payment method* and *Date* as they were for the purchase.
+ Tap *Save*.

#shot("howto_refund.png", [The *Add expense* form set to *Refund*.])

*Result:* the refund lowers the spending of its month and category and raises the balance of its account.

== Add an earning <howto-earning>

+ On *Home*, tap *Earning* (*Entrata*)#idx("Earning")#idx("Home", "earning"), below *Add expense*.
+ Type the *Amount (€)*, and a *Description* if you like.
+ Tap *Category* and choose one. With none, the earning goes to *Other income* (*Altre entrate*)#idx("Other income").
+ Under *Account*, choose *Bank* (selected at first), *Cash* or one of your other accounts.
+ Check the *Date* and tap *Save*.

#pair(
  shot("earning_new.png", [The *Add earning* form with the default values.]),
  shot("howto_earning_filled.png", [The form filled in, with a salary category.]),
)

*Result:* the earning counts as *Earned*#idx("Earned") in *Summary* and in the *Earned* filter of *Activity*, and the balance of its account goes up.

== Edit or delete an entry <howto-edit>

This works for an expense, a refund, an earning or a transfer. A transfer between two of your accounts is changed in its own form (see *Move money between accounts*).

+ Open *Activity*, move to the month with the arrows, and optionally pick a filter.
+ Tap the entry#idx("Edit")#idx("Activity", "editing"). Its form opens with the saved values, titled *Edit expense* (*Modifica spesa*), *Edit earning* (*Modifica entrata*), *Edit transfer* (*Modifica trasferimento*) or *Edit movement* (*Modifica movimento*).
+ To change it, edit the fields and tap *Save*. You return to the list you came from.
+ To delete it, tap *Delete* (*Elimina*)#idx("Delete") under *Save*, then *Delete* again in the dialog "Delete entry?" (*Eliminare la voce?*). *Cancel* keeps the entry.

#pair(
  shot("activity.png", [The *Activity* tab with its filters.]),
  shot("howto_edit_expense.png", [The *Edit expense* form, with *Duplicate* and *Delete* under *Save*.]),
)

*Result:* the entry is changed, or deleted for good.

Two kinds of entry are special. The bank row of an investment trade changes only through its trade: tap it in *Activity* and the trade opens in *Investments*. An imported trade without a bank row is read-only, so you can see it and delete it but not change its fields. Entries from an import can be edited, but the next import replaces them.

== Repeat an entry you already made <howto-duplicate>

Use this for an expense, a refund or an earning that you make again, for example a regular purchase. The copy is a new entry, and the original does not change.

+ Open *Activity* (*Movimenti*), move to the month, and tap the entry you want to repeat. Its form opens with the saved values, titled *Edit expense* (*Modifica spesa*) or *Edit earning* (*Modifica entrata*).
+ Tap *Duplicate* (*Duplica*)#idx("Duplicate"), under *Save* (*Salva*), above *Delete*. With the *Currency* chips on the form, scroll down to reach it. A new form opens, titled *Add expense* (*Aggiungi spesa*) or *Add earning* (*Aggiungi entrata*), with the same amount, type, category, account, payment method and description as the original, and with today's date.
+ Change what is different, for example the date or the amount, and tap *Save*.

*Result:* the new entry appears in *Activity* and counts like any other entry. Nothing is stored until you tap *Save*, and the original stays as it was. Changes you typed in the original form and did not save are not copied. A refund is copied as a refund. Transfers, trades and opening balances have no *Duplicate* button. If the account of the original is closed, the copy starts on *Bank* (*Banca*).

== Search for an entry <howto-search>

Find an entry by its words or its amount, whatever its month.

+ Open *Activity*#idx("Activity") (*Movimenti*) and tap the search icon, at the top right, next to the month. Its name is *Search* (*Cerca*).#idx("Search")#idx("Activity", "search")
+ In the field *Search entries* (*Cerca movimenti*), type what you remember. Every word must match, in any order. A word can be a piece of a word: `cof` finds `Coffee`. Capitals and accents do not matter. A word can also be an amount, such as `12.50`. A star (`*`) stands for any text, and a question mark (`?`) for one character: `sup*ket` finds `Supermarket`. The results come from all months, newest first.
+ Read the total, above the results: "Total · 2 entries" (*Totale · 2 movimenti*)#idx("Activity", "search total") is the sum of every listed row, in the main currency. Money in and refunds are plus; money out and spending are minus. Rows found by category, account or amount count too. For example, a coffee of 12.50 and a refund of 2.00 found by `cof` give a total of −10.50. The two rows of a transfer between two of your accounts, when both are listed, cancel out; between two foreign currencies a small difference can remain. An amount in another currency counts at its value in the main currency. The filters in the next step change the total. Tap the total to see one line per year, with its number of entries and its sum, such as "2026 · 6 entries" (*2026 · 6 movimenti*).#idx("Activity", "search total by year") The years follow the chips and add up to the total. Tap the total again to close them. When all the results are of one year, the total has no arrow.
+ Optional: tap *All* (*Tutti*), *Spent* (*Spese*), *Earned* (*Entrate*) or *Transfers* (*Trasferimenti*). The filter still applies to the results.#idx("Activity", "filters")
+ Optional: to see one category only, tap the row *Category* (*Categoria*) above the total. Choose a category, or *All* (*Tutti*) to see all again. The row shows only when the results hold two or more categories. The list holds only the categories found in the results. Transfers and opening balances have no category, so they show only under *All*.#idx("Activity", "category filter")
+ Tap a result to open its form (see *Edit or delete an entry*).
+ To leave the search, tap the X, named *Close search* (*Chiudi ricerca*). The X empties the total, closes the years and clears the category choice. The total is not saved.

#shot("activity_search.png", [The *Activity* tab with a search open: the results of all months, the *Category* row, and the total above them, with its years open.])

*Result:* the list shows the matching entries, from any month. When nothing matches, "No results" (*Nessun risultato*) appears.

== See the movements behind a total <howto-movements>

You can open the entries behind a total#idx("Movements")#idx("Movements", "behind a total") on *Home*, *Summary* or *Trends*, and edit any of them.

+ *Home:* tap an account, such as *Bank account* or *Cash*. The list shows every movement of that account, newest first, with its balance at the top. When *Pots* is on and a pot holds money in that account, the top shows a chart of how the account is divided, instead of the balance (see *See how an account is divided*).
+ *Summary:* scroll to *By payment method* and tap a row, for example *Credit card*. The list shows the expenses paid that way in the period you chose, with their total at the top.
+ *Trends:* tap a bar to select its period, then tap the title line of that chart. The list shows the movements of that month or year for the account you chose, with the total *Balance change* (*Variazione del saldo*). For *Cards* it shows the card expenses, with the total *Spent*.
+ Tap a movement to open its form. *Save* or *Back* returns to the list. A movement of a stock trade opens the trade instead (see *Buy or sell a stock*).

#shot("movements_account.png", [The movements of the bank account, with its balance at the top.])

*Result:* the total at the top is what the rows add up to: the account balance, the spending or the balance change of the period. The list says which.

== Move money between accounts <howto-move>

A transfer#idx("Transfer") moves money from one of your accounts to another, for example from the bank account to cash when you withdraw cash, or to a savings account. It changes two balances, and it is neither spending nor earning.

+ On *Home*, tap *Transfer* (*Trasferimento*)#idx("Transfer", "between accounts")#idx("Home", "transfer").
+ Type the *Amount (€)* (*Importo (€)*). A *Description* (*Descrizione*) is optional.
+ Under *From* (*Da*), tap the account the money leaves. Under *To* (*A*), tap the account it goes to. A new transfer starts from *Bank* (*Banca*) to *Cash* (*Contanti*).
+ If you choose as *To* the account that is already *From*, the two swap, so both accounts are never the same.
+ Check the *Date* (*Data*) and tap *Save* (*Salva*). *Save* stays disabled until the amount is valid.

#shot("transfer_form.png", [The *Add transfer* form, with *From* and *To* chosen.])

*Result:* the *From* account goes down by the amount, and the *To* account goes up. In *Activity*, the transfer shows as two rows, one on each account, under *Transfers* (*Trasferimenti*). Each row is titled with the description, or with *Transfer to* (*Trasferimento a*) and the account name for money out, *Transfer from* (*Trasferimento da*) for money in, when you left the description empty.

*Changing or deleting a transfer.*#idx("Transfer", "changing or deleting")

+ Open *Activity*, move to the month, and tap either row of the transfer. The transfer form opens with the saved values, titled *Edit transfer* (*Modifica trasferimento*).
+ To change it, edit the fields and tap *Save*. Both rows change together.
+ To delete it, tap *Delete* (*Elimina*) under *Save*, then *Delete* in the dialog "Delete entry?" (*Eliminare la voce?*). The note says "The transfer is removed from both accounts." *Cancel* keeps it.

*Result:* the transfer is changed or deleted on both accounts at once.

Transfers that come from your workbook and the money of investment trades are listed under *Transfers* too, as before (see *Buy or sell a stock*). They are not transfers between two accounts. The account row of a trade opens that trade, the row of a crypto deposit or withdrawal opens its own form, and a workbook transfer opens the *Edit movement* form, which the next import replaces.

// ---------------------------------------------------------------- 5 Investments
= Investments

The *Investments*#idx("Investments") tab has two chips beside its title, *Stocks* (*Azioni*) and *Crypto* (*Cripto*)#idx("Stocks")#idx("Investments", "stocks and crypto"). *Stocks* holds your shares and other investments. *Crypto* holds your coins, the cash on the exchange and your crypto trades. The app remembers the chip you chose while you open a page.

== Buy or sell a stock <howto-trade>

+ Tap *Trade* (*Operazione*)#idx("Trade")#idx("Home", "trade") on *Home*, or *Add trade* (*Aggiungi operazione*) at the bottom of the *Investments* tab. Both need the *Investments tab* switch on in *Settings*. On the *Crypto* chip the button opens a crypto trade instead (see *Buy or sell crypto*).
+ Keep *Stock* in the switch *Stock | Crypto* (*Azioni | Cripto*) at the top of the form.
+ Choose *Buy* (*Acquisto*) or *Sell* (*Vendita*).#idx("Trade", "buy or sell") For shares you received as a gift, see *Record shares you received as a gift*.
+ Type the *Ticker*#idx("Ticker"), the *Quantity* (*Quantità*) and the *Price per share (€)* (*Prezzo per azione (€)*)#idx("Price", "per share"). The *Total* (*Totale*) appears below, rounded to the cent. A `.` or a `,` is always the decimal separator in these fields, and up to 8 decimals are kept.
+ Check the *Date*, and add a *Note* (*Nota*) if you want.
+ Under *Account* (*Conto*), choose one of your accounts, such as *Bank account* or *Cash*. The note under it says "The amount is also booked on this account." (*L'importo viene registrato anche su questo conto*).
+ Tap *Save*.

#pair(
  shot("trade_new.png", [The empty *Add trade* form.]),
  shot("howto_trade_filled.png", [A purchase filled in, with the calculated *Total*.]),
)

*Result:* the trade appears under *Trades* (*Operazioni*) on the *Investments* tab. A purchase lowers the balance of the chosen account by the total and a sale raises it, and the movement shows in *Activity* under *Transfers*. To delete a trade, open it, tap *Delete* and confirm: its account movement goes with it.

#shot("investments.png", [The *Investments* tab, with the holdings and the trades.])

== Record shares you received as a gift <howto-gift>

A gift#idx("Gift") books no money on any account. You enter it at the price per share of the day you received the shares.

+ Start a stock trade as in *Buy or sell a stock* and choose *Buy*. The switch *Received as a gift* (*Ricevute in regalo*) appears only for a purchase.#idx("Gift", "switch")
+ Turn it on. Its text says "Not booked to any account. Enter the price on the day you received them." and the *Account* section disappears.
+ Type the *Ticker* (for example `BBB`), the *Quantity* (`5`) and the *Price per share (€)* of that day (`30.00`).
+ Check the *Date*, add a *Note* if you want, and tap *Save*.

#shot("howto_trade_gift.png", [A gift of 5 shares of *BBB* at 30.00, with *Received as a gift* on and no *Account* section.])

*Result:* the trade is listed as *Gift* (*Regalo*) instead of *Buy*. Its total, 5 × 30.00 = 150.00 euro, is the cost of the shares and counts in their average cost and gains. No balance changes, nothing appears in *Activity*, and nothing is added to *Earnings*.

To change a gift, open the trade and use the switch. Turning it off shows the *Account* section, and *Save* then books the purchase on the account you choose. Turning it on removes the account movement. Sales, trades imported from the workbook and crypto trades cannot be gifts.

== Turn on market prices <howto-market-prices>

Fetch the current prices of your holdings from the internet#idx("Market prices"), instead of typing them.

+ Open *Settings* and find the group *Investments* (*Investimenti*). Tap the switch *Market prices* (*Prezzi di mercato*)#idx("Market prices")#idx("Investments", "market prices"). It is off by default.
+ Read its note: "Prices come from Yahoo Finance when you open Investments or tap Refresh prices. Only the ticker symbols are sent." (*I prezzi arrivano da Yahoo Finance quando apri Investimenti o tocchi Aggiorna prezzi. Vengono inviati solo i simboli dei titoli.*)
+ Open *Investments*. The app fetches the prices. To fetch them again, tap the refresh icon at the top right, named *Refresh prices* (*Aggiorna prezzi*).#idx("Refresh prices")

Under the title, a line shows the status: *Updating prices…* (*Aggiornamento prezzi…*) while the app works, and *Prices updated* (*Prezzi aggiornati*) when it is done. When some tickers have no price#idx("Missing price"), a grey card replaces the line: "No price for:" (*Nessun prezzo per:*) followed by those tickers, and under them "Tap here to choose the right symbol." (*Tocca qui per scegliere il simbolo giusto.*), with a chevron on the right. Tap the card to fix the tickers that have no price (see *Fix a stock without a price*).

#shot("investments_prices.png", [The *Investments* tab with *Market prices* on: the grey card for a ticker with no price, and the refresh icon at the top right.])

*Result:* prices are fetched only when you open *Investments* or tap *Refresh prices*, never in the background. While the switch is off, the app sends nothing. Only the row *Open on Yahoo Finance* (see *Open a stock on Yahoo Finance*) opens a page, in the browser, and only when you tap it. Typing a price still works (see *Update the price of a stock*).

== Update the price of a stock <howto-price>

Set the current price#idx("Price")#idx("Price", "typing") of a holding so that its value and gain are shown.

+ Open *Investments* and, under *Holdings* (*Posizioni aperte*)#idx("Holdings")#idx("Investments", "holdings"), tap the holding#idx("Holdings") to open its stock page (see *See the trades of one stock*).
+ Tap *Price per share (€)*. The dialog "Price of" and the ticker opens.
+ Type the price. If it is not above zero, "Enter a price above zero" appears and *Save* stays disabled.
+ Tap *Save*, or *Cancel* to keep the old price.

*Result:* the holding shows its price and gain, and the market value of the open holdings updates. A holding without a price counts at its cost, and its price row shows the average purchase price as its value, with the note *Average purchase price* (*Prezzo medio di acquisto*) under the label, until you type one. Typing a price still works when *Market prices* is on (see *Turn on market prices*).

== See the trades of one stock <howto-stock>

+ Open *Investments* and tap a holding or a closed position, for example *AAA*.#idx("Stock page")#idx("Investments", "stock page")
+ The stock page shows its *Value* (*Valore*) with the shares, the average cost#idx("Average cost") and the gain in percent, then the *Price per share (€)* and, with a price, the *Unrealized gain*#idx("Unrealized gain") (*Utile non realizzato*) row with the gain in the main currency and percent. A closed position adds *Realized gain*#idx("Realized gain") (*Utile realizzato*) with its percent. Gains are green and losses red, with the sign kept.
+ Below, the trades of the stock are listed by day, newest first, each with its quantity and price per share. A purchase received as a gift is listed as *Gift*.
+ Tap a trade to open its form. *Save* or *Back* returns to the stock page, and Back again to *Investments*.

#shot("investments_stock.png", [The stock page of *AAA*, with its value, price, realized gain and trades.])

A coin on the *Crypto* chip opens a similar page, with *Price per coin (€)* and an *Add trade* button.

== Open a stock on Yahoo Finance <howto-yahoo>

Open the quote page of a stock or a coin on Yahoo Finance#idx("Yahoo Finance"), in the browser of the phone.

+ Open *Investments* (*Investimenti*) and tap a holding or a closed position. For a coin, open it on the *Crypto* (*Cripto*) chip.
+ On its page, scroll to the row *Open on Yahoo Finance* (*Apri su Yahoo Finance*)#idx("Open on Yahoo Finance"). It is the last row before the trades, below *Realized gain* when the stock has one, and it is there also when *Market prices* (*Prezzi di mercato*) is off.
+ Tap the row. The browser opens the quote page.

*Result:* the page is the one of the market symbol, if you set one (see *Set the market symbol of a stock*), or else of the ticker. A coin opens with its default symbol, such as `COIN-EUR`. If Yahoo does not know the ticker, its own search page opens instead, where you can find the right symbol. Save that symbol as the *Market symbol* (*Simbolo di mercato*) to keep it: the row needs *Market prices* to be on (see *Set the market symbol of a stock*). The app sends nothing to Yahoo Finance itself. The browser opens the address, and the address contains the symbol.

== Set the market symbol of a stock <howto-market-symbol>

Tell the app which symbol Yahoo Finance#idx("Yahoo Finance") uses for a holding#idx("Market symbol"), so that its price can be fetched.

+ Open the stock page (see *See the trades of one stock*), or the coin page on the *Crypto* chip. The row shows only while *Market prices* is on.
+ Tap the row *Market symbol* (*Simbolo di mercato*). The dialog "Market symbol of" the ticker opens, with the default under the field: "Default: ... Leave empty to use it." (*Predefinito: ... Lascia vuoto per usarlo.*)
+ Type the symbol that Yahoo Finance uses. For a European ETF listed on a German exchange, add the exchange suffix after the ticker, for example `AAA.DE`. A coin uses `COIN-EUR` by default.
+ Tap *Save* (*Salva*), or *Cancel* (*Annulla*) to keep the old symbol. Leave the field empty and save to use the default again.

#shot("stock_market_symbol.png", [The stock page with its *Market symbol* row.])

The dialog also has the button *Search Yahoo Finance* (*Cerca su Yahoo Finance*), which searches the symbol as described in *Fix a stock without a price*. After you save a symbol, the page fetches its price at once and shows *No price found for this symbol* (*Nessun prezzo trovato per questo simbolo*) when Yahoo has none.

*Result:* the row shows the symbol in use, and the next price fetch uses it. A typed price is not changed.

== Fix a stock without a price <howto-fix-symbol>

Find the Yahoo Finance symbol of a holding that has no price, and save it.

+ Open *Investments* (*Investimenti*) and tap the grey card under the title, the one that reads "No price for:" (*Nessun prezzo per:*) and "Tap here to choose the right symbol." (*Tocca qui per scegliere il simbolo giusto.*). The screen *Prices not found*#idx("Prices not found") (*Prezzi non trovati*) opens with the tickers that had no price.
+ Tap a ticker. The dialog "Choose the Yahoo Finance symbol for" the ticker opens, with the ticker in the field.
+ Change the text if you want. Type a ticker such as `AAA.DE`, a name or an ISIN, then tap *Search* (*Cerca*).
+ Read the results. Each one shows its symbol, its name and its exchange. Tap the one that matches your holding. The app saves it as the *Market symbol* (*Simbolo di mercato*) and fetches the prices again.

*Result:* the holding has its symbol and its price, and the status line no longer lists it. Nothing is chosen for you: the app shows the results and you pick one. If no result fits, search again with the name or the ISIN. The text you type is sent to Yahoo Finance. If the search fails, "Search failed. Check the connection." (*Ricerca non riuscita. Controlla la connessione.*) appears.

== Read the holdings <howto-holdings>

The top of the *Stocks* chip shows figures for stocks only. Crypto has its own chip.

- *Market value*#idx("Market value") (*Valore di mercato*): the open holdings at their prices. When a price is missing, the label reads *Value (missing prices at cost)* (*Valore (prezzi mancanti al costo)*) and that holding counts at its cost.
- *Invested* (*Investito*): the money you put into the open holdings.
- *Unrealized* (*Non realizzato*): the gain or loss, in the main currency and percent, of the open holdings that have a price. It appears only when known.
- *Realized* (*Realizzato*): the gain or loss of your sales, shown only when it is not zero. It counts as *Investment income* in *Earnings*, in the month of the sale, and a loss lowers that income. The sale itself is not an earning and no balance changes. A sale whose purchase is not in the app, such as a workbook sale missing from *Titoli*, has no gain to count.

Gains are green and losses red, with the sign kept; zero stays in the normal colour.

Each holding shows its number of shares and, once you typed a price, its gain in percent. Its stock page shows the average cost per share (the total you paid divided by the number of shares) and the price. A holding with no shares left moves to *Closed positions*#idx("Closed positions") (*Posizioni chiuse*), where it shows its *Realized gain* and the percent: the gain divided by the average cost of the shares sold, for example `+30.0%`.

== Read the crypto tab <howto-crypto>

Open *Investments* and tap *Crypto*#idx("Crypto")#idx("Investments", "crypto") beside the title. The top works like the top of *Stocks*:

- *Total value* (*Valore totale*): your coins plus the cash on the exchange. A coin without a price counts at its cost, and the label then reads *Total value (missing prices at cost)* (*Valore totale (prezzi mancanti al costo)*).
- *Invested*: the cost of the coins you still hold, not the money you put into the exchange. *Unrealized* is the gain or loss of those coins, and *Realized* the gain of the coins you sold, shown when it is not zero. Gains are green and losses red, with the sign kept.

Below the summary:

- *Holdings* has one row per coin#idx("Coin"), with the number of coins and, once you have typed a price, the gain in percent. Tap it to open the coin page, where the average cost and the price are. The last row, *Cash on the exchange*#idx("Cash on the exchange") (*Liquidità sull'exchange*), opens the cash page, which shows the totals *Deposited* (*Depositato*) and *Withdrawn* (*Prelevato*) (see *Deposit or withdraw money on the exchange*).
- *Closed positions* lists the coins you have sold out, with their *Realized gain* and its percent.
- *Trades* lists every crypto purchase and sale, newest first, with its date, number of coins, price per coin and amount. Tap one to open it.

Quantities show up to 8 decimals, for example `0.05 coins`. You type the price of a coin on its coin page: tap *Price per coin (€)* and enter it as for a stock (see *Update the price of a stock*).

Crypto is kept apart from stocks. Its figures are not in the top of *Stocks* or on *Home*, and its gains are not in *Earnings* or *Trends*.

#shot("investments_crypto.png", [The *Crypto* chip, with the totals, the coins, the cash on the exchange, the closed positions and the trades.])

== Buy or sell crypto <howto-crypto-trade>

The money for a coin comes from the cash on the exchange#idx("Trade", "crypto"), and a sale returns it there. No account is involved.

+ On the *Crypto* chip, tap *Add trade* at the bottom. From *Home* the form opens with *Stock* selected, so tap *Crypto* in the switch *Stock | Crypto* at the top. The switch appears only for a new trade.
+ Choose *Buy* or *Sell*.
+ Type the *Coin* (*Valuta*), for example `Alphacoin`, and the *Quantity*, for example `0.01`.
+ Type the *Amount (€)* (*Importo (€)*). The *Price per coin (€)* (*Prezzo per unità (€)*) is calculated from it and shown below. If the buy would take the cash on the exchange below zero, a grey note says so, for example "Cash on the exchange will be -€100.00. Add a deposit first." You can still tap *Save*, but add a deposit first (see below).
+ Check the *Date*, add a *Note* if you want, and tap *Save*. The form says "Paid from the cash on the exchange. A sale adds the money back there."

#shot("howto_crypto_trade_filled.png", [A purchase of 0.01 coins of Alphacoin for 260 euro, with the calculated price per coin.])

*Result:* the coin appears under *Holdings* and *Trades* on the *Crypto* chip. The cash on the exchange goes down by the amount, and a sale raises it. A crypto trade has no account movement in *Activity*. To delete one, open it from the coin page, tap *Delete* and confirm. Trades imported from the Kraken sheet cannot be changed, only deleted.

== Deposit or withdraw money on the exchange <howto-crypto-cash>

A deposit#idx("Deposit or withdrawal") leaves one of your accounts, and a withdrawal comes back to it.

+ On the *Crypto* chip, tap the row *Cash on the exchange*. The cash page shows *Deposited*, *Withdrawn*, *Bought* (*Acquistato*), *Sold* (*Venduto*) and *Cash on the exchange*, then the list *Deposits and withdrawals* (*Depositi e prelievi*) by day.
+ Tap *Add deposit or withdrawal* (*Aggiungi deposito o prelievo*) at the bottom.
+ Choose *Deposit* (*Deposito*) or *Withdrawal* (*Prelievo*).
+ Type the *Amount (€)*, and optionally a *Note*. Check the *Date*.
+ Under *Account*, choose one of your accounts, such as *Bank account* or *Cash*. The note under it says "A deposit leaves this account; a withdrawal comes back to it."
+ Tap *Save*.

#pair(
  shot("crypto_cash.png", [The cash page, with the totals and the list of deposits and withdrawals.]),
  shot("crypto_transfer_new.png", [The empty form *Add deposit or withdrawal*, with *Deposit* selected.]),
)

*Result:* the deposit appears in the list and also in *Activity*, on the account you chose, as a transfer named *Crypto*. Tap that row to open the deposit form: you change the account movement only through that form. Deleting the deposit deletes its account movement. Rows imported from the Kraken sheet appear in the same list and can be deleted but not changed.

== See your other investments <howto-other>

Money in investments that are not stock trades comes from your workbook#idx("Other investments") (see *Import your Excel workbook*), where the import books a row as an investment when its description has an investment word: `fondo pensione` for a pension fund, `kraken` for crypto, and `PAC`, `titoli`, `azioni`, `ETF` or `compravendita` for other securities. A row that belongs to a stock trade appears as a trade instead.

+ Open *Investments* and keep the *Stocks* chip selected.#idx("Investments", "other investments")
+ Scroll to *Other investments* (*Altri investimenti*), which has one row for each kind with movements: *Pension fund* (*Fondo pensione*)#idx("Pension fund"), *Crypto* and *Other securities* (*Altri titoli*). The section is hidden when there are no such rows, and the *Crypto* row is hidden when the *Crypto* chip already has data, because it is the same money as the deposits and withdrawals of the exchange.
+ Each row shows what you *Paid in* (*Versato*, the money that left your accounts) and *Taken out* (*Ritirato*, the money that came back). The amount on the right is the net, and a negative net means more came back than you paid in.
+ Tap a row to list its movements, newest first, with the net total at the top. Tap a movement to open its form.

#shot("investments_other.png", [The *Other investments* section at the bottom of the *Investments* tab.])

// ---------------------------------------------------------------- 6 Look at your money
= Look at your money

== See where your money goes <howto-spending>

+ Open the *Summary*#idx("Summary") tab (*Riepilogo*) and make sure *Spent*#idx("Spent")#idx("Summary", "spent") (*Speso*) is selected beside the title.
+ Choose *Month* (*Mese*) or *Year* (*Anno*), then move to the period with the arrows.
+ Read the total in the centre of the donut chart#idx("Donut chart"). The rows below show each category with its share. Tap a category to see its entries, and an entry to edit it.
+ Scroll to *By payment method* (*Per metodo di pagamento*)#idx("Summary", "by payment method") for the spending per account and per card. Tap a row to see those expenses (see *See the movements behind a total*).

#pair(
  shot("spending_month.png", [Summary, Spent, one month.]),
  shot("spending_year.png", [Summary, Spent, one year.]),
)

#shot("category_entries.png", [The entries of one category for the month, with their total.])

*Result:* earnings and transfers are not counted, and refunds lower the spending of their category and month. With no spending in the period, the message "Nothing spent in this period." appears.

== See where your money comes from <howto-earnings>

+ On the *Summary* tab, tap *Earned* (*Entrate*)#idx("Earned")#idx("Summary", "earned") beside the title.
+ Choose *Month* or *Year* and move to the period with the arrows. Switching between *Spent* and *Earned* keeps the period.
+ Read the total in the centre of the chart. The rows below show each category with its amount and share. Tap one to see its entries.

#pair(
  shot("earnings_month.png", [Summary, Earned, one month.]),
  shot("earnings_year.png", [Summary, Earned, one year.]),
)

*Result:* spending and transfers are not counted, but the profit of stock sales is (see *Read the holdings*). With nothing earned in the period, the message "Nothing earned in this period." appears.

== Set a monthly budget <howto-budgets>

Set a monthly spending limit#idx("Budget") for a category, so that *Summary* shows how much of it you have used.

+ Open *Settings* (the gear at the top right of *Home*) and tap *Monthly budgets* (*Budget mensili*)#idx("Monthly budgets") in the group *Data* (*Dati*). This row shows only while the *Budgets* switch is on (see *Settings and language*).
+ Tap a category. The dialog "Budget for" followed by the category name (*Budget di* and the name) opens.
+ Type the *Monthly budget (€)* (*Budget mensile (€)*), for example `300`, and tap *Save* (*Salva*). *Cancel* (*Annulla*) keeps the old value.
+ To remove a budget, tap its category and then *Remove budget* (*Rimuovi budget*).

#shot("budgets.png", [The *Monthly budgets* page. Tap a category to set its budget.])

*Result:* a category without a budget says "No budget" (*Nessun budget*). A budget is a monthly limit, and *Summary* compares it with the spending of each month (see the next section).

== Check your budgets on Summary <howto-budget-summary>

See how much of each budget you have used, for the month or for the year.

+ Open *Summary* (*Riepilogo*) and make sure *Spent* (*Speso*) is selected.
+ Choose *Month* (*Mese*) or *Year* (*Anno*). Scroll down to the section *Monthly budgets* (*Budget mensili*), or to *Yearly budgets* (*Budget annuali*) in *Year* mode.#idx("Budget", "on Summary")#idx("Summary", "budgets")
+ Each row shows the category, the amount spent of its budget, a bar, and then the rest: "left" (*rimasti*) while you are within the budget, or "over" (*oltre*) in red when you have spent more.
+ With two or more budgets, the first row is *All budgets* (*Tutti i budget*), which adds them all up.

#shot("summary_budgets.png", [The *Monthly budgets* section on *Summary*: the row *All budgets*, then one row for each budgeted category.])

*Result:* the section is shown while the *Budgets* switch is on, in *Month* and in *Year* mode. With no budget yet, it shows one row, "No budget yet. Tap here to add one." (*Nessun budget. Tocca qui per aggiungerne uno.*), and a tap opens *Monthly budgets*. The section is not shown in *Earned*. Turning off the *Budgets* switch hides it, but the budgets are kept and show again when you turn the switch on.

== See the yearly budgets <howto-budget-year>

In *Year* mode, the budget of each category is its monthly budget times 12, shown against the spending of the whole year. This also holds for the current year: the budget is not shared out over the months passed so far.#idx("Yearly budgets")

+ Open *Summary* (*Riepilogo*), make sure *Spent* (*Speso*) is selected and choose *Year* (*Anno*).
+ Scroll down to *Yearly budgets* (*Budget annuali*). There is one row for each category with a monthly budget.

#shot("summary_budgets_year.png", [The *Yearly budgets* section in *Year* mode: each monthly budget times 12, against the spending of the year.])

*Result:* with two or more budgets, the first row, *All budgets* (*Tutti i budget*), is the sum of the rows below it.

== Open and change a budget from Summary <howto-budget-open>

Tap a budget to see the expenses behind it, and change the budget from that page.

+ Open *Summary* (*Riepilogo*), choose *Month* (*Mese*) or *Year* (*Anno*), and scroll to the budgets section.
+ Tap the row of a category. The page lists the expenses of that category for the month or the year you chose, newest first, with their total.
+ Tap the row *Monthly budget* (*Budget mensile*). It shows the amount of the budget, or *No budget* (*Nessun budget*).
+ In the dialog *Budget for* (*Budget di*) with the category name, type the *Monthly budget (€)* (*Budget mensile (€)*) and tap *Save* (*Salva*). Tap *Remove budget* (*Rimuovi budget*) to remove it, or *Cancel* (*Annulla*) to keep the old value.

*Result:* the budget changes at once, and the section on *Summary* shows the new figures. The same *Monthly budget* row is on the expenses page of one expense category that you open from the legend of *Summary* or from *Trends* (*Andamento*). It is not on the page of the *Other categories* row, and it is not shown when the *Budgets* switch is off.

== Follow balances, earnings and spending over time <howto-trends>

+ Open the *Trends*#idx("Trends") tab (*Andamento*).
+ At the top left, choose *Month* or *Year*. One period is always selected.
+ At the top right, choose the bars icon (*Bars*, *Barre*)#idx("Chart")#idx("Chart", "bars or lines")#idx("Trends", "bars or lines") or the lines icon (*Lines*, *Linee*). The app remembers your choice. In the month view, lines stop at the current month of the current year.
+ #idx("Trends", "accounts")Choose the account: *All* (*Tutti*, the default, every account together), then one chip for each account, such as *Bank* (*Banca*) and *Cash* (*Contanti*), with the name of each account you added. Then *Cards*#idx("Cards")#idx("Trends", "cards") (*Carte*).
+ For *All* or one account, read *Balance*#idx("Balance")#idx("Trends", "balance") (*Saldo*), the balance at the end of each period, and *Earned and spent* (*Entrate e spese*), which compares the two flows. *Saved (earned − spent)* (*Risparmiato (entrate − spese)*) has one bar per period#idx("Saved"): above zero you saved money, below it you spent more than you earned. Transfers between accounts, stock trades and opening balances do not count.
+ For *Cards*, read *Card spending*#idx("Card spending") (*Spese con carta*), with the series *Credit card* and *Corporate credit card*.
+ In the month view, the arrows at the top right change the year.

Charts have no scale or gridlines: read the value next to the chart title. Tap a bar or point to select its period, which stays strong while the others fade. Tap the title line, marked by an arrow at its right, to open the movements of the selected period.

#grid(
  columns: (1fr, 1fr, 1fr),
  gutter: 0.5cm,
  shot("trends_monthly.png", [Month view, bars.]),
  shot("trends_lines.png", [Lines instead of bars.]),
  shot("trends_yearly.png", [Year view.]),
  shot("trends_saved.png", [Saved: earned minus spent, per month.]),
  shot("trends_cards.png", [Card spending.]),
)

*Result:* you see how balance, earnings, spending and savings change over time. Stock sale profits count as earned in the month of the sale, and crypto gains are not included. If nothing moved in the period, the message "No movements in this period." appears.

== See the trend of one category <howto-trend-category>

This charts how much you spent in one category, or earned in one earning category, month by month or year by year.

+ Open *Trends* and scroll to *By category*#idx("By category")#idx("Trends", "by category") (*Per categoria*).
+ Tap the field *Category* (*Categoria*) and choose one. The list shows spending categories first, under *Spending* (*Spese*), then earning categories, under *Earnings* (*Entrate*), each sorted by name. Until you choose, the section shows the category with the most spending in the year shown, or the first of the list if nothing was spent.
+ The *Month* and *Year* choice at the top applies here too. Tap a bar to select it, and the title line to open its entries.

#shot("trends_category.png", [The *By category* section for *Fuel, tolls, parking, car wash*, as monthly bars.])

*Result:* spending is net of refunds, as in *Summary*, and *Investment income* includes the gains of stock sales, as on its *Earned* side. Spending categories are orange and earning categories blue. This section always counts all accounts, whatever you chose at the top of *Trends*. A category with no entries shows "No entries in this category."

== Find transfers and opening balances <howto-transfers>

Transfers, investment and loan movements and opening balances are neither spending nor earning.

+ Open *Activity* and move to the month with the arrows.
+ Tap the *Transfers* filter.#idx("Activity", "transfers")
+ Tap a row to open it. A transfer between two of your accounts opens its transfer form (see *Move money between accounts*). An investment trade opens on the *Investments* tab, even when the *Investments tab* switch is off. A crypto deposit or withdrawal opens its own form. Other rows, such as workbook transfers, open the *Edit movement* form.

#shot("howto_activity_transfers.png", [The *Activity* tab with the *Transfers* filter selected.])

*Result:* only transfers and opening balances are listed, and neither counts in *Spent* or *Earned*. An opening balance row is titled *Opening balance* (*Saldo iniziale*).

// ---------------------------------------------------------------- 7 Categories
= Pots <howto-pots>

A pot#idx("Pots") (*Salvadanai*) sets aside part of the money of one or more accounts, under a name. For example, an emergency fund can be a pot in your bank account.#see-also("Salvadanai", "Pots") The money stays in its account. Setting money aside never changes an account balance, nor the total on *Home*, *Summary* or *Trends*. The pot only marks how much of the account is set aside. The rest of the account is *free money*#idx("Pots", "free money") (*Liberi*).

Pots are off at first. Each account and each currency of an account has its own part in each pot.

== Turn pots on or off <howto-pots-on>

+ Open *Settings* (*Impostazioni*). In the group *App* (*App*), tap the switch *Pots* (*Salvadanai*), under *Budgets* (*Budget*).
+ To turn pots off, tap the switch again.

*Result:* a sixth tab, *Pots* (*Salvadanai*), appears at the end of the bottom bar. With the switch off, everything about pots is hidden: the tab, the pot chart of an account (see *See how an account is divided*), the row *Paid from* (*Pagato da*) on an expense, and the notes about pots. Nothing is deleted. The pots and their money come back when you turn the switch on again.

== Create a pot <howto-pot-new>

+ Tap the *Pots* tab, then tap *New pot* (*Nuovo salvadanaio*) at the bottom.
+ In the dialog, type a *Name* (*Nome*) and tap *Save* (*Salva*). A name cannot be empty. It can have up to 30 characters, and it cannot match the name of another pot, whatever the capitals. "There is already a pot with this name." appears in that case.

*Result:* the new pot opens. *In this pot* (*In questo salvadanaio*) shows zero, because the pot holds nothing yet.

== Add money to a pot <howto-pot-add>

+ Open the pot (see *The Pots tab and a pot*), then tap *Add money* (*Aggiungi soldi*) at the bottom.
+ The form opens with *Add* (*Aggiungi*) selected at the top.
+ Tap the account the money comes from, shown as a chip. If that account has more than one currency, tap the currency too.
+ Type the amount. Under it, the line *Free in Bank: €500.00* (*Liberi in Banca*) shows the free money of that account in that currency.
+ Tap the date to change it, then tap *Save* (*Salva*).

#shot("pot_add.png", [The *Add money* form, with *Add* chosen. The line *Free in Bank* under the amount shows the free money of the account.])

*Result:* the pot holds more money, and the free money of the account is lower by the same amount. The balance of the account does not change. A pot can take money from several accounts: add from each one in turn.

If the amount is more than the free money, the form says "This is more than the free money in this account." (*In questo conto non ci sono abbastanza soldi liberi.*) and *Save* stays off.

== Take money out of a pot <howto-pot-take-out>

+ Open the pot, then tap *Take out* (*Preleva*) at the bottom. The button is off while the pot is empty.
+ Choose *Take out* (*Preleva*) at the top of the form, then tap the account the money goes back to. Type the amount. Under it, *In this pot from Bank: €300.00* (*In questo salvadanaio da Banca*) shows what the pot holds from that account.
+ Tap *Save* (*Salva*).

*Result:* the money is free money in that account again. The balance of the account does not change. If the amount is more than the pot holds from that account, the form says "This is more than the pot holds from this account." (*Nel salvadanaio non ci sono abbastanza soldi di questo conto.*) and *Save* stays off.

== Pay an expense from a pot <howto-pot-expense>

+ On *Home*, tap *Add expense* (*Aggiungi spesa*) and fill in the form (see *Add an expense*).
+ When a pot holds money in the account and currency you chose, the row *Paid from* (*Pagato da*) shows under *Payment method* (*Metodo di pagamento*). Tap it.
+ In the list, choose a pot, or *No pot* (*Nessun salvadanaio*). Each pot shows what it holds in that account.
+ Tap *Save* (*Salva*).

#shot("expense_pot.png", [The *Edit expense* form: *Paid from* is *Emergency*, and the note says how much the pot covers.])

If the amount is more than the pot holds, the form says "The pot covers €300.00. The other €500.00 comes from the free money." (*Il salvadanaio copre €300.00. Gli altri €500.00 vengono dai soldi liberi.*)

*Result:* the expense counts in *Activity*, *Summary* and *Trends* as before. The pot goes down by the part it covers, and the rest comes from the free money. An expense is never blocked, even when the money is not enough. A refund never uses a pot. In the activity of the pot, the expense shows as a minus of the part it covered: "€500.00 of €800.00" when the pot covered only part of an expense of €800.00. If you change the amount, the account or the currency of a saved expense, the part it covers is worked out again. Deleting the expense gives that money back to the pot.

== The Pots tab and a pot <howto-pot-view>

The *Pots* tab (*Salvadanai*) has the title *Pots*. At the top, *Set aside* (*Messi da parte*) is the money set aside in all the pots, in your main currency at the newest exchange rate. Below it, each pot has a line with its name, its amount and where its money is, for example "Bank €300.00 · Cash €50.00". Tap a line to open the pot. *New pot* stays at the bottom. With no pot yet, the tab says "No pots yet. A pot sets aside part of the money in your accounts, for example for emergencies."

#pair(
  shot("pots.png", [The *Pots* tab: the total *Set aside* (*Messi da parte*), one line for each pot with its money by account, and *New pot* at the bottom.]),
  shot("pot.png", [A pot with money from *Bank* and from *Cash*, and its activity. *Add money* and *Take out* are at the bottom.]),
)

A pot opens with its name in the title. At the top right, the pencil icon opens the rename and delete options (see *Rename or delete a pot*). *In this pot* (*In questo salvadanaio*) is the total of the pot. When the pot holds money from more than one account or currency, each one has a line. Then comes the activity of the pot, newest first, grouped by day (on the same day, expenses stand above moves):

- "Added from Bank" (*Aggiunti da Banca*) and "Taken out to Bank" (*Prelevati verso Banca*) are the moves of the pot. Tap one to change it. Its form has *Delete* (*Elimina*) too. A move cannot be deleted when part of its money has already left the pot: the form says "Part of this money has already left the pot, so this entry cannot be deleted."
- The expenses paid from the pot. Tap one to open its form.

The buttons *Add money* (*Aggiungi soldi*) and *Take out* (*Preleva*) stay at the bottom.

== Rename or delete a pot <howto-pot-rename>

+ Open the pot and tap the pencil icon at the top right. Press and hold it to see its name, *Rename or delete* (*Rinomina o elimina*).
+ To rename the pot, type a new *Name* (*Nome*) and tap *Save* (*Salva*).
+ To delete it, tap *Delete pot* (*Elimina salvadanaio*). The dialog *Delete Name?* (*Eliminare Nome?*) says "Its money becomes free again in your accounts. Your expenses stay." (*I suoi soldi tornano liberi nei tuoi conti. Le spese restano.*) Confirm, or tap *Cancel* (*Annulla*).

*Result:* deleting the pot removes its moves. Its money becomes free money again. The expenses it paid stay, with their amounts, and no longer show a pot.

== See how an account is divided <howto-pot-account>

Tap an account on *Home*. When *Pots* is on and a pot holds money in that account, the top of the page shows a donut chart in place of the balance, and the balance is in the middle of it. Below the chart is a list of the pots, largest first, and then *Free* (*Liberi*), the free money. Up to five pots have a row each. With more than five, the fifth row is *Other pots* (*Altri salvadanai*), which adds up the rest.

Tap a pot in the list to open it. *Other pots* and *Free* do not open anything. Below the list come the not-covered line (see *Money set aside that is no longer covered*) and the activity of the account, as before. The chart scrolls away with the list.#idx("Pots", "account page")

An account in one currency shows that currency. An account in several currencies shows its amounts in your main currency at the newest exchange rate; a currency without a rate is left out. An account that no pot holds money in shows its page as before, with the balance at the top.

#shot("account_pots.png", [The *Bank* account page: the chart with the balance in its middle, the pots, and *Free* (*Liberi*).])

== Money set aside that is no longer covered <howto-pot-uncovered>

A pot can hold more money than its account has, after something takes money out of the account: for example, an expense that is not paid from a pot. The part that the balance does not cover is shown in red: "Bank: €100.00 set aside is no longer covered by the balance." (*Banca: €100.00 messi da parte non sono più coperti dal saldo.*) The line appears on the pot and on the account page, once for each account and currency that is short. An expense is never blocked for this. Adding money to the account, or taking money out of the pot, makes the line go away.

// ---------------------------------------------------------------- 2 Pots

= Categories

== Add, rename or delete a category <howto-categories>

+ Open *Settings* (the gear at the top right of *Home*) and tap *Categories* (*Categorie*)#idx("Categories page").
+ Choose *Expenses* (*Spese*) or *Earnings* (*Entrate*) under the bar.
+ To add one, tap *Add category* (*Aggiungi categoria*), type a *Name* (*Nome*) and tap *Save*. It belongs to the kind you are viewing.
+ To rename one, tap its name, change it in the dialog "Rename category" (*Rinomina categoria*) and tap *Save*.
+ To delete one, tap the bin icon beside it and confirm with *Delete* in the dialog "Delete category?" (*Eliminare la categoria?*). Its entries move to *Other*, or to *Other income* for earnings, and the rules that point to it are removed.

*Other* and *Other income*#idx("Other category")#idx("Other income") have no bin icon and cannot be deleted.

#shot("categories.png", [The *Categories* page, with *Expenses* and *Earnings*.])

*Result:* the new name is used from now on. A name cannot be empty, and cannot match another of your names whatever the capitals: "You already have a category with this name." appears.

== The default categories <howto-default-categories>

The app starts with 24 spending categories#idx("Default categories") and 6 earning categories, the last six in the table. The first column is the key that a rules file uses. *Other* and *Other income* are the fallback of the two kinds.

#[
#set par(justify: false)
#table(
  columns: (auto, 1fr, 1fr),
  inset: 5pt,
  stroke: 0.4pt + luma(180),
  table.header([*Key*], [*English*], [*Italian*]),
  [`HOME`], [Home and utilities], [Casa e utenze],
  [`MORTGAGE`], [Mortgage], [Mutuo],
  [`CAR`], [Car (road tax, service, inspection, parts)], [Auto (bollo, tagliando, revisione, ricambi)],
  [`CAR_PURCHASE`], [Car purchase], [Acquisto auto],
  [`FUEL_TOLLS`], [Fuel, tolls, parking, car wash], [Carburante, pedaggi, parcheggi, lavaggi auto],
  [`PUBLIC_TRANSPORT`], [Public transport, trains, flights, taxi], [Trasporti pubblici, treni, voli, taxi],
  [`BICYCLE`], [Bicycle], [Bici],
  [`HEALTH`], [Health and pharmacy], [Salute e farmacia],
  [`SPORT`], [Sport, gym and supplements], [Sport, palestra e integratori],
  [`CLOTHING`], [Clothing and shoes], [Abbigliamento e calzature],
  [`PERSONAL_CARE`], [Personal care and cosmetics], [Cura personale e cosmetici],
  [`ELECTRONICS`], [Electronics, cables, accessories, household], [Elettronica, cavi, accessori, casa],
  [`SUBSCRIPTIONS`], [Digital subscriptions, phone, software], [Abbonamenti digitali, telefonia, software],
  [`BOOKS_STUDY`], [Books, study, stationery, thesis], [Libri, studio, cancelleria, tesi],
  [`EXTRA`], [Extras], [Extra],
  [`PETS`], [Pets], [Animali domestici],
  [`GROCERIES`], [Groceries and household], [Spesa alimentare e casa],
  [`DINING`], [Dining], [Ristorazione],
  [`NIGHTS_OUT`], [Nights out], [Serate],
  [`GIFTS`], [Gifts, parties and donations], [Regali, feste e donazioni],
  [`TRAVEL`], [Travel], [Viaggi],
  [`DOCUMENTS`], [Documents and paperwork], [Documenti e pratiche],
  [`BANK_FEES`], [Bank fees, interest and account stamp duty], [Interessi e imposte bancarie, bollo conto],
  [`OTHER`], [Other], [Altro],
  [`SALARY`], [Salary and wages], [Stipendio],
  [`SIDE_INCOME`], [Side jobs and freelance], [Lavori extra e collaborazioni],
  [`INVESTMENT_INCOME`], [Investment income: dividends, interest and the profit of stock sales], [Redditi da investimenti: dividendi, interessi e utili da vendite di azioni],
  [`GRANTS`], [Scholarships and grants], [Borse di studio e contributi],
  [`GIFTS_RECEIVED`], [Gifts received], [Regali ricevuti],
  [`OTHER_INCOME`], [Other income], [Altre entrate],
)
]

== Settings and language <howto-language>

The gear at the top right of *Home* opens *Settings*#idx("Settings"), which has five groups with a heading each: *Data* (*Dati*), *Investments* (*Investimenti*), *App* (*App*), *Help* (*Aiuto*) and *About* (*Informazioni*).

- *Data* holds *Accounts* (*Conti*), where you add, rename, close and delete accounts (see *Add an account*), the currencies of each account (see *Add a currency to an account*), *Main currency* (*Valuta principale*), where you change the currency of the totals (see *Change the main currency*), *Categories*, where you add, rename and delete categories (see the section above), *Monthly budgets* (*Budget mensili*), where you set a budget for each category (see *Set a monthly budget*), *Opening balances* (*Saldi iniziali*), *Import from Excel* (*Importa da Excel*), *Import from Cashew* (*Importa da Cashew*) and *Export and restore* (*Esporta e ripristina*).
- *Investments* holds two switches. *Investments tab* (*Scheda Investimenti*) is on by default. Off hides the tab, *Trade* and the *Investments* row on *Home*, but keeps your trades and other data, and the profits of sales still count in *Earned*. *Market prices* (*Prezzi di mercato*) is off by default and fetches prices from the internet (see *Turn on market prices*).
- *App* holds the row *Language* (*Lingua*), which sets the language of the app (see *Choose the app language*), and four switches. *Budgets* (*Budget*) is on by default. Off hides the budgets on *Summary*, in *Month* and *Year*, and the *Monthly budgets* row, but keeps the budgets you set (see *Check your budgets on Summary*). *Pots* (*Salvadanai*) is off by default. Off hides the *Pots* tab, the pot chart of an account, the row *Paid from* and the notes about pots, and keeps the pots and their money (see *Turn pots on or off*). *Button vibration* (*Vibrazione dei pulsanti*) is on by default (see *Turn button vibration on or off*). *App lock* (*Blocco dell'app*) is off by default (see *Lock the app*).
- *Help*#idx("Help") holds *Show the tour*#idx("Show the tour") (*Mostra la guida*), which replays the first-start tour without deleting your entries, *User manual*#idx("User manual") (*Manuale d'uso*) and *App documentation*#idx("App documentation") (*Documentazione dell'app*). The last two open this manual and the reference of the screens as PDFs for your installed version, in the browser, and need an internet connection.
- *About*#idx("About") shows the app name with its version, *Check for updates* (*Controlla aggiornamenti*), and *Releases* (*Versioni*), which opens the public releases page in the browser. The page ends with "Your data stays on this phone." (*I tuoi dati restano su questo telefono.*)

The language of the app is chosen in *Settings* (see *Choose the app language*). By default it is the language of the phone.

== Choose the app language <howto-app-language>

Use the app in English or in Italian, whatever the language of the phone.#idx("Language", "choice")

+ Open *Settings* (the gear at the top right of *Home*) and tap *Language* (*Lingua*). It is the first row of the group *App* (*App*).
+ In the dialog *Language* (*Lingua*), choose *Phone language* (*Lingua del telefono*), *English* or *Italiano*. The dialog closes.

*Result:* the screens change language at once, with the dates and the numbers. The choice stays after you close the app. *Phone language* follows the language of the phone again. The choice is not in the backup file (see *Back up and restore your data*).

== Read the name of a button <howto-hints>

Some buttons show only an icon. Press and hold one to see its name.#idx("Long press")

+ Press and hold an icon-only button, for example an arrow that changes the month or the year, the gear at the top right of *Home*, the back arrow, the search icon of *Activity* or the refresh icon of *Investments*.
+ Keep your finger on it. A small message with the name of the button appears above it.
+ Lift your finger. The message goes away by itself.

*Result:* a long press only shows the name: the button does not do its action. A short tap does its action as before.

== Turn button vibration on or off <howto-vibration>

+ In *Settings* (*Impostazioni*), tap the switch *Button vibration* (*Vibrazione dei pulsanti*), in the group *App*.

*Result:* while it is on#idx("Button vibration"), the phone vibrates briefly when your finger lifts at the end of a tap on a button, a row that opens something, a tab, a switch, a chart bar or a menu item, including inside a dialog. Scrolling and tapping empty space do not vibrate. The app follows the touch feedback setting of the phone, so it stays still if that is off.

== Lock the app <howto-lock>

+ In *Settings*, tap the switch *App lock*#idx("App lock"), under *Button vibration*.
+ When the phone asks, unlock it with your fingerprint, face, PIN, pattern or password. The switch turns on only after a successful unlock.

#shot("lock_screen.png", [The lock screen, with "Unlock to see your accounts." (*Sblocca per vedere i tuoi conti.*) and the button *Unlock* (*Sblocca*).])

*Result:* the app has no PIN of its own and uses the lock of your phone.#idx("App lock") It asks you to unlock it at every start, and when you come back after more than a minute away. Within a minute, for example after choosing a file for an import or backup, it does not ask. The unlock prompt opens by itself, and if you cancel it, tap *Unlock*. Afterwards you are back where you were, with a half-typed form as you left it.

While the lock is on, the list of recent apps shows no content and screenshots of the app are blocked. If the phone has no screen lock, "Set a screen lock on the phone first." appears and the switch stays off: set a PIN, pattern or password in the Android settings and try again. Tap the switch again to turn the lock off, which needs no unlock.

// ---------------------------------------------------------------- 8 Questions
= Questions and problems

== I cannot see my file in the picker <howto-problem-picker>

- Check the extension#idx("Problems")#idx("Problems", "file not shown in the picker"): `.xlsx` for the workbook, and `.csv` for the rules file and for the Cashew file.
- Open the menu (☰) of the picker and choose *Downloads*, or the folder where you saved the file.
- If the file is in Google Drive or in an email, save it to the phone first, then open it from the folder.

== Many rows are in Other <howto-problem-other>

The preview shows how many rows had no matching rule.#idx("Problems", "many rows in Other") Add rules for their words (see *Fix rows that landed in Other*) and import again.

== Some rows are missing after the Cashew import <howto-problem-cashew>

- Look at *Skipped rows* in the preview. A line *Unknown currency* counts the rows whose currency the app does not offer, which are not imported (see *Import from Cashew*).#idx("Problems", "rows missing after the Cashew import")
- Check that the export used *All Time*, and that the account of the missing rows was selected in Cashew's export. Export again and import again: the new import replaces the earlier Cashew entries.

== The balances do not match my workbook <howto-problem-balance>

- On the *Opening balances* (*Saldi iniziali*) page#idx("Problems", "balances do not match"), remove amounts you no longer need. An import replaces a typed opening balance only for the accounts the workbook sets.
- In the preview, check "Skipped rows", "Not a number" and "Dates corrected". A skipped cell is not counted.
- Compare the year sheet with *Activity* (*Movimenti*) for the same month. A row in the wrong month has the wrong date in the workbook.
- After correcting the workbook, import it again.

== Android says the app was not installed when I update <howto-problem-install>

Android refuses an update signed with a different key.#idx("Problems", "app not installed on update") That happens when the installed app is a debug build or a copy from another source. Uninstall it and install the release again. *Uninstalling deletes all data on the phone.* Import your workbook again and re-enter your opening balances. Only the official releases from the releases page update in place. Version 3.0.0 does not update 2.5.1 or older at all: it installs next to them (see *Move to version 3.0.0*).

== I want to start again from a blank sheet <howto-problem-blank>

*Show the tour* (*Mostra la guida*) does not clear your data.#idx("Problems", "starting again") To delete everything, clear the storage of the app in the Android settings:

+ Open the Android *Settings* of the phone, not the app.
+ Tap *Apps*, then *Accounting*.
+ Tap *Storage* (*Storage & cache* on some phones), then *Clear storage* (or *Clear data*).

Menu names differ between phone makers. Clearing the storage deletes all entries, categories, rules and opening balances, and the first start then shows the tour again.

== Where is my data stored, and is it sent anywhere? <howto-problem-privacy>

Only on the phone#idx("Privacy"), in the private storage of the app. The app sends no entries, balances or documents to any server. It goes online#idx("Internet") only for the daily update check, which reads the public list of releases on GitHub, when you open the manuals from *Help*, and, if you turn on *Market prices*, to fetch prices. Only the ticker symbols are sent for prices. The exchange rates come from Yahoo Finance only while the app uses another currency (an account or an entry in a currency other than the main one); then only the currency codes and dates are sent. With one currency, nothing is sent for rates. The row *Open on Yahoo Finance* opens a page in the browser when you tap it: the app sends nothing for it, and the browser sends the symbol in the address. The app does not turn off the backup of Android, so if your phone backs up app data to your Google account, that backup may include your data. Check the backup settings of your phone.

// ---------------------------------------------------------------- 9 Glossary
= Glossary <howto-glossary>

#[
#set par(justify: false)
#table(
  columns: (auto, 1fr),
  inset: 5pt,
  stroke: 0.4pt + luma(180),
  table.header([*Term*], [*Meaning*]),
  [Account], [Where money is kept: *Bank account*, *Cash*, or an account you add, such as savings. The *Postal account* exists only if you had one.],
  [Closed account], [An account you closed. It is hidden from *Home* and the forms once its balance is zero, and its entries stay. You can reopen it.],
  [Cash on the exchange], [Deposits minus withdrawals, minus purchases, plus sales on the crypto exchange.],
  [Coin], [A cryptocurrency you buy or sell, for example *Alphacoin*. Its trades are kept apart from stock trades.],
  [Invested], [What you paid for the stocks or coins you still hold. It is not the money you put into an exchange, which is *Deposited*.],
  [Unrealized gain], [The gain or loss of what you still hold: its value at the price you typed, minus its cost. It becomes *Realized* when you sell.],
  [Deposited], [The money you put into the crypto exchange in total. What you took out is *Withdrawn*.],
  [Entry], [One line in *Activity*: a spending, refund, earning, transfer or opening balance.],
  [Expense], [Money you spent. It counts in *Spent* and in the category chart.],
  [Refund], [Money you got back on a purchase. It lowers the spending of its category and month.],
  [Earning], [Money you received. It counts in *Earned*, not in spending.],
  [Transfer], [Money that moves from one account to another, or into and out of an investment. Neither spending nor earning.],
  [Opening balance], [The money an account held before your first entry.],
  [Rule], [A line of the rules file: a pattern in a description and the category to use for it.],
  [Trade], [One purchase or sale of a stock, with its ticker, quantity and price.],
  [Gift], [Shares you received as a gift. They are booked on no account, and their cost is the price per share you typed for the day you received them.],
  [Holding], [The shares of one stock that you still own.],
  [Realized gain], [The profit or loss of a sale: its price minus the average cost of the shares sold. It counts as *Investment income* in *Earnings*, in the month of the sale.],
  [Movement], [A line that changes an account balance, shown in the list of an account, in a total, or in *Activity*.],
  [Budget], [A monthly spending limit for one expense category, set in *Monthly budgets*. *Summary* shows how much of it you have used, for a month, and for a year as the monthly budget times 12 (the *Yearly budgets*).],
  [Market symbol], [The symbol that *Market prices* uses to fetch the price of a stock or coin, for example with an exchange suffix such as `.DE`.],
  [Main currency], [The currency of all totals, budgets and prices. Euro at first. You can change it in *Settings*, *Main currency*.],
  [Exchange rate], [How much one unit of a currency is worth in the main currency on a day. The app gets it from Yahoo Finance.],
  [Not final yet], [A rate that the app may still recalculate: the rate of an entry that is newer than the last complete refresh of its currency. Shown as *Rate not final yet*.],
  [Cashew export], [The CSV file that the budget app Cashew writes with *Export CSV File*. *Import from Cashew* reads it.],
  [Pot], [Part of the money of one or more accounts, set aside under a name. Pots never change a balance. See *Pots*.],
  [Set aside], [The money the pots hold in an account, in one currency.],
  [Free money], [An account's balance minus the money set aside in it. Shown as *Free* (*Liberi*). Never below zero.],
  [Backup], [A copy of all your data in one zip file with an Excel workbook and your rules, made with *Export* or *Automatic backup* and loaded with *Restore from a file*. Keep it private.],
)
]

#pagebreak()

= Index

This index lists the subjects of this manual, with the pages where each one is explained. An Italian label of the app points to the English term to look up.#see-also("Riepilogo", "Summary")#see-also("Movimenti", "Activity")#see-also("Andamento", "Trends")#see-also("Investimenti", "Investments")#see-also("Scheda Investimenti", "Investments tab")#see-also("Impostazioni", "Settings")#see-also("Aggiungi spesa", "Add expense")#see-also("Elimina", "Delete")#see-also("Duplica", "Duplicate")#see-also("Conto corrente", "Bank account")#see-also("Contanti", "Cash")#see-also("Conto postale", "Postal account")#see-also("Conti", "Accounts page")#see-also("Categorie", "Categories page")#see-also("Saldi iniziali", "Opening balance")#see-also("Importa da Excel", "Import from Excel")#see-also("Importa da Cashew", "Import from Cashew")#see-also("Valute", "Currencies")#see-also("Valuta principale", "Main currency")#see-also("Tasso di cambio", "Exchange rate")#see-also("Tasso non ancora definitivo", "Not final yet")#see-also("Esporta e ripristina", "Export and restore")#see-also("Ripristina da un file", "Restore from a file")#see-also("Budget mensili", "Monthly budgets")#see-also("Prezzi di mercato", "Market prices")#see-also("Blocco dell'app", "App lock")#see-also("Vibrazione dei pulsanti", "Button vibration")#see-also("Simbolo di mercato", "Market symbol")#see-also("Apri su Yahoo Finance", "Open on Yahoo Finance")#see-also("Entrata", "Earning")#see-also("Trasferimento", "Transfer")#see-also("Operazione", "Trade")#see-also("Rimborso", "Refund")#see-also("Speso", "Spent")#see-also("Entrate", "Earned")#see-also("Azioni", "Stocks")#see-also("Cripto", "Crypto")#see-also("Regalo", "Gift")#see-also("Carta di credito", "Credit card")#see-also("Metodo di pagamento", "Payment method")#see-also("Aggiorna prezzi", "Refresh prices")#see-also("Prezzi non trovati", "Prices not found")#see-also("Posizioni chiuse", "Closed positions")#see-also("Posizioni aperte", "Holdings")#see-also("Cerca", "Search")#see-also("Analizza", "Analyze")#see-also("Importa", "Import")#see-also("Mostra la guida", "Show the tour")#see-also("Manuale d'uso", "User manual")#see-also("Documentazione dell'app", "App documentation")#see-also("Aiuto", "Help")#see-also("Informazioni", "About")#see-also("Mese", "Period")#see-also("Anno", "Period")#see-also("Altro", "Other category")#see-also("Altre entrate", "Other income")#see-also("Carte", "Cards")#see-also("Per categoria", "By category")#see-also("Liquidità sull'exchange", "Cash on the exchange")#see-also("Altri investimenti", "Other investments")#see-also("Fondo pensione", "Pension fund")#see-also("Saldo", "Balance")

#analytical-index()

// ---------------------------------------------------------------- end

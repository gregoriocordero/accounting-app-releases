#import "index.typ": *
#set document(title: "Accounting App: App documentation")
#set page(paper: "a4", margin: 2cm, numbering: "1")
#set text(size: 11pt, lang: "en")
#set par(justify: true)
#set heading(numbering: "1.")
#set figure(gap: 0.6em)

// Phone screenshot, about 45% of the text width.
#let shot(file, caption) = figure(
  image("screenshots/" + file, width: 45%),
  caption: caption,
)

// ---------------------------------------------------------------- title block
#align(center)[
  #v(2.5cm)
  #text(size: 24pt, weight: "bold")[Accounting App: App documentation]
  #v(0.4cm)
  #text(size: 12pt)[Version 3.2.4 for Android]
  #v(1.2cm)
]

#outline(title: [Contents], depth: 2)

#pagebreak()

// ---------------------------------------------------------------- 1. Overview
= Overview

The Accounting App tracks your money on your Android phone. Every movement belongs to an account: the bank account, cash, or any account you add, such as savings. The app shows the total balance and each account's balance, spending and earnings by category for a month or a year, how they change over time, and your investments in stocks, ETFs and crypto coins with cost and gains.

You add expenses, earnings and investment trades by hand, import the whole ledger from an Excel workbook (`.xlsx`), or import the entries of a Cashew CSV export (see @import and @cashew). Accounts can hold several currencies, and the totals are in one main currency (see @rates). Everything lives in a local database on the phone, and the app uses the internet only for the check for a newer release (when you ask for it, or once a day if you turn on *Check for updates automatically*), for exchange rates while you use another currency, and, when *Market prices* is on, for stock and coin prices (see @privacy). The two manuals in *Help* open online, in the browser, and so does the Yahoo Finance page that the row *Open on Yahoo Finance* opens (see @market). The app itself sends nothing for that page. The app follows the phone's language#idx("Language"), English or Italian, and has no language setting of its own. Amounts are in the main currency, which is euro (€) at first.

== First-run tour <tour>

When the app opens with no entries, a welcome card#idx("Tour") starts by itself and guides you through a practice entry. The card offers *Start the tour* (*Inizia la guida*) and *Skip* (*Salta*).

On the first start only, either button is followed by the dialog *Your options* (*Le tue opzioni*)#idx("Your options"), which says "Choose now. You can change these later in Settings." It does not appear when you replay the tour from *Settings*. It holds seven switches that work as in *Settings* and apply at once: *Investments tab* (on), *Budgets* (on), *Market prices* (off), *Button vibration* (on), *App lock* (off), *Check for updates automatically* (off) and *Pots* (*Salvadanai*, off). Turning on *App lock* asks for the phone's unlock, so the phone needs a screen lock (see @settings). *Continue* (*Continua*) closes the dialog: after *Start the tour* the tour goes on with step 1, and after *Skip* the app opens with no tour.

#shot("tutorial_options.png", [The *Your options* dialog at the first start.])

The tour starts with two steps on the practice entry: on *Home*, tap *Add expense* (*Aggiungi spesa*), the only button that responds; then fill in the form, an amount, a category and an account, and tap *Save* (*Salva*). After that the tour walks through every tab in order: *Home*, *Summary* (*Riepilogo*), *Trends* (*Andamento*), *Activity* (*Movimenti*) and *Investments* (*Investimenti*) when that tab is on, and *Pots* (*Salvadanai*) when *Pots* is on. Each tab has one stop per main part (see @tab-tours), and the last stop is on *Home*, at the question mark. The card reads *Step x of n*: with the default options the tour has 23 steps. The Investments stops and the budget stop drop out when their switches are off, and the two Pots stops come in when *Pots* is on. Each stop dims the screen except the element it explains, and the card explains that element. *Next* (*Avanti*) and *Back* (*Indietro*) move between the stops, *Finish* (*Fine*) on the last stop ends the tour, and *Skip* (*Salta*) ends it at any stop.

During the tour the bottom bar, the tabs, the swipes and the dimmed screen take no tap. The practice entry#idx("Tour", "practice entry") is deleted when the tour ends, so enter nothing personal during the tour.

#shot("tutorial_tour.png", [A middle stop of the tour, on *Summary*: the chart is lit and the card explains it.])

*Finish* and *Skip* both delete the practice entry, so the ledger is blank again, and *Finish* adds "That was the tour. Your practice expense is gone." The tour does not start again by itself, but *Show the tour* (*Mostra la guida*) in *Settings* replays it, never touching your own entries.

== Tab tours <tab-tours>

Every tab has a question mark (?) button#idx("Tab tour") that shows the tour of that tab alone, *Tour of this tab* (*Guida di questa scheda*). It is at the top right: on *Home* it sits to the left of the gear, and on the other tabs it sits in its own row above the title. The card shows *Step x of n*, *Back* (*Indietro*) and *Next* (*Avanti*), and *Close* (*Chiudi*) at any stop. On the last stop the button reads *Done* (*Fine*). The phone's Back button closes the tour. While it runs, the tabs and the content take no tap. The stops are:

- *Home*: the account balances (tap an account to see its movements), the buttons *Add expense* and, under it, *Earning*, *Transfer* and *Trade*, and the gear, which opens *Settings*.
- *Summary* (*Riepilogo*): the *Spent* and *Earned* switch, the period (arrows or swipe), the chart with its legend, the rows *By payment method*, and *Budgets* when the *Budgets* switch is on.
- *Trends* (*Andamento*): the view (months or years, bars or lines), the account choice or *Cards* (*Carte*), the chart (tap a bar for its value, tap the chart title for its movements, and in the monthly view swipe or use the arrows for another year), and the category at the bottom.
- *Activity* (*Movimenti*): the month (arrows or swipe), the search, the filters *All* (*Tutti*), *Spent* (*Spese*), *Earned* and *Transfers* (*Trasferimenti*), and the entries, where a tap changes or deletes one.
- *Investments* (*Investimenti*): the *Stocks* (*Azioni*) and *Crypto* (*Cripto*) chips, the value and the holdings, the price status with *Refresh prices* when *Market prices* is on (or the note to turn it on when it is off), and *Add trade* (*Aggiungi operazione*).
- *Pots* (*Salvadanai*), when the switch is on: the total set aside, and the button *New pot* (*Nuovo salvadanaio*) (see @pots).

// ---------------------------------------------------------------- 2. Navigation
= Navigation

The *bottom bar*#idx("Bottom bar") has five tabs: *Home*, *Summary* (*Riepilogo*), *Trends* (*Andamento*), *Activity* (*Movimenti*) and *Investments* (*Investimenti*). With the *Investments tab* switch off in *Settings*, it has four. With the *Pots* switch on, a sixth tab, *Pots* (*Salvadanai*), comes last (see @pots). Each tab has its own section below (see @home, @summary, @trends, @activity, @investments and @pots). *Settings* (*Impostazioni*) is not a tab: the gear at the top right of *Home* opens it (see @settings).

Every total shown in a tab opens the entries behind it (see @movements). *Swipe.*#idx("Swipe") On the bottom bar, swipe left for the next tab and right for the previous one, in the order of the bar. There is no wrap-around, and the *Investments* tab is skipped when it is off. A swipe needs a drag longer than 48 dp. On *Summary*, *Trends* (monthly view) and *Activity*, a swipe anywhere on the page changes the period instead (see those sections). The whole page slides along with the finger when the tab changes: the next tab comes in from the right. A change of month or year moves only the period name and the data (the *Activity* list, the *Trends* charts); the title, the switches and the arrows stay still. On *Summary* the chart changes shape to the figures of the new period, and the total in its centre counts to the new value.

Forms, *Settings* and its pages, and the stock, coin, other-investments and cash pages are full-screen with no bottom bar. The back arrow, the back gesture and the phone's back button return you to the previous screen.

On a phone the app stays upright when you turn it sideways, even with rotation on, and it does not switch to landscape.#idx("Screen orientation") On a tablet it can still turn. The file picker belongs to the phone, not to the app, so it may turn.

*Double tap.*#idx("Double tap", "tab") Tap a tab at the bottom twice quickly to bring its page back to its default layout, scrolled to the top: *Summary* (*Riepilogo*) shows *Spent* (*Speso*) and *Month* (*Mese*) for the current month; *Trends* (*Andamento*) shows *Month* and *All* (*Tutti*) for the current year, with the category the app chooses, and keeps the *Bars* or *Lines* choice; *Activity* (*Movimenti*) shows the current month and *All*, with the search closed; *Investments* (*Investimenti*) shows *Stocks* (*Azioni*); *Pots* (*Salvadanai*) and *Home* only scroll to the top. The double tap works on the open tab and on another tab, where the first tap opens it. A single tap does nothing extra on the open tab, and it is not delayed. Nothing you entered or set changes, and the double tap is off during the first-run tour.

*Long press.*#idx("Long press") A long press on an icon-only button, such as an arrow that changes the month or the year, the gear of *Home*, the back arrow or the search icon, shows the name of the button in a small message that goes away by itself. A short tap still does the action of the button.

Three terms recur in this guide:

- *Account*#idx("Account") is where the money is: *Bank account* (*Conto corrente*), *Cash* (*Contanti*) or an account you add. The *Postal account* (*Conto postale*) exists only for those who already had one.
- *Payment method*#idx("Payment method") applies to bank-account expenses only: *Direct* (*Diretto*), *Credit card*#idx("Credit card") (*Carta di credito*) or *Corporate credit card* (*Carta di credito aziendale*). Expenses on any other account are always direct.
- *Transfer*#idx("Transfer") is a movement that changes a balance without being spending or earning: a move between two accounts, a cash withdrawal, an investment purchase or sale, a loan movement, an opening balance.

// ---------------------------------------------------------------- 3. Home
= Home <home>

#figure(
  image("screenshots/home.png", width: 45%),
  caption: [The Home tab: the total balance, the store balances, the *Investments* row and the add buttons.],
) <fig-home>

*Home*#idx("Home") has no title. At its top right, the question mark (?) opens the tour of *Home* (see @tab-tours), and the gear opens *Settings*. The *Total balance*#idx("Balance") (*Saldo totale*) is the sum of all accounts in the main currency and includes every movement, transfers too, but not your investments. Below it, *Bank account*, *Cash*#idx("Cash") and each account you added show one balance each, in the order you created them, and tapping one lists its movements (see @movements). A closed account is listed only while its balance is not zero. An account with other currencies shows its own amount, or its total with the amount of each currency under its name (see @rates).

The *Investments* row (*Investimenti*)#idx("Investments") shows the market value of your open stocks and ETFs, using the latest price, typed or fetched (see @market), and the cost of a holding with no price. Coins are not in it: they are on the *Crypto* chip of the tab. It is empty when no stock is open, and it opens the *Investments* tab (see @investments). Buying a stock lowers the balance of the account you chose, and the stock's value appears here instead.

At the bottom, *Add expense* (*Aggiungi spesa*)#idx("Add expense") is the main button. Under it, three quiet buttons share one row: *Earning*#idx("Earning") (*Entrata*), *Transfer*#idx("Transfer") (*Trasferimento*) and *Trade*#idx("Trade") (*Operazione*). They open the entry form (see @edit), the transfer form (see @edit) and the trade form (see @investments). With investments off, *Trade* is hidden and the other two share the row. On a wide screen, 600 dp or more, all four buttons share one row, with *Add expense* twice as wide as the others.

// ---------------------------------------------------------------- 4. Summary
= Summary <summary>

#grid(
  columns: (1fr, 1fr),
  gutter: 1cm,
  [#figure(
    image("screenshots/spending_month.png", width: 95%),
    caption: [Summary with the *Spent* chip selected: the donut, the category rows and *By payment method*.],
  ) <fig-spending-month>],
  [#figure(
    image("screenshots/earnings_month.png", width: 95%),
    caption: [Summary with the *Earned* chip selected: the same layout, with no footer.],
  ) <fig-earnings-month>],
)

The *Summary* tab (*Riepilogo*)#idx("Summary") shows where your money went or where it came from. Two chips in the title row choose the side, *Spent*#idx("Spent") (*Speso*) or *Earned*#idx("Earned") (*Entrate*), and both share one period#idx("Period"), so switching keeps the month or year you are looking at. The next row holds the chips *Month* (*Mese*) and *Year* (*Anno*) and the period selector, which shows a label such as "Nov 2026" between arrows announced as "Previous month" and "Next month" (or year). A swipe anywhere on the page changes the period too, with the same limits as the arrows. Only the period name and the donut and legend move; the title row and the chips stay still. The donut morphs to the new slices over about half a second, and a category that appears grows from nothing. The budget bars move to their new values in the same time.

The donut#idx("Donut chart") shows the total of the period in its centre. The five largest categories get a slice each, and any further ones with amounts are added together into *Other categories*#idx("Other category") (*Altre categorie*) for spending or *Other earnings* (*Altre entrate*) for earnings. The legend has a row for each slice, with its amount and its share of the total.

Tap a legend row to list the entries of that category in the period, a refund marked with "+" (see @movements). The *Other categories* row lists the entries of every category it holds. Tap an entry to edit it; Back or *Save* returns to the list.

Under the spending legend only, *By payment method* (*Per metodo di pagamento*)#idx("By payment method")#idx("Summary", "by payment method") has rows in a fixed order: *Bank account – direct*, *Credit card*, *Corporate credit card*, *Cash*, then one row for each other account, named after it. A closed account has a row only while its total is not zero, and the postal account only if you have one. A row with no spending shows zero, and tapping one lists the expenses paid that way (see @movements).

*Spent*#idx("Summary", "spent") counts spending only, leaving out earnings, transfers, investments, loans and opening balances. A refund, which is a negative expense, lowers the spending of its own month and category, and a category whose spending is zero or less is not shown. An empty period shows a grey ring in place of the donut, above the text "Nothing spent in this period." or "Nothing earned in this period."

*Budgets* (*Budget*)#idx("Budget", "on Summary")#idx("Summary", "budgets") is a section under the *Spent* legend, shown while the *Budgets* switch is on (see @budgets). In *Month* its title is *Monthly budgets* (*Budget mensili*); in *Year* it is *Yearly budgets* (*Budget annuali*)#idx("Yearly budgets"). Each budgeted category has its spending of the period, its budget for the period, a thin bar, and then *€x left* or, in red, *€x over*. The category that has used the largest share of its budget comes first. In *Year* the budget of a category is its monthly budget times 12, also for the current year. With two or more budgets, the first row is *All budgets* (*Tutti i budget*), which adds them all up. Refunds lower the spending. Tapping a row lists the expenses of that category for the period. With no budget yet, the section shows one row, *No budget yet. Tap here to add one.* (*Nessun budget. Tocca qui per aggiungerne uno.*), which opens the *Monthly budgets* page. The section is not shown in *Earned*.

#shot("summary_budgets.png", [The *Monthly budgets* section under the *Spent* legend: the row *All budgets*, then one row for each budgeted category.])
#shot("summary_budgets_year.png", [The *Yearly budgets* section in *Year* mode: each monthly budget times 12, against the spending of the year.])

*Earned*#idx("Summary", "earned") counts earning rows only. *Investment income* (*Redditi da investimenti*)#idx("Investment income") holds the dividends and interest you record, and also the profit of each stock sale in the month of the sale: the sale price minus the average cost, with a loss lowering it. The sale itself stays a transfer and changes no balance. A sale whose purchase is not in the app has no gain to count.

// ---------------------------------------------------------------- 5. Trends
= Trends <trends>

#grid(
  columns: (1fr, 1fr),
  gutter: 0.5cm,
  [#figure(
    image("screenshots/trends_monthly.png", width: 95%),
    caption: [Trends with the *Month* chip: one bar per month.],
  ) <fig-trends-monthly>],
  [#figure(
    image("screenshots/trends_yearly.png", width: 95%),
    caption: [Trends with the *Year* chip: one bar per year.],
  ) <fig-trends-yearly>],
  [#figure(
    image("screenshots/trends_lines.png", width: 95%),
    caption: [The same charts drawn as lines, with a dot for each value.],
  ) <fig-trends-lines>],
  [#figure(
    image("screenshots/trends_cards.png", width: 95%),
    caption: [The *Cards* view: card spending by card.],
  ) <fig-trends-cards>],
)

The *Trends* tab (*Andamento*)#idx("Trends") shows how your money changes over time. Under the title, the chips *Month* (*Mese*) and *Year* (*Anno*)#idx("Period") sit on the left, and two small icons on the right choose bars or lines#idx("Chart")#idx("Chart", "bars or lines"). Lines carry a dot for each value and, in the current year, stop at the current month. The app remembers the style. A second row chooses the account: *All* (*Tutti*), then one chip for each account with its short name, *Bank* (*Banca*), *Cash* (*Contanti*) and the accounts you added, then *Cards*#idx("Cards") (*Carte*). A closed account keeps its chip. *All* adds up every account, so transfers between them cancel out. If the chosen account no longer exists, the tab goes back to *All*.

*Month* shows the twelve months of one year, and the year selector in the title row moves between years with entries. *Year* shows one group per year, from the first year with an entry to the last. Months are labelled with the first letter of their name and years with their number. With no entries in the period, the tab says "No movements in this period." instead of the charts.

For one account the tab shows two charts. *Balance* (*Saldo*)#idx("Balance") has one bar per period with the balance at its end, carried over from before. *Earned and spent* (*Entrate e spese*) has two bars per period, *Earned* for earnings and *Spent* (*Speso*) for expenses after refunds. A third chart, *Saved (earned − spent)* (*Risparmiato (entrate − spese)*)#idx("Saved"), shows one bar per period for earned minus spent, and a bar below zero means you spent more than you earned. It appears for *All* and for every account, but not for *Cards*. The last two charts leave out transfers, opening balances and stock trades, except that the profit of each sale counts as earned in the month of the sale (see @summary).

The *Cards* view shows only *Card spending*#idx("Card spending") (*Spese con carta*): bank-account expenses paid by card, as two separate series per period, *Credit card* and *Corporate credit card*.

One period is always selected: the current month in the current year, otherwise the last one. Tap another bar or point to select it. The choice resets when the number of periods changes.

Each chart has a header with its title on the left and the selected period and its value on the right (a month shows only its short name, such as Dec, because the year is in the title row). A chart with two series lists them on a second line, each with a colour dot, name and value. Tap the header to open the movements of that period for the chosen account (see @movements). The charts have no gridlines or axis labels, only a line at zero, and unselected periods are paler.

In the *Month* view, a swipe anywhere on the page changes the year, with the same limits as the year selector. Only the charts move; the title row and the chips stay still. A horizontal drag on a chart that scrolls sideways scrolls the chart and does not change the tab.

*By category*#idx("By category") (*Per categoria*) at the bottom follows one category over time. Its read-only field *Category* (*Categoria*) lists the spending categories under *Spending* (*Spese*), then the earning categories under *Earnings* (*Entrate*), each sorted by name. Until you choose, it shows the spending category with the most spending in the displayed year, or the first category when nothing was spent.

The chart shows that category per month or per year, as bars or lines like the others. It always counts all accounts, so the account chips do not change it and it appears in every account view. Spending is net of refunds, as in *Summary*, and *Investment income* includes the gains of stock sales. Spending categories are drawn in orange and earning categories in blue. Tapping the header lists the entries of that category for the month or year (see @movements). With no entries, the section says "No entries in this category."

#shot("trends_category.png", [The *By category* section: the category *Fuel, tolls, parking, car wash* as monthly bars.])

// ---------------------------------------------------------------- 6. Activity
= Activity <activity>

#figure(
  image("screenshots/activity.png", width: 45%),
  caption: [The *Activity* tab: the month, the filter chips and the entries grouped by day.],
) <fig-activity>

The *Activity* tab (*Movimenti*)#idx("Activity") lists every entry of one month, newest first, under day headings such as "Sat 28". The month selector is in the title row. Four chips filter the list#idx("Activity", "filters"): *All* (*Tutti*), *Spent* (*Spese*) for expenses including refunds, *Earned* (*Entrate*) for earnings, and *Transfers* (*Trasferimenti*) for transfers, investment and loan movements and opening balances. A swipe anywhere on the page changes the month, as the arrows do. Only the list moves; the title row, the chips and the search stay still.

*Search.*#idx("Search")#idx("Activity", "search") The search icon in the title row replaces that row with the field *Search entries* (*Cerca movimenti*). The search covers every month, newest first, under day headings with the year, such as "Tue 1 Dec 2026". The field matches the entries that hold every word you type, in any order. A word can be a piece of a word, so `cof` finds `Coffee`; capitals and accents do not matter. The words are looked for in the description, the category, the account or payment method, and the other account of a transfer. A word can also be an amount, such as `12.50`. A star (`*`) stands for any text and a question mark (`?`) for one character, so `sup*ket` finds `Supermarket`. The four filter chips still apply. The text is kept when you open an entry and come back. The X button closes the search and returns to the month. A search with no match says "No results" (*Nessun risultato*).

*Total and years.* While a search has results, a total#idx("Activity", "search total") sits between the chips and the list, labelled "Total · 2 entries" (*Totale · 2 movimenti*). It is the signed sum of every listed row in the main currency: money in and refunds are plus, money out and spending are minus. It covers every listed row, including rows found by category, account or amount, and it follows the category row described below. The chips change it: with *Spent*, it is spending minus refunds. The two rows of a transfer between two of your accounts, when both are listed, cancel out; between two foreign currencies a small difference can remain. An amount in another currency counts at its value in the main currency. The total does not scroll with the list. When the results come from more than one year, the total has an arrow. Tap the total to see one line per year, with its number of entries and its sum, such as "2026 · 6 entries" (*2026 · 6 movimenti*).#idx("Activity", "search total by year") The years follow the chips and add up to the total. They are the first lines of the list, so they scroll with it. Tap the total again to close them. With results from one year only, the total has no arrow and does not open. The total is not part of your data or your backup. The X empties it and closes the years, and so does closing the app from the recent apps. If you only leave the app with Home, the search and its total can still be there when you come back.

*Category.*#idx("Activity", "category filter") The row *Category* (*Categoria*) sits between the chips and the total, showing the chosen category or *All* (*Tutti*). It appears only while the results hold two or more different categories, where transfers and opening balances count as one. Tap it to open the list: *All* is on top while its field *Search categories* (*Cerca categorie*) is empty, and below it are only the categories found in the results. A pick closes the list and moves the results to their top. The results, the total, its count and the years follow the chosen category. Transfers and opening balances have no category, so they show only under *All*. The choice stays when you change the text or a chip, and when you open an entry and come back. A choice that is not in the current results is not applied, and the row shows *All* until that category is back in the results. The X clears the category choice too.

#shot("activity_search.png", [A search for a word in *Activity*: the matching entries of every month, under their day headings, the *Category* row, and the total above them, with its years open.])

A row is titled with the description, or the category name when the description is empty, or *Opening balance* (*Saldo iniziale*) for an opening balance. The second line holds the category and, after a dot, where the money went or came from: the short name of the card, *Credit card* (*Carta di credito*) or *Corporate card* (*Carta aziendale*), for an expense paid by card, otherwise the name of the account, *Bank* (*Banca*), *Cash* (*Contanti*) or the name you gave an account you added. The amount is on the right: money out has a minus sign, and money in has a plus sign and is shown in blue.

A transfer#idx("Transfer", "between accounts") between two of your accounts shows as two rows, one on each account. Its title is the description, or *Transfer to* (*Trasferimento a*) with the account for money out, and *Transfer from* (*Trasferimento da*) for money in. Tap a row to edit it (see @edit). A transfer between accounts opens the transfer form (see @edit), the account movement of an investment trade opens that trade instead (see @investments), and a crypto deposit or withdrawal opens its own form (see @crypto). A month with nothing for the chosen filter says "Nothing recorded this month."

// ---------------------------------------------------------------- 6b. Movements
= Movements behind a total <movements>

#figure(
  image("screenshots/movements_account.png", width: 45%),
  caption: [The movements of a bank account: the balance at the top, then the rows, newest first.],
) <fig-movements-account>

Every total#idx("Movements")#idx("Movements", "behind a total") in the tabs opens the rows behind it, newest first and grouped by day, with the total and its label at the top:

- *Home*: an account balance opens every movement of that account. The label is *Balance* (*Saldo*). With *Pots* on and a pot holding money there, the page opens with the division of the account first (see @pots).
- *Summary*: a category opens its expenses in the period, and a row of *By payment method* opens the expenses paid that way. The label is *Total* (*Totale*), and refunds lower it.
- *Trends*: a chart header opens the movements of that month or year for the chosen account, labelled *Balance change* (*Variazione del saldo*), which is money in minus money out. For *Cards* it opens the card expenses, labelled *Spent*. The *By category* header opens the entries of that category.

Rows look as in *Activity*. Tap one to open its form (see @edit), or its trade for the movement of an investment trade (see @investments). Back returns to the list, and Back again to the tab with the same period or account.

// ---------------------------------------------------------------- 7. Adding and editing
= Adding and editing entries <edit>

#grid(
  columns: (1fr, 1fr),
  gutter: 1cm,
  [#figure(
    image("screenshots/expense_new.png", width: 95%),
    caption: [The *Add expense* form, with its default values.],
  ) <fig-expense-new>],
  [#figure(
    image("screenshots/earning_new.png", width: 95%),
    caption: [The *Add earning* form.],
  ) <fig-earning-new>],
)

*Add expense*#idx("Add expense") and *Earning*#idx("Earning") on *Home* open the form. To edit an entry#idx("Edit")#idx("Activity", "editing"), tap its row in *Activity* or in a list opened from a total (see @movements). The title then reads *Edit expense* (*Modifica spesa*) or *Edit earning* (*Modifica entrata*), *Edit transfer* (*Modifica trasferimento*) for a transfer between two accounts, or *Edit movement* (*Modifica movimento*) for investment and loan movements and opening balances.

#table(
  columns: (auto, 1fr),
  stroke: 0.5pt + luma(180),
  inset: 7pt,
  table.header([*Field*], [*What to enter*]),
  [Amount (€) (*Importo (€)*)],
  [Required. A number above zero without a minus sign; for a refund use the *Refund* choice (see below). Accepted forms are `12.50`, `12,50`, `1250` and thousands separators in groups of three, such as `1.250,50`. Anything else shows "Enter an amount, for example 12.50" and disables *Save*. In *Edit movement* the amount is signed, and a minus sign means money out.],
  [Description (*Descrizione*)],
  [Optional, one line. Where no other text is available, an entry without one is listed as "(no description)".],
  [Category (*Categoria*)],
  [Required for expenses and earnings. Tap the field to choose from a list sorted by name with *Other* (*Altro*) last. The field *Search categories* (*Cerca categorie*) above the list shows only the categories that match what you type, with the same rules as the search in *Activity*. A new expense starts on *Other* and a new earning on *Other income* (*Altre entrate*). Movements have no category.],
  [Account (*Conto*)],
  [*Bank* (*Banca*), *Cash* (*Contanti*) or one of your accounts, shown under its name, with *Bank* as the default. *Postal* (*Posta*) appears only if you have a postal account.],
  [Payment method (*Metodo di pagamento*)],
  [Shown only for an expense on *Bank*: *Direct* (*Diretto*, the default), *Credit card* or *Corporate card*. Every other entry is stored as *Direct*.],
  [Date (*Data*)],
  [Today by default. The calendar opens on tap: *OK* keeps the chosen date, *Cancel* the previous one.],
)

*Paid from.* When *Pots* is on, an expense row shows *Paid from* (*Pagato da*) after the payment method, if a pot holds money in the chosen account and currency. The choice lists *No pot* (*Nessun salvadanaio*) and each pot with what it holds there. A refund never uses a pot (see @pots).

*Save* returns you to where you opened the entry (only the tour goes to *Home*), and the back arrow leaves the form without saving.

*Currency.* An account that holds several currencies shows the chips *Currency* (*Valuta*) under its chips. The amount label shows the symbol of the currency, for example *Amount (\$)* (*Importo (\$)*). In another currency, the row *In €* shows the value in the main currency, with the rate and its day. A tap types the value, and *Use the rate* gives the rate back (see @rates).

*Expense or refund.* For an expense, a switch above the amount offers *Expense* (*Spesa*) and *Refund* (*Rimborso*). *Refund*#idx("Refund") saves the amount as a negative expense with the same category, account and payment method, so it lowers the spending of its month and category, and the field is labelled *Refund (€)* (*Rimborso (€)*). Imported refunds (see @import) open with *Refund* selected. Earnings and movements have no switch.

*Currencies in a transfer.* A transfer between two currencies has the amount sent and the amount received, each in its own currency (see @rates).

*Deleting.* An existing entry has a *Delete*#idx("Delete") button at the bottom, which asks "Delete entry?" with the note "This entry will be permanently deleted."

*Duplicate.* On the form of a stored expense, refund or earning, the button *Duplicate* (*Duplica*)#idx("Duplicate") sits under *Save* and above *Delete*. With the *Currency* chips on the form, scroll down to reach it. It opens a new form, titled *Add expense* (*Aggiungi spesa*) or *Add earning* (*Aggiungi entrata*), with the same amount, type, category, account, payment method and description as the original, and with today's date. Nothing is stored until *Save*, and the original does not change. Changes typed in the original form and not saved are not copied. If the account of the original is closed, the copy starts on *Bank account*. Transfers, trades and opening balances have no *Duplicate* button.

*Imported entries.* An entry from an import shows the note "Imported expense. The next import replaces it." You can edit it, but the change is lost at the next import. An entry from a Cashew import shows the note "Imported from Cashew. The next Cashew import replaces it."

The account movement of an investment trade cannot be edited or deleted here: change the trade itself (see @investments).

*Transfer form.*#idx("Transfer", "between accounts") *Transfer* on *Home* opens a form for money that moves from one of your accounts to another. It is titled *Add transfer* (*Aggiungi trasferimento*), or *Edit transfer* (*Modifica trasferimento*) for an existing one. It has a large amount field, a *Description*, the section *From* (*Da*) with account chips, the section *To* (*A*) with account chips, the *Date* and *Save*. An existing transfer also has *Delete* (*Elimina*). The chips use short names: the open accounts, plus the two accounts of the transfer you are editing if one of them is closed. A new transfer starts from *Bank* to *Cash*. Choosing in one section the account that the other section holds swaps the two, so they are never the same. *Save* stays disabled until the amount is valid and, for an existing transfer, its data has loaded.

A transfer#idx("Transfer") is stored as two rows, one on each account: money leaves one and enters the other. Both rows change and are deleted together, and neither counts as spending or earning. *Delete* asks "Delete entry?" and says "The transfer is removed from both accounts."

#shot("transfer_form.png", [The transfer form, with *From* and *To* chosen.])

// ---------------------------------------------------------------- 8. Investments
= Investments <investments>

#grid(
  columns: (1fr, 1fr),
  gutter: 1cm,
  [#figure(
    image("screenshots/investments.png", width: 95%),
    caption: [The *Investments* tab: the summary, the holdings, the closed positions and the trades.],
  ) <fig-investments>],
  [#figure(
    image("screenshots/trade_new.png", width: 95%),
    caption: [The *Add trade* form for a stock.],
  ) <fig-trade-new>],
)

The *Investments* tab (*Investimenti*)#idx("Investments") tracks stocks and ETFs bought and sold in the app or imported from the *Titoli* sheet of a workbook, and also crypto coins (see @crypto). Prices are typed by hand or, with *Market prices* on, fetched from the internet (see @market). Two chips in the title row, *Stocks*#idx("Stocks") (*Azioni*) and *Crypto*#idx("Crypto") (*Cripto*), choose the sub-tab. They stay on top while the content scrolls, and your choice is kept while a stock page, a coin page, the cash page or a form is open.

The *Stocks* sub-tab starts with a summary. Its large figure is the value of the open holdings, each at its market value, or at its cost when it has no price. Its label is *Market value*#idx("Market value") (*Valore di mercato*) when every holding has a price, *Value (missing prices at cost)* (*Valore (prezzi mancanti al costo)*) when some do not, and *Invested* (*Investito*) when you have entered no price at all. It matches the *Investments* row on *Home*. Under it are three captions with values:

- *Invested*: the cost of the open holdings, left out when the large figure already shows it.
- *Unrealized*#idx("Unrealized gain") (*Non realizzato*): the gain or loss of the open holdings with its percent, shown only when the prices are known.
- *Realized*#idx("Realized gain") (*Realizzato*): the gains from sales, shown only when it is not zero. These gains also count as *Investment income* in *Summary* and *Trends*, in the month of the sale.

Gains are green and losses red, with the sign kept; zero stays in the normal colour.

The rest of the sub-tab is a set of sections:

- *Holdings* (*Posizioni aperte*)#idx("Holdings") has a row for each open ticker with the number of shares and, when known, the gain as an amount and in percent, for example `3 shares · +€35.00 · +35.0%`. The amount on the right is the market value, or the cost without a price. Gains are green and losses red, with the sign kept. Tap one to open its stock page.
- *Closed positions* (*Posizioni chiuse*)#idx("Closed positions") lists tickers you have sold completely, with their *Realized gain* (*Utile realizzato*) and its percent of the average cost of the shares sold, for example `+30.0%`. Tap one to open its stock page.
- *Trades* (*Operazioni*)#idx("Trade") lists every purchase and sale, newest first, labelled *Buy* (*Acquisto*), *Sell* (*Vendita*) or, for a purchase received as a gift, *Gift* (*Regalo*), with the ticker, date and number of shares. Tap one to open it. With no trades, the sub-tab says "No trades yet. Add a purchase or a sale."
- *Other investments* comes last (see below).

*Stock page.*#idx("Stock page") One ticker's page shows its *Value* (*Valore*), at its cost without a price, then, in one line, the shares, the average cost#idx("Average cost") and the gain in percent, then the *Price per share (€)*#idx("Price", "per share") (*Prezzo per azione (€)*). With a price, the *Unrealized gain*#idx("Unrealized gain") (*Utile non realizzato*) row follows: the signed amount, with its percent under the label. It counts only the shares you still hold; past sales stay in *Realized gain*. For a stock you sold, its *Realized gain*#idx("Realized gain") with its percent comes next, then the row *Open on Yahoo Finance* (see @market), the last row before the trades. With no typed or market price, the price row shows the average purchase price as its value: the cost of the shares you hold divided by the shares held, rounded to the cent. Under the label, the note *Average purchase price* (*Prezzo medio di acquisto*) says what the figure is. A typed or market price replaces it. Below are its trades, newest first and grouped by day, each with quantity and price per share; tap one to open its form. Save or Back returns to the stock page, and Back again to *Investments*. The row *Open on Yahoo Finance* (*Apri su Yahoo Finance*)#idx("Open on Yahoo Finance"), the last row before the trades (below *Realized gain* when there is one), opens the quote page of the stock in the browser: the *Market symbol* (*Simbolo di mercato*) if one is set, else the ticker. A coin page has the same row. The row is there also when *Market prices* is off. If Yahoo does not know the ticker, its own search page opens, and a market symbol fixes it for good; that needs *Market prices* to be on. The app sends nothing: the browser opens the address, which contains the symbol.

To enter a price, tap *Price per share (€)*#idx("Price")#idx("Price", "typing") and fill in the dialog "Price of [ticker]". The price is saved with the date of the day you save it. Use `.` or `,` for the decimals, up to 8 digits; a single `.` or `,` is always the decimal separator. The price is rounded to the cent, and zero is refused with "Enter a price above zero".

*Add trade* (*Aggiungi operazione*)#idx("Trade") at the bottom opens a stock trade on the *Stocks* sub-tab and a crypto trade on the *Crypto* sub-tab (see @crypto). In a new trade, the chips *Stock* (*Azioni*) and *Crypto* (*Cripto*) at the top choose the asset, starting on the sub-tab's asset, or on *Stock* from *Home*. The stock form has these fields:

- *Buy* (*Acquisto*) or *Sell* (*Vendita*).
- *Received as a gift* (*Ricevute in regalo*)#idx("Gift"): a switch, off by default and shown only for a purchase, saying "Not booked to any account. Enter the price on the day you received them." When on, *Account* is hidden.
- *Ticker* and *Quantity* (*Quantità*) of shares.
- *Price per share (€)*, with a read-only *Total* (*Totale*) below it: quantity times price, rounded half up to the cent, which is the amount booked. Decimals use `.` or `,`, up to 8 digits. Editing a trade without changing quantity or price keeps the stored total.
- *Date* (*Data*) and an optional *Note* (*Nota*).
- *Account* (*Conto*): *Bank account*, *Cash* or one of your accounts, with the note "The amount is also booked on this account" (*L'importo viene registrato anche su questo conto*).

*Save* stores the trade and books a movement on the chosen account: a purchase lowers its balance and a sale raises it, and a gift books nothing. The movement is a transfer, so it is not in *Spent* or *Earned*, and appears in *Activity* under *Transfers*.

*Gains.*#idx("Average cost", "method") Holdings use the average-cost method: each sale removes the average cost of the shares sold, and its realized gain is the proceeds minus that cost. If you sell more shares than you hold, the sale counts for the shares you hold, and its full proceeds count as realized. A gift counts as a purchase at its total, the quantity times the price you typed for the day you received it, and that total is its cost in the average cost and the gains.

*Editing a trade.*#idx("Trade", "editing") *Save* updates the trade and its account movement together, and *Delete* removes both after the confirmation "The trade and its account movement will be deleted." The *Received as a gift* switch can change here: turning it off shows *Account* and books the purchase there, and turning it on removes the movement.

*Imported trades.*#idx("Trade", "imported from Excel") A trade imported from *Titoli* is linked to its account row when the year sheet has one (see @import), and then behaves like one you entered: changing its amount, date or account moves the bank balance, and deleting it removes the account row too. A trade without an account row shows "Imported from Excel: no account movement". It is read-only and can only be deleted ("This trade will be permanently deleted."), and no movement is booked for it because its cash flows are already in the year sheets. An imported trade cannot become a gift.

*Other investments* (*Altri investimenti*)#idx("Other investments"), below the trades, lists the workbook investments that are not stock trades: transfer rows whose description holds an investment word and that are not a trade's account movement. There are three kinds, each shown only when it has rows:

- *Pension fund* (*Fondo pensione*)#idx("Pension fund"): the word `fondo pensione`.
- *Crypto* (*Cripto*): the word `kraken`.
- *Other securities* (*Altri titoli*): the words `PAC`, `titoli`, `azioni`, `ETF` and `compravendita`.

The importer books a row as an investment with the same words, so the section and the import agree. The *Crypto* kind is hidden once the crypto section has data, because those rows are the same money as the deposits (see @crypto).

Each kind shows *Paid in* (*Versato*), the money that left the accounts, and *Taken out* (*Ritirato*), the money that came back. Its large figure is the net, and a negative net means more came back than went in. Tap a kind to list its movements with the net total, and a movement to open its *Edit movement* form (see @edit). It stays a transfer.

#figure(
  image("screenshots/investments_other.png", width: 50%),
  caption: [The *Other investments* section, with its three kinds.],
) <fig-investments-other>

== Market prices <market>

The *Market prices*#idx("Market prices") switch in *Settings*, *Investments* (see @settings) is off by default. Its note says "Prices come from Yahoo Finance when you open Investments or tap Refresh prices. Only the ticker symbols are sent."#idx("Yahoo Finance") When it is on:

- The *Investments* tab fetches the prices of your open holdings each time you enter the tab, and when you tap *Refresh prices*#idx("Refresh prices") (*Aggiorna prezzi*), the refresh icon beside the title. Nothing is fetched in the background.
- A status line under the title shows *Updating prices…* (*Aggiornamento prezzi…*), then *Prices updated* (*Prezzi aggiornati*). When some tickers got no price, a grey card#idx("Missing price") under the title reads *No price for:* (*Nessun prezzo per:*) with those tickers, then *Tap here to choose the right symbol.* (*Tocca qui per scegliere il simbolo giusto.*), with a chevron on the right. The card stays when you open a stock or coin page and come back. Tap it to open *Prices not found*#idx("Prices not found") (*Prezzi non trovati*), which lists the tickers. Tap a ticker to open the dialog *Choose the Yahoo Finance symbol for [ticker]* (*Scegli il simbolo Yahoo Finance per [ticker]*). Its field starts with the ticker. Type a ticker, a name or an ISIN, then tap *Search* (*Cerca*). Each result shows its symbol, name and exchange. Tap the result you want: it is saved as the *Market symbol* (*Simbolo di mercato*) of the holding, and the prices are fetched again. Nothing is chosen for you.
- Each price found is saved like a typed one, dated today, and the latest price counts. A typed price still works, and the next fetch replaces it.
- Prices are in the main currency. A price quoted in another currency is converted with Yahoo's exchange rates. London prices, quoted in pence, are divided by 100 first.
- Each stock page and coin page has the row *Market symbol*#idx("Market symbol") (*Simbolo di mercato*). Its default is the ticker for a stock and `COIN-EUR` for a coin. Tap the row to type another symbol; an empty field uses the default. The dialog *Market symbol of [ticker]* says "Default: [symbol]. Leave empty to use it." The symbols are stored in the app settings, not in the backup. The *Market symbol* dialog has the button *Search Yahoo Finance* (*Cerca su Yahoo Finance*)#idx("Yahoo Finance", "search"), with the same search. After you save a symbol there, the page fetches its price at once and shows *No price found for this symbol* (*Nessun prezzo trovato per questo simbolo*) when Yahoo has none.
- The search text you type is sent to Yahoo Finance, like the ticker symbols.

#grid(
  columns: (1fr, 1fr),
  gutter: 1cm,
  [#figure(
    image("screenshots/investments_prices.png", width: 95%),
    caption: [The *Stocks* sub-tab with *Market prices* on: the grey card for a ticker with no price, and the market value.],
  ) <fig-investments-prices>],
  [#figure(
    image("screenshots/stock_market_symbol.png", width: 95%),
    caption: [A stock page with the *Market symbol* row.],
  ) <fig-stock-market-symbol>],
)

== Crypto <crypto>

The *Crypto* sub-tab (*Cripto*)#idx("Crypto") keeps the coins you buy and sell and the cash you hold on the crypto exchange, apart from the stocks. Its figures are not in the *Stocks* summary or on *Home*, and its gains are not in *Earned* or *Trends*.

- *Summary.* The large figure is the *Total value* (*Valore totale*): the coins, each at its price or at its cost when it has none, plus the cash on the exchange. With a missing price the label becomes *Total value (missing prices at cost)* (*Valore totale (prezzi mancanti al costo)*). Under it are *Invested* (*Investito*), the cost of the coins you still hold, with *Unrealized* and its percent, and *Realized* (*Realizzato*) when not zero. Gains are green and losses red, with the sign kept. The cash is not repeated here, because the *Cash on the exchange*#idx("Cash on the exchange") row shows it.
- *Holdings* (*Posizioni aperte*) has a row for each coin with the number of coins (up to 8 decimals) and, with a price, the gain as an amount and in percent. Gains are green and losses red, with the sign kept. The amount on the right is the value, or the cost without a price. Tap one to open its coin page. The last row, *Cash on the exchange* (*Liquidità sull'exchange*), shows *Deposited* (*Depositato*) and *Withdrawn* (*Prelevato*), and opens the cash page. The cash equals deposits minus withdrawals minus purchases plus sales.
- *Closed positions* (*Posizioni chiuse*) lists coins you have sold out, with their *Realized gain* and its percent, only when there is one. Each row opens its coin page.
- *Trades* (*Operazioni*) lists every crypto purchase and sale, newest first, with its date, number of coins, price per coin and amount. Tap one to open it.

#figure(
  image("screenshots/investments_crypto.png", width: 50%),
  caption: [The *Crypto* sub-tab: the total value, the coins with the cash on the exchange, the closed positions and the trades.],
) <fig-investments-crypto>

*Coin page.*#idx("Coin") It follows the stock page (see @investments): the value, then *Price per coin (€)* (*Prezzo per unità (€)*), which you tap to type the price in the dialog "Price of [coin]". With no typed or market price, its value is the average purchase price, with the note *Average purchase price* (*Prezzo medio di acquisto*) under the label, as on a stock page. With a price it also shows the *Unrealized gain* (*Utile non realizzato*) row. It also shows the realized gain of a coin you sold, the trades by day and an *Add trade* button for this coin. Gains are green and losses red, with the sign kept.

*Crypto trade form.*#idx("Trade", "crypto") A crypto trade asks for *Buy* or *Sell*, *Coin* (*Valuta*), *Quantity* (*Quantità*), *Amount (€)* (*Importo (€)*) and *Date* (*Data*), plus an optional *Note*. The price per coin is calculated from the amount and the quantity, and decimals follow the stock rules. There is no account to choose: the form says "Paid from the cash on the exchange. A sale adds the money back there." If a buy would take the cash on the exchange below zero, a grey note under the amount says so, for example "Cash on the exchange will be -€100.00. Add a deposit first." Saving still works; add the deposit first to keep the cash positive.

*Cash page.*#idx("Deposit or withdrawal") *Cash on the exchange* shows *Deposited*, *Withdrawn*, *Bought* (*Acquistato*), *Sold* (*Venduto*) and the cash itself, then the list *Deposits and withdrawals* (*Depositi e prelievi*), newest first and grouped by day. *Add deposit or withdrawal* (*Aggiungi deposito o prelievo*) opens a form with the switch *Deposit* (*Deposito*) or *Withdrawal* (*Prelievo*), then *Amount (€)*, *Note*, *Date* and *Account*, which says "A deposit leaves this account; a withdrawal comes back to it". Save or Back returns to the cash page.

#figure(
  image("screenshots/crypto_cash.png", width: 45%),
  caption: [The cash page: the totals, the cash on the exchange and the deposits and withdrawals.],
) <fig-crypto-cash>

With other currencies, the cash page has one section for each currency, the main currency first, with its own figures. Its rows are the currency's deposits, withdrawals, purchases and sales. A currency with no rate is listed as *No rate for XXX: not in the total* (*Nessun tasso per XXX: non incluso nel totale*). On the Investments tab, the row *Cash on the exchange* (*Liquidità sull'exchange*) shows its total in the main currency, and under it the cash of each currency, the main currency first, separated by ` · `.

#figure(
  image("screenshots/exchange_cash_currencies.png", width: 45%),
  caption: [The cash page with cash in two currencies: euro and yen.],
) <fig-exchange-cash>

Each deposit or withdrawal#idx("Deposit or withdrawal") books a transfer named *Crypto* on the chosen account: a deposit lowers its balance and a withdrawal raises it. The transfer is listed in *Activity* under *Transfers*, and tapping it opens the deposit or withdrawal form, the only place where it can be changed. Deleting the deposit or withdrawal deletes its movement too.

*Imported crypto.* Rows from the *Kraken* sheet of a workbook are read-only: you can delete them but not change them, and the next import replaces them (see @import).

// ---------------------------------------------------------------- 9. Settings
= Pots <pots>

A pot#idx("Pots") (*Salvadanai*) sets aside part of the money of one or more accounts, under a name, for example an emergency fund in the bank account.#see-also("Salvadanai", "Pots") Pots are off at first. The switch *Pots* (*Salvadanai*) in *Settings*, *App* turns them on, and then the bottom bar has a sixth tab, *Pots*, after *Investments* (see @settings).

The rules are these:

- Setting money aside never changes an account balance, the *Total balance* on *Home*, *Summary* or *Trends*. The money stays in its account.
- Each pot holds a *part* for each account and currency: the money added from that account, less the money taken out, less the money its expenses took from the pot. A part is never below zero.
- The money set aside in an account, in one currency, is the sum of the parts of all pots there. The *free money* is the balance of the account minus that sum, and it is never below zero.
- Setting money aside is refused when it is more than the free money: "This is more than the free money in this account." (*In questo conto non ci sono abbastanza soldi liberi.*) Taking money out is refused when it is more than the pot holds from that account: "This is more than the pot holds from this account." (*Nel salvadanaio non ci sono abbastanza soldi di questo conto.*)
- Expenses are never refused. When an expense takes money that is set aside, the part that the balance no longer covers is shown (see *Money set aside that is no longer covered*).
- A refund never uses a pot.

*The Pots tab.* The title is *Pots*. The total at the top is *Set aside* (*Messi da parte*): all the pots, in the main currency at the newest exchange rate. Below it, one row for each pot, with its amount and where its money is, for example "Bank €300.00 · Cash €50.00". Tap a row to open the pot. The button *New pot* (*Nuovo salvadanaio*) at the bottom asks for a *Name* (*Nome*), up to 30 characters, not empty and different from the name of any other pot, whatever the capitals. After *Save* (*Salva*) the new pot opens. The question mark at the top right shows the tour of the tab: its total and the button *New pot*.

#shot("pots.png", [The *Pots* tab: the total *Set aside* (*Messi da parte*), and one line for each pot with its money by account.])

*A pot.* The title is the name of the pot. The pencil icon at the top right (its name, *Rename or delete*, shows on a long press) opens the dialog with *Name*, *Save*, *Delete pot* (*Elimina salvadanaio*) and *Cancel* (*Annulla*). *Delete pot* asks "Delete *Name*?" (*Eliminare Nome?*) and says "Its money becomes free again in your accounts. Your expenses stay." (*I suoi soldi tornano liberi nei tuoi conti. Le spese restano.*) Deleting removes the moves of the pot; its expenses keep their amounts and no longer show a pot. The total *In this pot* (*In questo salvadanaio*) is shown at the top. When the pot holds money from more than one account or currency, each one has a row. Then comes the activity, newest first, by day (on the same day, expenses stand above moves): "Added from *Bank*" (*Aggiunti da Banca*) and "Taken out to *Bank*" (*Prelevati verso Banca*) for the moves, and the expenses paid from the pot, shown as minus the part they covered ("€500.00 of €800.00" when the pot covered only part of an expense of €800.00). "Nothing here yet." (*Ancora niente qui.*) shows when the pot is empty. A tap on a move opens its form; a tap on an expense opens the expense form. The buttons *Add money* (*Aggiungi soldi*) and *Take out* (*Preleva*) are at the bottom; *Take out* is off when the pot is empty.

#shot("pot.png", [A pot with money from *Bank* and from *Cash*, and its activity.])

*The pot form.* *Add money* and *Take out* open the same form, with *Add* (*Aggiungi*) or *Take out* chosen at the top. It has the amount in large type, the account chips and, when the account has more than one currency, the currency chips, the *Date* and *Save*. For an existing move it has *Delete*. Only open accounts are offered for *Add*. For *Take out* the chips are the accounts where the pot holds money, and the account of the move being edited. Under the amount, the line *Free in Bank: €500.00* (*Liberi in Banca*) shows the free money of the account for *Add*, and *In this pot from Bank: €300.00* (*In questo salvadanaio da Banca*) shows what the pot holds from it for *Take out*. *Save* stays off while the amount breaks a rule, and the error is written under the amount. A move cannot be deleted when part of its money has already left the pot: "Part of this money has already left the pot, so this entry cannot be deleted." (*Una parte di questi soldi è già uscita dal salvadanaio, quindi questa voce non si può eliminare.*)

#shot("pot_add.png", [The *Add money* form, with *Add* chosen. The line *Free in Bank* under the amount shows the free money of the account.])

*Paying an expense from a pot.* On the form of an expense, the row *Paid from* (*Pagato da*) appears after *Account* and *Payment method*, with a chevron. It is shown only when *Pots* is on, the entry is an expense and not a refund, the form is not the one of the first-run tour, and a pot holds money in the chosen account and currency. Tap it to choose *No pot* (*Nessun salvadanaio*) or one of the pots, each with what it holds in that account. The pot covers the amount of the expense up to what it holds there. The rest comes from the free money. When the pot covers less than the expense, the note reads "The pot covers €300.00. The other €500.00 comes from the free money." (*Il salvadanaio copre €300.00. Gli altri €500.00 vengono dai soldi liberi.*) If you change the amount, the account or the currency of a saved expense, the cover is worked out again. *Duplicate* copies the pot too.

#shot("expense_pot.png", [The *Edit expense* form: *Paid from* is *Emergency*, and the note says how much the pot covers.])

*The account page.* On *Home*, a tap on an account opens its page. When *Pots* is on and a pot holds money in that account, the top of the page is a donut chart with the balance in its middle, in place of the balance. Its legend lists the pots, largest first, and then *Free* (*Liberi*). Up to five pots have a row each; with more, the fifth row is *Other pots* (*Altri salvadanai*) and adds up the rest. A tap on a pot row opens the pot; *Other pots* and *Free* have no tap. The chart uses the currency of the account when the account has one currency, and the main currency at the newest exchange rate when it has several, leaving out a currency without a rate. The not-covered line, if any, and the activity of the account follow, as before. The chart scrolls away with the list.

#shot("account_pots.png", [The *Bank* account page: the chart with the balance in its middle, the pots, and *Free* (*Liberi*).])

*Money set aside that is no longer covered.* For each account and currency where the pots hold more than the balance, the pot page and the account page show, in the error colour: "Bank: €100.00 set aside is no longer covered by the balance." (*Banca: €100.00 messi da parte non sono più coperti dal saldo.*) The difference is the set aside minus the balance, and it is never below zero. Adding money to the account, or taking money out of the pot, removes it.

*Closing an account and backups.* Closing an account with money set aside in its pots takes that money out of each pot, with one move for each part, dated today. The confirmation adds the note "The money set aside here is taken out of its pots." (*I soldi messi da parte qui vengono tolti dai salvadanai.*) when *Pots* is on and a part is not zero. Deleting an account, which is possible only without entries, also deletes its pot moves. Pots are in the backup file (the sheets `pots` and `pot_moves`, and the columns `potId` and `potCents` of `expenses`, see @backup). The *Pots* switch is not in the file.

*Switch off.* With *Pots* off, the tab, the chart of the account page, the row *Paid from*, the not-covered line and the notes about pots are hidden. Nothing is deleted, and the pots come back with the switch.

*Amounts.* Each part is in the currency of its account. Pots add money and take money out in whole units for a currency with no decimals, as the transfer form does.

// ---------------------------------------------------------------- 9 Settings
= Settings <settings>

#figure(
  image("screenshots/settings.png", width: 45%),
  caption: [The *Settings* page: the groups *Data*, *Investments* and *App*. The row *Main currency* is the second one of *Data*.],
) <fig-settings>

The gear at the top right of *Home* opens *Settings*#idx("Settings"), a full-screen page with five groups: *Data* (*Dati*), *Investments* (*Investimenti*), *App*, *Help* (*Aiuto*) and *About* (*Informazioni*). *Data* has the rows *Accounts* (see @accounts), *Main currency* (*Valuta principale*, see @rates), *Categories* (see @categories), *Monthly budgets* (see @budgets, shown while *Budgets* is on), *Opening balances* (see @opening), *Import from Excel* (see @import), *Import from Cashew* (see @cashew) and *Export and restore* (see @backup), each opening its own page.

*Investments* (*Investimenti*) has two switches:

- *Investments tab*#idx("Investments tab") (*Scheda Investimenti*), on by default. Off hides the *Investments* tab, the *Add trade* button and the *Investments* row on *Home*, and keeps all your data: a trade can still be opened from *Activity*, and sale profits still count in *Summary*.
- *Market prices*#idx("Market prices") (*Prezzi di mercato*), off by default, with the note "Prices come from Yahoo Finance when you open Investments or tap Refresh prices. Only the ticker symbols are sent." See @market.

*App* has the row *Language* (*Lingua*)#idx("Language"), which chooses the language of the app: *Phone language* (*Lingua del telefono*), *English* or *Italiano*. The screens change at once, and the choice is kept after a restart. It is not in the backup file. *App* has four switches:

- *Budgets*#idx("Budget") (*Budget*), on by default. Off hides every budget figure and the *Monthly budgets* row, and keeps the budgets (see @budgets).
- *Pots*#idx("Pots", "switch") (*Salvadanai*), off by default. Off hides the *Pots* tab, the pot chart of an account, the row *Paid from*, the not-covered line and the notes about pots. It deletes nothing (see @pots).
- *Button vibration*#idx("Button vibration") (*Vibrazione dei pulsanti*), on by default. The phone vibrates briefly, when the finger lifts, on a button, a row that opens something, a tab, a switch, a chart bar or a menu item, also inside a dialog, but not when you scroll or tap empty space. With touch feedback off in the phone, the app does not vibrate either.
- *App lock*#idx("App lock") (*Blocco dell'app*), off by default. It locks the app with the phone's own unlock: fingerprint, face, PIN, pattern or password. The app has no PIN of its own. Without a screen lock on the phone, the message "Set a screen lock on the phone first." appears and the switch stays off. Otherwise the phone's unlock prompt opens, and the switch turns on only after a successful unlock. Turning it off needs no unlock.

With *App lock* on, the app asks for the unlock at start and when you return after more than a minute away, but not sooner, for example after choosing a file for an import or a backup. The lock screen#idx("App lock", "lock screen") (@fig-lock) shows the app name, "Unlock to see your accounts." and the button *Unlock* (*Sblocca*). The prompt opens by itself, and after a cancel you tap *Unlock*. You then return to where you were, and a form you were typing keeps its text. While the switch is on, the app is blank in the recent apps view and screenshots are blocked (Android's secure-window flag). The switch survives restarts, so the app then starts locked.

#figure(
  image("screenshots/lock_screen.png", width: 45%),
  caption: [The lock screen, shown when *App lock* is on.],
) <fig-lock>

*Help*#idx("Help") (*Aiuto*) has three rows. *Show the tour*#idx("Show the tour") (*Mostra la guida*) replays the first-run tour (see @tour). *User manual*#idx("User manual") (*Manuale d'uso*) and *App documentation*#idx("App documentation") (*Documentazione dell'app*), whose supporting line reads "PDF, opens in the browser" (*PDF, si apre nel browser*), open the PDF attached to the release of your installed version. They need an internet connection.

*About*#idx("About") (*Informazioni*) shows the app name and its version, for example *Version 3.2.4*. Below it are *Check for updates* (see @updates), the switch *Check for updates automatically* (*Controlla gli aggiornamenti automaticamente*), off by default, and *Releases* (*Versioni*), which opens the public releases page in the browser, and the line "Your data stays on this phone." (*I tuoi dati restano su questo telefono.*)

// ---------------------------------------------------------------- 9.1 Categories
== Accounts <accounts>

#shot("accounts.png", [The *Accounts* page: the open accounts, the *Closed* section and *Add account*.])

The *Accounts* page (*Conti*)#idx("Accounts page") is the first row of *Data*. Its help text says "Your bank account and cash are always here. Add any others you use, such as savings or a prepaid card." It lists the open accounts, then a *Closed* (*Chiusi*) section when there are closed ones, and the button *Add account* (*Aggiungi conto*) at the bottom.

- *Bank account* and *Cash* keep their names. A tap opens their dialog, where you choose their currencies, as for any open account. The postal account, if you have one, is listed like an account you added.
- *Rename.* Tap the row of an account you added to open *Rename account* (*Rinomina conto*), with its name filled in.
- *Delete or Close.*#idx("Account", "deleting") At the end of its row is *Delete* (*Elimina*) when the account has no entries, and *Close* (*Chiudi*) when it has some. *Delete* asks "Delete *name*?" and says "It has no entries." *Close* with a zero balance asks "Close *name*?". The account then disappears from *Home* and the forms, its entries stay in *Activity*, *Summary* and *Trends*, and you can reopen it here. If a pot still set aside money in the account, closing takes that money out of the pot; the confirmation says so whenever a pot holds money in that account, whether or not *Pots* is on (see @pots). With another balance, *Close* does not close anything: the dialog "*name* is not empty" shows the balance and says to bring it to zero with a transfer from *Home* first. It has one *OK* button.
- *Reopen.*#idx("Account", "reopening") In the *Closed* section, *Reopen* (*Riapri*) brings the account back at once, with no dialog.
- *Names.* A name can have up to 30 characters and cannot be empty. It cannot match, ignoring capitals, the name of another account, full or short, closed ones included. "You already have an account with this name." appears in that case.

*Default accounts.* The bank account#idx("Bank account") and cash always exist and cannot be renamed, closed or deleted. A postal account#idx("Postal account") is created only for people who already had entries in it, or whose workbook has amounts under `Libretto Postale` (see @import).

== Currencies and exchange rates#idx("Currencies", "rules") <rates>

An account can hold several currencies, with one balance for each. The totals, the budgets and the prices are in one *main currency* (*Valuta principale*)#idx("Main currency"), which is euro at first. The exchange rates come from Yahoo Finance#idx("Exchange rate")#idx("Yahoo Finance"): the value of one unit of a currency in the main currency on a day. When the app asks for rates, it sends only currency codes and dates (see @privacy).#idx("Currencies")

- *Offered currencies.* The picker offers 61 currencies. BGN, BAM and GEL are not offered: Yahoo Finance has no usable history for them. The picker lists the chosen currencies first, in the order they were chosen, then the others by name. Each row shows the name, with the code under it; a currency with entries shows *CODE · Has entries* (*CODE · Ha voci*). Search works on the name or the code. The row *Currencies* (*Valute*) of an account keeps the chosen ones, and Save needs at least one currency for an account.
- *Currencies without decimals.* JPY, KRW, VND, ISK, CLP and PYG have no decimals. Their amounts are whole units: the field refuses decimals with "This currency has no decimals: enter a whole amount". They are stored in hundredths, like the others.
- *The rate of an entry.* An entry dated D takes, for each of its two currencies, the last close before D. Its own day is never used. Weekends and holidays have no close, so the last close before them is used. Yahoo's live price of today is never kept as a close: it is the rate of today only, and a later answer replaces the stored rates from its first day on. So an entry of Monday takes Friday's close even when the app was opened on Saturday. The amount in the main currency is computed with the rate, rounded half up to the cent, and stored with the entry.
- *Rate not final yet.*#idx("Not final yet") The closes of a currency are complete up to the day of its last good refresh. An entry dated on or before that day has a final rate. A later entry shows *Rate not final yet* (*Tasso non ancora definitivo*), and the app recalculates it after the next refresh. A final rate never changes.
- *A typed value.* On an entry form, tap the row *In EUR* (*In EUR*)#idx("Currencies", "typed value") to type the value in the main currency; its dialog is *Value in EUR* (*Valore in EUR*). The row then says *Typed by you* (*Inserito da te*), and a refresh never changes it. The button *Use the rate* (*Usa il tasso*), shown only for a typed value, gives the rate value back. The value counts in *Activity*, *Summary* and the budgets. *Home* shows each balance at the newest rate, so a typed value does not change *Home*.
- *When the rates are asked for.* When the app starts, if the last attempt was more than six hours before. When you add a currency to an account. When an entry form, a trade, a transfer, the opening balances or an import needs a rate that is not stored yet. A failed request keeps the stored rates. While the app stays in memory, the automatic request waits six hours after the last attempt; a fresh start of the app asks at once. A form asks on its own when it needs a rate that is missing.
- *Without internet.* A foreign amount without a rate can be saved only with the value typed in the main currency: the row says *No rate: enter the value in EUR* (*Nessun tasso: inserisci il valore in EUR*). The Cashew import and the change of the main currency store nothing while a rate is missing, and name the currency.
- *What is sent.* Only while the app uses another currency (an account or an entry in a currency other than the main one), the app asks Yahoo Finance for the daily closes of each such currency against the dollar, between two dates. Only the currency codes and the dates go out. With one currency, nothing is sent for rates. Changing the main currency asks for rates only when something is stored. Market prices, when on, send their ticker symbols as before (see @market).
- *Balances.* *Home* shows each balance at the newest rate, and the total is the sum in the main currency. The *Balance* chart of *Trends* converts each month-end balance at the rate of that month's end, so it can differ from the total on *Home* when the rates have moved. Without a stored rate, the amounts booked are used. The totals of *Summary* add up the main-currency amount of each entry.
- *Opening balances.* One per account and currency (see @opening). A foreign amount takes the rate of the account's date, or the value typed in the main currency.
- *Transfers.* A transfer between two currencies has two amounts: the amount sent, in the currency of *From*, and the amount received. The received amount follows the rate until you type it. When one side is in the main currency, both rows book its amount. The two rows are linked, as any transfer between accounts (see @edit).
- *Changing the main currency.* In *Settings* (see @fig-settings), *Data*, the row *Main currency* (*Valuta principale*) opens a single-choice picker. If the ledger holds entries, budgets or prices, the dialog *Change to USD?* (*Passare a USD?*) asks first, with *Change* (*Cambia*), *Backup* (*Backup*) and *Cancel* (*Annulla*); its text reads: *Totals, budgets and prices are converted from EUR to USD: each entry with the rate of the day before its date, from Yahoo Finance. Your accounts keep their currencies. Export a backup first.* *Converting…* (*Conversione in corso…*) is shown while it runs. The app reads the history of each currency in use from ten days before the oldest stored row, and converts every entry from its own amount at the rate of its date, the entries in the old main currency too. A value typed by hand on an entry in a currency other than the old and the new main one is converted at the rate of its date and stays typed. A typed value on an entry already in the new main currency is dropped; changing back gives that entry the rate of its date, and only a backup made before the change brings the typed value back. A transfer with one side in the new main currency books that side's amount on both rows. Budgets and prices are converted at the newest rate. If one rate is missing, nothing changes, and the dialog *No exchange rates for USD. Nothing was changed.* (*Nessun tasso di cambio per USD. Non è cambiato nulla.*) lists the codes. Accounts keep their currencies.
- *Trades.* A stock trade takes the currency of its account, and a coin trade one of the currencies its exchange holds cash in. The price label shows the symbol of that currency. The cost of a trade is in the main currency, at the rate of the day before it (see @investments). The cash of the exchange is kept in each currency.
- *Workbook and Cashew.* The Excel workbook is in euro, and its rows are converted with the rates of their days when the main currency is another one (see @import). A Cashew row keeps its own currency (see @cashew).


== Categories <categories>

#figure(
  image("screenshots/categories.png", width: 45%),
  caption: [The *Categories* page, with the *Expenses* and *Earnings* chips.],
) <fig-categories>

The *Categories* page#idx("Categories page") has the chips *Expenses* (*Spese*) and *Earnings* (*Entrate*), and the list of the chosen chip is sorted by name, with *Other* (or *Other income*) always last.

- *Add.* Tap *Add category* (*Aggiungi categoria*), type a name and tap *Save*. It joins the chip you are viewing.
- *Rename.* Tap a category's row to open *Rename category* (*Rinomina categoria*). A default category keeps its key, so the import rules still reach it.
- *Delete.*#idx("Delete") Tap the bin icon beside a category, labelled *Delete* plus its name (*Elimina* plus the name). *Other* and *Other income*#idx("Other category")#idx("Other income") have no bin icon. The dialog *Delete category?* (*Eliminare la categoria?*) says "Its entries move to Other, and its rules are deleted." After you confirm, the entries move to *Other*, or *Other income* for earnings, and the import rules that pointed to the category are removed.

*Names.* A name cannot be empty ("The name must not be empty.") or match, ignoring case, a name you gave to another category ("You already have a category with this name."). Built-in names are not compared.

*Default categories.*#idx("Default categories") On the first run the app creates 24 expense categories and 6 earning categories, each with a key shown in the app's language. The keys are the targets of a rules file (see @rules).

- Expense keys: `HOME`, `MORTGAGE`, `CAR`, `CAR_PURCHASE`, `FUEL_TOLLS`, `PUBLIC_TRANSPORT`, `BICYCLE`, `HEALTH`, `SPORT`, `CLOTHING`, `PERSONAL_CARE`, `ELECTRONICS`, `SUBSCRIPTIONS`, `BOOKS_STUDY`, `EXTRA`, `PETS`, `GROCERIES`, `DINING`, `NIGHTS_OUT`, `GIFTS`, `TRAVEL`, `DOCUMENTS`, `BANK_FEES`, `OTHER`.
- Earning keys: `SALARY`, `SIDE_INCOME`, `INVESTMENT_INCOME`, `GRANTS`, `GIFTS_RECEIVED`, `OTHER_INCOME`.

The defaults are created only when the list is empty. An installation updated to version 1.1.1 or later gets *Mortgage* once, unless a category named *Mortgage* or *Mutuo* exists. A deleted default stays deleted, unless a later import's rules file names its key and the import creates it again.

#shot("budgets.png", [The *Monthly budgets* page: the expense categories, each with its budget or *No budget*.])

== Monthly budgets <budgets>

The *Monthly budgets* page (*Budget mensili*)#idx("Monthly budgets") sets a monthly limit for each expense category. Its help text says "Set a monthly limit for each expense category. The Summary tab shows how much of it is used." It lists every expense category, each with *No budget* (*Nessun budget*) or its amount on the right. Earning categories have no budget.

Tap a row to open the dialog *Budget for [category]* (*Budget di [categoria]*), with the field *Monthly budget (€)* (*Budget mensile (€)*), where € is the symbol of the main currency. *Save* sets it, *Cancel* leaves it. When a category has a budget, the dialog also has *Remove budget* (*Rimuovi budget*) in red, which removes it.

A budget is stored with its category in the database and is kept when the *Budgets* switch is off. It is part of every export (see @backup). The budgets are compared with the spending of each month in *Summary* (see @summary), where refunds lower the spending. In *Year* mode, *Summary* shows the yearly budget of each category, which is the monthly budget times 12. Tapping a budget on *Summary* opens the expenses of that category; there the row *Monthly budget* (*Budget mensile*) opens the same dialog to change, add or remove the budget.

// ---------------------------------------------------------------- 9.2 Opening balances
== Opening balances <opening>

#figure(
  image("screenshots/opening_balances.png", width: 45%),
  caption: [The *Opening balances* page (*Saldi iniziali*): one amount and one date for each account.],
) <fig-opening>

An opening balance#idx("Opening balance") is the money an account held before your first entry. The page has an amount for each currency of each account, and a date for each account: the bank account, cash and each account you added. Type a leading minus sign for a negative balance. An empty amount counts as zero. A new account starts at zero, and its starting amount is typed here. A foreign amount takes the rate of the account's date, or the value you type in the main currency, and Save waits while a rate is missing (see @rates).

*Save* stores the values of the accounts shown. Each account and currency keeps one opening balance: a new value replaces the old one, and zero removes it. An import replaces the manual balance of each account the workbook provides, as its preview says (see @import).

// ---------------------------------------------------------------- 9.3 Import
== Importing from Excel <import>

#figure(
  image("screenshots/import.png", width: 45%),
  caption: [The *Import from Excel* page: the file choice, the *Analyze* button and the *Import* button.],
) <fig-import>

An import#idx("Import") brings the full ledger of an Excel workbook#idx("Excel workbook") into the app: expenses and refunds, earnings, transfers (including investments and loans), opening balances and investment trades. The workbook is in euro. With another main currency its amounts are converted with the rate of their days (see @rates). Open *Settings*, then *Import from Excel*#idx("Import from Excel") (*Importa da Excel*):

+ Tap *Choose Excel file* (*Scegli file Excel*) and select the `.xlsx` workbook. This step is required.
+ Optionally, tap *Choose rules file (optional)* (*Scegli file regole (facoltativo)*) and select a rules file (see @rules), or the saved rules of the last import are used.
+ Tap *Analyze*#idx("Analyze") (*Analizza*) to build a preview without saving anything. Choosing another file clears it.
+ Read the preview and tap *Import* (*Importa*). A dialog asks "Rows imported before will be replaced. Rows you added by hand stay." Confirm with *Import* or cancel with *Cancel* (*Annulla*).
+ A successful import ends with "N expenses imported".

*Example workbook.*#idx("Example files") Every release has the file `workbook-example.xlsx` under *Assets*, next to `rules-example.csv`. It is a small synthetic workbook in this format, with the year sheets 2025 and 2026, a *Titoli* sheet of ETF trades, a *Kraken* sheet of made-up coins and a few typical rows such as a salary, card payments, a refund and a cash withdrawal. To try the app, copy both files to the phone and import the workbook with the rules file. Importing your own workbook later replaces these rows (see @reimport).

*The preview*#idx("Import", "preview") lists the rows to import and their counts: expenses (with the refunds among them, for example "Expenses: 40 (of which refunds: 2)"), earnings, transfers with investments and loans, and investment trades with their purchases and sales. It also reports the following, and the lines marked *(if any)* appear only when there is something to report:

- *Trades linked to account rows*: the trades that will get a linked account row (see *Investment trades* below).
- *Investment rows skipped (if any)*, with the cell references of the rows that could not be read as trades.
- *Crypto (Kraken sheet)*: the crypto trades and the deposits or withdrawals, the number of crypto rows that took the date of the row above, and the *Kraken rows skipped (if any)* with their cell references.
- *Opening balance adjustments*: the opening-balance rows created, and a line for each store whose manual opening balance the workbook will replace.
- *Skipped rows (if any)*#idx("Skipped rows"), with a count for each reason.
- *Dates corrected (if any)*#idx("Dates", "corrected"): how many dates the importer changed and their cell references, such as `2024!A12` (sheet name and cell). See *Dates* below.
- *N rows have no matching rule and go to Other or Other income*, and *the rules in use*: how many, and whether they come from the chosen rules file or from the last import.

*What the importer expects of the workbook.*

- *Year sheets*#idx("Year sheet") have a name of exactly four digits, for example `2024`, and are read from the oldest year to the newest. The sheet *Titoli*#idx("Titoli sheet") holds the investment trades and the sheet *Kraken*#idx("Kraken sheet") the crypto movements. All other sheets are ignored.
- *Columns* are found by their header text in row 1, ignoring case and surrounding spaces: `Conto Corrente` (bank account), `Contanti` (cash), `Libretto Postale` (postal account) and `Conto Investimento` (bank account). An amount's description is the cell to its right. Amounts under `Libretto Postale` create the postal account, if you do not have one yet.
- *Rows* start at row 2, with the date in column A. A row with text there instead of a date, such as a totals row, is ignored.
- *Amounts* are numbers: negative means money out and positive money in. A zero cell is skipped, and a text cell is counted as "Not a number".
- *Opening balances.*#idx("Opening balance", "from the workbook") A row whose description is exactly `saldo iniziale` sets that store's balance at the start of the sheet's year: the importer adds an opening-balance row dated 1 January for the difference from the running balance.
- *Sheet Kraken* (optional) has the headers `Data`, `Movimento`, `Importo` and `Corrispettivo` in its first row and ignores other columns. Rows are read until the first empty `Movimento`. `Deposito` or `Prelievo` marks a deposit or a withdrawal, whose signed `Importo` is positive for money into the exchange. Any other `Movimento` is a coin name: a negative `Importo` is a purchase, a positive one a sale, and `Corrispettivo` is the number of coins, negative for a sale. A row without a date takes the date of the row above. Every import replaces the crypto rows, like the others.

*How each row is classified.* The rules apply in this order:

+ *Cell linked to a Titoli row.* An amount cell of a year sheet whose formula is `-Titoli!E<n>` (a purchase) or `Titoli!D<n>` (a sale) becomes a balance-only movement, and the imported trade of row `<n>` is linked to it. Its description plays no part.
+ *Transfers, investments and loans.* A description with a transfer word (`trasferimento`, `prelievo`, `versamento`, `spostamento`, `giroconto`, `chiusura conto`), an investment word (`PAC`, `ETF`, `titoli`, `azioni`, `fondo pensione`, `compravendita`, or the name of a crypto exchange) or a loan word (`prestito`, `prestiti`) becomes a transfer: a balance-only movement that is neither spending nor earning. A description that also contains `commission` or `bollo` is a bank fee and goes on to the next steps.
+ *Negative amounts.* The first matching expense or transfer rule is used. Without a match the row becomes an expense in *Other* and counts as unmatched.
+ *Positive amounts with a refund word* (`rimbors…`, `reso`, `storno`). The row is a refund, an expense with a negative amount, and takes the first matching expense or transfer rule. Without a match it goes to *Other* and counts as unmatched.
+ *Other positive amounts.* The first matching earning or transfer rule is used. Otherwise the first matching expense rule is used, and the row becomes a refund. Without a match the row becomes an earning in *Other income* and counts as unmatched.

Keywords match whole words, ignoring case. A rule matches when its pattern occurs in the description (see @rules).

*Cards.*#idx("Payment method") Only amounts in a bank-account column are checked. A description with the word `amex` is stored with the payment method *Corporate credit card*, and this check comes first. One with `carta di credito`, or a close misspelling, is stored as *Credit card* with the phrase removed from the description. A cash or postal row with that phrase keeps its description and is stored as *Direct*.

*Dates.*#idx("Dates") A date in a different year from its sheet keeps its day and month and takes the sheet's year. An empty or invalid date cell takes the date of the row above, or 1 January of the sheet's year for the first row. Both are listed as corrected dates.

Repeated spaces in descriptions become one, and surrounding spaces are removed.

*Investment trades (sheet Titoli).* The sheet has a purchases block with the headers `Data`, `Ticker`, `Investito` and `Quantità`, and below it a sales block with `Data`, `Ticker`, `Importo` and `Quantità`. Each row with a date and a ticker becomes a trade, and a row whose amount or quantity cannot be read is skipped and listed by cell reference. A trade is linked to the bank row whose formula points to its row (see the classification above). That row is the trade's account movement, so the amount is not counted twice, and the two move together. A trade with no such row stays unlinked and read-only. Prices are not imported: enter them in *Investments*.

// ---------------------------------------------------------------- 9.3b Backup
== Export and restore <backup>

A backup made with version 3.2.0 has database version 9, and an older version refuses it with the same message. A backup made with version 2.5.0 has database version 8. An older version refuses it with "This file is from a newer version. Update the app and try again. Nothing was changed." (*File di una versione più recente. Aggiorna l'app e riprova. Non è stato cambiato nulla.*). Export a backup before you change the main currency.

#figure(
  image("screenshots/backup.png", width: 45%),
  caption: [The *Export and restore* page: the *Export* button, *Restore from a file* and the *Automatic backup* section.],
) <fig-backup>

The *Export and restore* page (*Esporta e ripristina*)#idx("Export and restore") has two actions and one section. *Export* (*Esporta*) saves all the data of the app in one zip file. *Restore from a file* (*Ripristina da un file*) replaces all the data with such a file, for example on a new phone. *Automatic backup* (*Backup automatico*) does the saving by itself.

*Export.*#idx("Backup")#idx("Backup", "export") Tap *Export* and save in the phone's dialog, which suggests `accounting-backup-<date>.zip`. The message "Saved: N rows, M trades, K deposits or withdrawals." shows the counts. The file holds the whole financial history of the app: ledger rows, accounts, categories with their monthly budgets, rules, trades, prices and crypto deposits and withdrawals, and the pots with the money set aside in them.

*File format.*#idx("Backup", "file format") The zip archive contains two files. `accounting-backup.xlsx` is a standard workbook, readable in Excel or LibreOffice. Its sheet `Backup` gives the format name `accounting-backup`, the backup version (1), the database and app versions that wrote the file, and the creation time. One sheet per database table follows (`accounts`, `categories`, `expenses`, `rules`, `trades`, `prices`, `crypto_transfers`, `pots`, `pot_moves`) with column names in row 1. The column `peerId` of `expenses` links the two rows of a transfer between accounts. The columns `potId` and `potCents` of `expenses` link an expense to the pot that paid it, and the amount that pot covered. The `categories` sheet has the column `budgetCents`, the monthly budget in cents, empty for a category without one. Ids are kept, amounts are in cents, dates are `yyyy-MM-dd` text and kinds are written by name. `rules.csv` holds your rules in the `pattern;category` form that *Import from Excel* reads (see @rules).

*Restore.*#idx("Backup", "restore") Tap *Restore from a file*#idx("Restore from a file") and select the zip, or an `.xlsx` backup of an older version. The app first checks the format, versions, required columns and values, unique ids and links between rows. If the file is valid, the dialog "Replace all your data?" shows the backup date, the app version and the counts of rows, trades, deposits or withdrawals, and categories. Tap *Restore* (*Ripristina*) to replace everything, or cancel. The restore is one database transaction: if anything fails, "The backup could not be restored. Nothing was changed." appears and the data stays as it was. Success shows "Restored: N rows."

A damaged file, or one that is not a backup of this app, such as a workbook meant for *Import from Excel*, is refused with "This file is not a backup of this app, or it is damaged. Nothing was changed." A file from a newer version is refused with "This file is from a newer version. Update the app and try again. Nothing was changed." An older version of the app refuses a backup made by this version in the same way. A backup from an older version brings back the postal account only if it had entries, and its categories have no budgets. A backup made with this version cannot be restored by an older version of the app, which refuses it as described above. A backup made with version 3.2.0 holds the pots, which is why older versions refuse it; a backup from an older version restores as before, with no pots.

*Not included.*#idx("Backup", "settings not included") The app's settings, which live in the phone's preferences: the *Investments tab*, *Budgets*, *Pots* and *Market prices* switches, *Button vibration*, *App lock* and *Check for updates automatically*, the chart style, the *Language* choice, the first-run tour, the file and schedule of *Automatic backup*, and the market symbols (see @market). The move from the previous app (version 3.0.0) takes over the settings, but not the automatic backup file.

*Automatic backup.*#idx("Backup", "automatic") The choices are *Off* (*Disattivato*, the default), *Every day* (*Ogni giorno*), *Every week* (*Ogni settimana*) and *Every month* (*Ogni mese*). Choosing a frequency while the section is Off opens Android's file picker once, with the name `accounting-backup.zip`, to pick a folder on the phone, in Google Drive (listed only if the Drive app is installed and signed in) or in another storage app. Cancelling leaves it Off. The first backup is written at once, then Android runs it in the background at the chosen frequency when the battery is not low, so the time varies. Each backup replaces the previous one in that file. Another frequency keeps the file, and *Off* stops the backup and forgets the file.

*A file that already holds a backup.*#idx("Backup", "replace a file") If the file picked the first time, or with *Change file*, already holds a backup with entries, the app asks "Replace the backup in this file?" (*Sostituire il backup in questo file?*) before the first run. The dialog shows the date of that backup and the counts of rows, trades, and deposits or withdrawals. *Replace* (*Sostituisci*) goes on. *Choose another file* (*Scegli un altro file*) opens the file picker again. Closing the dialog changes nothing: the earlier setting stays. A backup made by a newer version of the app is asked about too, without date and counts. To keep the old backup, bring it into the app with *Restore from a file* first. While the app is empty, the dialog adds that the file stays as it is: the first backup after you have added something replaces it.

*Nothing to back up.* While the app holds no entries of yours (entries, trades, crypto deposits or withdrawals, own accounts or prices; the default categories and the practice rows of the tour do not count) and the file holds a backup with some, no run writes the file. This includes *Back up now*. The page shows the date and "there is nothing to back up yet, so the backup in the file was kept." (*non c'è ancora niente da salvare, quindi il backup nel file è stato conservato.*)

*How the file is written.* The app writes over the old content without emptying the file first, where the storage app allows it, then reads the file back. A backup counts as done only if it reads back the same.

The page shows *File:* with the file name, *Change file* (*Cambia file*), and *Last backup:* with the date and time, or *No backup yet.* (*Ancora nessun backup.*). If a backup fails, for example because the file was deleted, the page says in red "The last automatic backup failed on" and the date; choose the file again with *Change file*. The schedule survives a phone restart (see @privacy).

#figure(
  image("screenshots/backup_auto.png", width: 45%),
  caption: [The *Automatic backup* section with *Every week* chosen and a file: *Back up now* is above *Change file*, and *Save to Google Drive* is above the choices.],
) <fig-backup-auto>

*Save to Google Drive.*#idx("Google Drive")#see-also("Drive", "Google Drive")#see-also("Cloud", "Google Drive") The row *Save to Google Drive* (*Salva su Google Drive*), under the introduction of *Automatic backup*, opens a guide: install the *Google Drive* app and sign in; choose how often to back up, or tap *Change file* (*Cambia file*) if a file is chosen; in the file picker, open the menu at the top left and choose *Drive*; choose a folder and save. A note says that only this backup goes to Drive, that each backup replaces the last, and that the file is not encrypted. *Close* (*Chiudi*) closes the guide. The app has no access to the Google account and makes no network call for this: the file picker writes the file, the *Google Drive* app does the upload, and when the upload happens is up to that app.

*Back up now.*#idx("Backup", "back up now") The button *Back up now* (*Esegui backup ora*) is shown when a file is chosen, above *Change file*. It starts one backup at once and is disabled while it runs. A success shows "Backup saved." (*Backup salvato.*) and refreshes *Last backup:*. A failure shows only the red line, with no success message. A new run clears the old message and error. The button does not change the schedule of the automatic backup.

*Privacy.* The export and every automatic backup are not encrypted and hold your whole financial history, so keep them private. A shared Google Drive folder is not private.

// ---------------------------------------------------------------- 9.4 Rules file
== Rules file (optional) <rules>

A rules file#idx("Rules file") tells the importer which category a row gets, based on words in its description. It is a plain text file, usually `.csv`, with one `pattern;category` rule per line:

```text
pattern;category
# lines starting with a hash sign are ignored
supermarket;GROCERIES
coffee bar;DINING
fuel;FUEL_TOLLS
transfer to savings;TRANSFER
```

The header line `pattern;category` is optional, and blank lines and `#` lines are ignored. Every other line must contain exactly one `;`, with a non-empty pattern and target. A wrong line stops the analysis with its line number, for example "Line 7: expected 'pattern;target'" or "Line 7: empty field".

The *pattern*#idx("Rules file", "pattern") is a piece of text, and a description matches when it contains the pattern, ignoring case. When several patterns match, the longest wins, and among patterns of the same length the first in the file wins. The *target* is one of these:

- a default key from the list in @categories, written exactly as there, in upper case, for example `DINING`. A key of an earning category, such as `SALARY`, makes the rule apply to earnings;
- `TRANSFER`: the matching rows become transfers, which are balance-only movements;
- any other text: a custom category of that name, ignoring case, created if it does not exist yet. If the name belongs to a custom earning category, the rule applies to earnings.

Rules follow the sign of the row, as the classification above describes, and the transfer, investment and loan words are checked before them. A row with a blank description or no matching pattern goes to *Other* or *Other income*, and the preview counts it.

Every release has `rules-example.csv`#idx("Example files") under *Assets*, with all category keys and some example rules in Italian. Download it, change the rules to the words of your own workbook and choose it at *Import from Excel*. The rules of the chosen file replace the saved ones.

// ---------------------------------------------------------------- 9.5 Re-import
== Re-importing <reimport>

This section is about the Excel import. The Cashew import has its own rules, in *Importing from Cashew*.

Importing again#idx("Import", "re-importing") never touches what you entered by hand:

- all rows from an earlier import (expenses, earnings, transfers and opening balances) are deleted and replaced with the new ones;
- all imported investment trades are replaced together with their linked bank rows, and trades you entered by hand are kept;
- the import is one step, so if it fails nothing of the previous one changes;
- entries you added or edited by hand are kept, except the manual opening balance of an account the new import provides;
- the saved rules are replaced by the rules in use for the new import;
- custom categories are not deleted, even when no entry uses them any more;
- accounts you added are kept, closed ones too. An import creates the postal account if the workbook has postal amounts and you have none.

// ---------------------------------------------------------------- 9.6 Updates
== Importing from Cashew <cashew>

Cashew is another budget app. Its CSV export can be imported here: the app reads the file on the phone and sends nothing. The row is *Import from Cashew*#idx("Import from Cashew") (*Importa da Cashew*) in *Settings*, under *Data*. In Cashew, use *Export CSV File* (*Esporta file CSV*) with the period *All Time* (*Sempre*). With several accounts, Cashew asks which go in the file.#idx("Cashew")

+ Tap *Choose Cashew file* (*Scegli il file di Cashew*) and select the file. The preview appears at once and nothing is stored yet.
+ Check the preview: the rows to import, the expenses with the refunds among them, the earnings, *Transfers, balance corrections and loans*, the new categories and the *Skipped rows*.
+ Under *Cashew accounts* (*Conti di Cashew*), each Cashew account goes to the account with the same name, or to a new one. Tap its row to choose another account. *New account* (*Nuovo conto*) creates an account with that name, or uses the account that already has it.#idx("Cashew", "accounts")
+ If the app already holds entries, export a backup first (see @backup): an import cannot be undone with one tap.
+ Tap *Import* (*Importa*) and confirm. The entries of an earlier Cashew import are replaced; the entries you added by hand or from Excel stay.

#figure(
  image("screenshots/import_cashew.png", width: 45%),
  caption: [The *Import from Cashew* page: the file, the preview, the account rows and a skipped row with an unknown currency.],
) <fig-import-cashew>

How the rows are read:

- Money out is an expense. Money in is an earning, unless its category has more rows of money out than of money in: then it is a refund#idx("Cashew", "refunds") and lowers the spending of that category. The rule looks at the whole file.
- Transfers between your accounts, balance corrections and loans marked as lent or borrowed change only the balances. Long-term loans cannot be told apart from other entries, so they count as expenses or earnings.
- The title, the subcategory and the note become the description. A Cashew category with the same name as one of the app's categories, in the language of the phone, uses that category; other names become new categories.
- Each row keeps its own currency, and its account gets that currency. Rows whose currency the app does not offer are counted under *Skipped rows*, as *Unknown currency* (*Valuta sconosciuta*). The rates are read first; if one is missing, nothing is imported.
- Budgets, goals and unpaid or future entries are not in the file, so they are not read.

*Starting balance.*#idx("Cashew", "starting balance") Cashew saves the starting amount of a new account as a balance correction, so no opening balance is needed. After the import, compare the balance of each account with Cashew. If you typed an opening balance for that account, set it to zero (see @opening).

*Replacing.*#idx("Cashew", "replaces") Each Cashew import replaces the entries of the earlier Cashew import, including any you edited afterwards, so export *All Time* each time. Hand-added entries, Excel entries, trades, rules and opening balances stay. An Excel import does not touch the Cashew entries. If some rows are missing, check the *Skipped rows* of the preview and that the export used *All Time* and included the account.

== Checking for updates <updates>

*Check for updates* (*Controlla aggiornamenti*)#idx("Update the app") in the *About* group of *Settings* looks for a newer release now.

- If a newer release exists, the dialog *Update available* (*Aggiornamento disponibile*) shows its version and yours. *Download* opens the APK in the browser, and you tap *Update* in the Android installer.
- If you have the latest version, "You have the latest version" appears. If the check fails, "Could not check for updates. Check your connection." appears.
- The switch *Check for updates automatically* (*Controlla gli aggiornamenti automaticamente*), in the same group, is off by default, also after an update. Turned on, the app also checks once a day when it starts and shows the same dialog. *Later* hides that version from the automatic check only, and a manual check still reports it.
- While the switch is off, the app sends no request by itself. Instead, a dialog *Check for updates?* (*Controllare gli aggiornamenti?*) appears at a start seven or more days after the later of the last check and the last reminder, with the text "A week has passed. This app checks for updates only when you ask it to." *Check now* (*Controlla ora*) runs the check, and *Later* (*Più tardi*) waits another week. The first start never shows it, and neither does a start with the tour.
- After an update, a dialog *What's new in version 3.2.4* (*Novità della versione 3.2.4*) shows the notes of the installed version once, in the app's language, without an internet connection; *OK* closes it. If versions were skipped, their notes come too, newest first, each under its number.#idx("Update the app", "what's new")
- An update keeps your entries, categories, rules, opening balances and trades. Before it, the app saves a copy of its database on the phone and keeps the three most recent copies. Version 2.5.2 installs over 2.5.1 or older like any update. Version 3.0.0 is a new app (new application ID): it installs next to the old one, and it moves the data itself on its first start (see the *Move to version 3.0.0* section of the user manual). Only *Automatic backup* must be set again, with a file.

// ---------------------------------------------------------------- 10. Privacy
= Privacy and data storage <privacy>

- *Local storage.*#idx("Privacy") Everything you enter or import is stored in a Room database named `accounting.db`, in the app's private storage. The database is at version 9. The step from 8 to 9 adds the tables `pots` and `pot_moves` and the columns `potId` and `potCents` of the entries, and keeps existing rows. The step from 7 to 8 adds the currency columns (`currency`, `nativeCents`, `rateState`) to entries, trades and crypto deposits and withdrawals, and the tables of account currencies, currencies and exchange rates. It keeps existing rows.
- *Permissions.*#idx("Internet") The app declares four. Internet serves the update checks: a check asks GitHub for the latest release of the public releases repository and sends no personal data. The app checks when you tap *Check for updates*, and once a day when it starts only if *Check for updates automatically* is on. The weekly reminder makes no request. With *Market prices* on, the app also asks Yahoo Finance for prices, when you open the *Investments* tab or tap *Refresh prices*, never in the background: only the ticker symbols (or the market symbols you set) and the search text you type are sent. The app has no other network access, except for the exchange rates. They are asked from Yahoo Finance only while the app uses another currency (an account or an entry in a currency other than the main one), and then only the currency codes and the dates are sent. With one currency, nothing is sent for rates. The row *Open on Yahoo Finance* opens a page in the browser when you tap it: the app sends nothing for it, and the browser sends the symbol in the address. The PDF links in *Help* open in the browser, which fetches the files itself; the app sends nothing for them.
- *Biometric permissions.* USE_BIOMETRIC and USE_FINGERPRINT come with *App lock* and let the app show the phone's unlock prompt. They are granted at install, and the app gets no fingerprint or face data, only whether the unlock succeeded.
- *Boot permission.* RECEIVE_BOOT_COMPLETED lets the automatic backup schedule survive a restart. The app uses it only at startup to schedule the backup again, and it gives no data.
- *Imports.* The workbook, the rules file and the Cashew file are read on the phone, and the app keeps the rows, trades and rules but no copy of any of them.
- *Deleting data.* Uninstalling the app or clearing its storage in the Android settings deletes the data on the phone.
- *Moving to the new app.* Version 2.5.2 hands the data only to an app signed with the same key, and nothing leaves the phone. The move to version 3.0.0 copies the data between the two apps on the phone.

// ---------------------------------------------------------------- 11. Building
= Building from source

The project is an Android app written in Kotlin, with Jetpack Compose and Room. It needs JDK 21, the Android SDK with platform 36 (`compileSdk` 36), a `local.properties` file in the project root with the line `sdk.dir=/path/to/Android/Sdk`, and the included Gradle wrapper (`./gradlew`, Gradle 8.14.3). The minimum supported Android version is 8.0 (API 26). The version and the application ID are plain values in `app/build.gradle.kts` (`versionName` and `versionCode`, and `applicationId`); there is no `-PappVersion` option. `./gradlew assembleRelease` without the four `RELEASE_*` signing variables gives an unsigned APK.

*Commands,* run from the project root:

```sh
./gradlew assembleDebug          # debug APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # unit tests
```

*Screenshots.* The screenshot test generates the screenshots of this documentation from synthetic data. From the project root, this writes them to `docs/screenshots`:

```sh
SCREENSHOTS_DIR=$PWD/docs/screenshots ./gradlew testDebugUnitTest --tests 'app.accounting.ui.ScreenshotCapture'
```

*Real-file checks.* Two opt-in tests print counts only. Neither runs unless `REAL_XLSX` is set to the path of a local workbook, and `REAL_RULES` may name a rules file too. The import check imports the workbook into an in-memory database. `RealBackupRoundTripCheck` also exports the data, restores it into a second database and compares every table, printing one line, `REALCHECK backup roundTrip=...`. Do not commit such files to the repository.

#pagebreak()

= Index

This index lists the subjects of this manual, with the pages where each one is explained. An Italian label of the app points to the English term to look up.#see-also("Riepilogo", "Summary")#see-also("Movimenti", "Activity")#see-also("Andamento", "Trends")#see-also("Investimenti", "Investments")#see-also("Scheda Investimenti", "Investments tab")#see-also("Impostazioni", "Settings")#see-also("Aggiungi spesa", "Add expense")#see-also("Elimina", "Delete")#see-also("Duplica", "Duplicate")#see-also("Conto corrente", "Bank account")#see-also("Contanti", "Cash")#see-also("Conto postale", "Postal account")#see-also("Conti", "Accounts page")#see-also("Categorie", "Categories page")#see-also("Saldi iniziali", "Opening balance")#see-also("Importa da Excel", "Import from Excel")#see-also("Importa da Cashew", "Import from Cashew")#see-also("Valute", "Currencies")#see-also("Valuta principale", "Main currency")#see-also("Tasso di cambio", "Exchange rate")#see-also("Tasso non ancora definitivo", "Not final yet")#see-also("Esporta e ripristina", "Export and restore")#see-also("Ripristina da un file", "Restore from a file")#see-also("Budget mensili", "Monthly budgets")#see-also("Prezzi di mercato", "Market prices")#see-also("Blocco dell'app", "App lock")#see-also("Vibrazione dei pulsanti", "Button vibration")#see-also("Simbolo di mercato", "Market symbol")#see-also("Apri su Yahoo Finance", "Open on Yahoo Finance")#see-also("Entrata", "Earning")#see-also("Trasferimento", "Transfer")#see-also("Operazione", "Trade")#see-also("Rimborso", "Refund")#see-also("Speso", "Spent")#see-also("Entrate", "Earned")#see-also("Azioni", "Stocks")#see-also("Cripto", "Crypto")#see-also("Regalo", "Gift")#see-also("Carta di credito", "Credit card")#see-also("Metodo di pagamento", "Payment method")#see-also("Aggiorna prezzi", "Refresh prices")#see-also("Prezzi non trovati", "Prices not found")#see-also("Posizioni chiuse", "Closed positions")#see-also("Posizioni aperte", "Holdings")#see-also("Cerca", "Search")#see-also("Analizza", "Analyze")#see-also("Importa", "Import")#see-also("Mostra la guida", "Show the tour")#see-also("Manuale d'uso", "User manual")#see-also("Documentazione dell'app", "App documentation")#see-also("Aiuto", "Help")#see-also("Informazioni", "About")#see-also("Mese", "Period")#see-also("Anno", "Period")#see-also("Altro", "Other category")#see-also("Altre entrate", "Other income")#see-also("Carte", "Cards")#see-also("Per categoria", "By category")#see-also("Liquidità sull'exchange", "Cash on the exchange")#see-also("Altri investimenti", "Other investments")#see-also("Fondo pensione", "Pension fund")#see-also("Saldo", "Balance")

#analytical-index()

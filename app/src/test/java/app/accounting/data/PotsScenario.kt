package app.accounting.data

import app.accounting.market.DayRate
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** Shared by the pot currency tests. Synthetic data only: amounts and rates are invented; rates are per USD. */
internal val SCENARIO_DAY: LocalDate = LocalDate.of(2031, 3, 5)
internal val SCENARIO_TODAY: LocalDate = LocalDate.of(2031, 3, 20)

/** EUR 0.9 and JPY 150 per USD from 1 March; USD has no rows (it is 1). */
internal val SCENARIO_RATES = listOf(
    RateEntity("EUR", LocalDate.of(2031, 3, 1), 0.9),
    RateEntity("JPY", LocalDate.of(2031, 3, 1), 150.0),
)

/** Answers like Yahoo for the scenario's currencies. */
internal val SCENARIO_FETCH: RateFetch = { code, from, to ->
    val series = mapOf("EUR" to 0.9, "JPY" to 150.0)[code]
    if (series == null) {
        emptyList()
    } else {
        listOf(LocalDate.of(2031, 3, 1), LocalDate.of(2031, 3, 19))
            .filter { !it.isBefore(from) && !it.isAfter(to) }
            .map { DayRate(it, series) }
    }
}

/** Expenses, transfers and pot rows that carry a currency, each in one currency. */
internal fun scenarioRow(
    store: Store,
    cents: Long,
    currency: String? = null,
    native: Long? = null,
    rate: RateState? = null,
    kind: TxKind = TxKind.TRANSFER,
    potId: Long? = null,
    day: LocalDate = SCENARIO_DAY,
) = ExpenseEntity(
    date = day, amountCents = cents, description = "synthetic", categoryId = null, store = store,
    method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null, kind = kind,
    currency = currency, nativeCents = native, rateState = rate, potId = potId,
)

/**
 * Builds one pot with three kinds of row: a EUR expense partly covered, a USD expense (USD is the new main currency)
 * covered by a USD part, and a JPY expense with a typed main value (MANUAL) covered by a JPY part. Returns the pot id.
 * The account holds EUR, USD and JPY money.
 */
internal suspend fun AccountingRepository.addMixedPots(day: LocalDate = SCENARIO_DAY): Long {
    setAccountCurrencies(Store.BANK, listOf("EUR", "USD", "JPY"))
    addExpense(scenarioRow(Store.BANK, 100_000, day = day))
    addExpense(scenarioRow(Store.BANK, 0, currency = "USD", native = 20_000, day = day))
    addExpense(scenarioRow(Store.BANK, 2_500, currency = "JPY", native = 300_000, rate = RateState.MANUAL, day = day))
    val pot = addPot("Mixed")
    addPotMove(PotMoveEntity(potId = pot, date = day, cents = 30_000, store = Store.BANK, currency = "EUR"))
    addPotMove(PotMoveEntity(potId = pot, date = day, cents = 5_000, store = Store.BANK, currency = "USD"))
    addPotMove(PotMoveEntity(potId = pot, date = day, cents = 100_000, store = Store.BANK, currency = "JPY"))
    addExpense(scenarioRow(Store.BANK, 10_000, kind = TxKind.EXPENSE, potId = pot, day = day))
    addExpense(scenarioRow(Store.BANK, 0, currency = "USD", native = 4_000, kind = TxKind.EXPENSE, potId = pot, day = day))
    addExpense(scenarioRow(Store.BANK, 250, currency = "JPY", native = 30_000, rate = RateState.MANUAL, kind = TxKind.EXPENSE, potId = pot, day = day))
    return pot
}

/** The pot columns of every expense paid from a pot: id, pot and covered amount. */
internal suspend fun AccountingRepository.potCovers(potId: Long): List<Triple<Long, Long?, Long?>> =
    observePotExpenses(potId).first().map { Triple(it.id, it.potId, it.potCents) }.sortedBy { it.first }

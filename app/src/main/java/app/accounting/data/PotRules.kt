package app.accounting.data

import app.accounting.model.Store

/** What one pot holds in one account and currency: the sum of its moves less the expenses it paid there. Never negative. */
data class PotPart(val potId: Long, val store: Store, val currency: String, val cents: Long)

/** Why a pot move is refused: not enough free money in the account, or not enough money left in the pot. */
enum class PotProblem { NOT_ENOUGH_FREE, NOT_ENOUGH_IN_POT }

/** Money set aside in [store] and [currency]: the parts of every pot there. */
fun setAsideCents(parts: List<PotPart>, store: Store, currency: String): Long =
    parts.filter { it.store == store && it.currency == currency }.sumOf { it.cents }

/** Balance not set aside, never below 0. */
fun freeCents(balance: Long, setAside: Long): Long = maxOf(0L, balance - setAside)

/** Set-aside money the balance no longer covers: 0 up to [setAside]. */
fun uncoveredCents(balance: Long, setAside: Long): Long = (setAside - balance).coerceIn(0L, maxOf(0L, setAside))

/** The part of one pot in one store and currency. */
fun potPartCents(parts: List<PotPart>, potId: Long, store: Store, currency: String): Long =
    parts.filter { it.potId == potId && it.store == store && it.currency == currency }.sumOf { it.cents }

/**
 * Null when replacing [old] (null = a new move) by [new] (null = a delete) is allowed. A part below 0 is refused
 * (NOT_ENOUGH_IN_POT). A change that makes the money set aside in an account grow, above its balance, is refused
 * (NOT_ENOUGH_FREE). A change that only lowers parts is never refused for lack of free money.
 */
fun potMoveProblem(
    balances: Map<Store, Map<String, Long>>,
    parts: List<PotPart>,
    old: PotMoveEntity?,
    new: PotMoveEntity?,
): PotProblem? {
    val moves = listOfNotNull(old?.let { -it.cents to it }, new?.let { it.cents to it })
    if (moves.isEmpty()) return null
    val after = parts + moves.map { (sign, move) -> PotPart(move.potId, move.store, move.currency, sign) }
    for ((_, move) in moves) {
        if (potPartCents(after, move.potId, move.store, move.currency) < 0L) return PotProblem.NOT_ENOUGH_IN_POT
    }
    for ((_, move) in moves) {
        val balance = balances[move.store]?.get(move.currency) ?: 0L
        val setAsideAfter = setAsideCents(after, move.store, move.currency)
        if (setAsideAfter > balance && setAsideAfter > setAsideCents(parts, move.store, move.currency)) {
            return PotProblem.NOT_ENOUGH_FREE
        }
    }
    return null
}

/** What a pot covers of an expense of [nativeCents]: at most what it [available] holds there, never below 0 nor above the expense. */
fun potCover(nativeCents: Long, available: Long): Long = available.coerceIn(0L, maxOf(0L, nativeCents))

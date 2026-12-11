package app.accounting.data

import android.content.Context
import androidx.annotation.StringRes
import app.accounting.R

/** Localized name resource of a default category key; null for unknown keys. */
@StringRes
fun defaultCategoryNameRes(key: String): Int? = when (key) {
    "HOME" -> R.string.category_home
    "MORTGAGE" -> R.string.category_mortgage
    "CAR" -> R.string.category_car
    "CAR_PURCHASE" -> R.string.category_car_purchase
    "FUEL_TOLLS" -> R.string.category_fuel_tolls
    "PUBLIC_TRANSPORT" -> R.string.category_public_transport
    "BICYCLE" -> R.string.category_bicycle
    "HEALTH" -> R.string.category_health
    "SPORT" -> R.string.category_sport
    "CLOTHING" -> R.string.category_clothing
    "PERSONAL_CARE" -> R.string.category_personal_care
    "ELECTRONICS" -> R.string.category_electronics
    "SUBSCRIPTIONS" -> R.string.category_subscriptions
    "BOOKS_STUDY" -> R.string.category_books_study
    "EXTRA" -> R.string.category_extra
    "PETS" -> R.string.category_pets
    "GROCERIES" -> R.string.category_groceries
    "DINING" -> R.string.category_dining
    "NIGHTS_OUT" -> R.string.category_nights_out
    "GIFTS" -> R.string.category_gifts
    "TRAVEL" -> R.string.category_travel
    "DOCUMENTS" -> R.string.category_documents
    "BANK_FEES" -> R.string.category_bank_fees
    "OTHER" -> R.string.category_other
    "SALARY" -> R.string.category_salary
    "SIDE_INCOME" -> R.string.category_side_income
    "INVESTMENT_INCOME" -> R.string.category_investment_income
    "GRANTS" -> R.string.category_grants
    "GIFTS_RECEIVED" -> R.string.category_gifts_received
    "OTHER_INCOME" -> R.string.category_other_income
    else -> null
}

/** Custom name if set, else the localized default name for the key. */
fun CategoryEntity.displayName(context: Context): String =
    customName ?: key?.let { defaultCategoryNameRes(it) }?.let { context.getString(it) } ?: ""

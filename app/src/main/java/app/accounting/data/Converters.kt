package app.accounting.data

import androidx.room.TypeConverter
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.RateState
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.AssetClass
import app.accounting.model.TradeSide
import app.accounting.model.TxKind
import java.time.LocalDate

class Converters {
    /** ISO yyyy-MM-dd, so SQL can use substr(date, 1, 7) for months. */
    @TypeConverter
    fun dateToString(value: LocalDate): String = value.toString()

    @TypeConverter
    fun stringToDate(value: String): LocalDate = LocalDate.parse(value)

    @TypeConverter
    fun storeToString(value: Store): String = value.name

    @TypeConverter
    fun stringToStore(value: String): Store = Store(value)

    @TypeConverter
    fun methodToString(value: PaymentMethod): String = value.name

    @TypeConverter
    fun stringToMethod(value: String): PaymentMethod = PaymentMethod.valueOf(value)

    @TypeConverter
    fun sourceToString(value: Source): String = value.name

    @TypeConverter
    fun stringToSource(value: String): Source = Source.valueOf(value)

    @TypeConverter
    fun txKindToString(value: TxKind): String = value.name

    @TypeConverter
    fun stringToTxKind(value: String): TxKind = TxKind.valueOf(value)

    @TypeConverter
    fun categoryKindToString(value: CategoryKind): String = value.name

    @TypeConverter
    fun stringToCategoryKind(value: String): CategoryKind = CategoryKind.valueOf(value)

    @TypeConverter
    fun tradeSideToString(value: TradeSide): String = value.name

    @TypeConverter
    fun stringToTradeSide(value: String): TradeSide = TradeSide.valueOf(value)

    @TypeConverter
    fun rateStateToString(value: RateState): String = value.name

    @TypeConverter
    fun stringToRateState(value: String): RateState = RateState.valueOf(value)

    fun assetClassToString(value: AssetClass): String = value.name

    fun stringToAssetClass(value: String): AssetClass = AssetClass.valueOf(value)
}

package app.accounting.ui

import androidx.compose.ui.graphics.vector.VectorPath
import app.accounting.ui.components.BackIcon
import app.accounting.ui.components.BarChartIcon
import app.accounting.ui.components.CloseIcon
import app.accounting.ui.components.CheckIcon
import app.accounting.ui.components.ChevronLeftIcon
import app.accounting.ui.components.ChevronRightIcon
import app.accounting.ui.components.HomeIcon
import app.accounting.ui.components.InvestmentsIcon
import app.accounting.ui.components.LineChartIcon
import app.accounting.ui.components.ListIcon
import app.accounting.ui.components.LockIcon
import app.accounting.ui.components.PieChartIcon
import app.accounting.ui.components.SearchIcon
import app.accounting.ui.components.RefreshIcon
import app.accounting.ui.components.SettingsIcon
import app.accounting.ui.components.TrashIcon
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every icon of the set draws something: at least one path, none of them empty. */
class IconsTest {
    @Test
    fun everyIconHasNonEmptyPaths() {
        listOf(
            HomeIcon, PieChartIcon, BarChartIcon, ListIcon, InvestmentsIcon, LineChartIcon, SettingsIcon,
            BackIcon, ChevronLeftIcon, ChevronRightIcon, CheckIcon, LockIcon, TrashIcon, SearchIcon, CloseIcon, RefreshIcon,
        ).forEach { icon ->
            val paths = icon.root.filterIsInstance<VectorPath>()
            assertTrue(icon.name, paths.isNotEmpty())
            paths.forEach { assertTrue(icon.name, it.pathData.isNotEmpty()) }
        }
    }
}

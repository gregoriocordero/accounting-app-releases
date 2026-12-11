package app.accounting.data

import app.accounting.model.DEFAULT_CATEGORY_KEYS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CategoryNamesTest {
    @Test
    fun everyDefaultKeyHasNameResource() {
        assertEquals(24, DEFAULT_CATEGORY_KEYS.size)
        DEFAULT_CATEGORY_KEYS.forEach { key ->
            assertNotNull("no name resource for $key", defaultCategoryNameRes(key))
        }
    }
}

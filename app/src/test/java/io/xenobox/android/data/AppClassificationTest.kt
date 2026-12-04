package io.xenobox.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppClassificationTest {
    @Test fun legacyConfirmedCategoriesKeepTheirIds() {
        val classification = AppClassification(mapOf(
            "com.example.game" to "Game",
            "com.example.other" to "Other",
            "com.example.unclassified" to "Unknown",
            "com.example.invalid" to "invalid",
        ))

        assertEquals(AppCategory.Game, classification.categoryFor("com.example.game"))
        assertEquals("Other", classification.categoryFor("com.example.other")?.id)
        assertNull(classification.categoryFor("com.example.unclassified"))
        assertNull(classification.categoryFor("com.example.invalid"))
        assertEquals(2, classification.countClassified())
    }

    @Test fun customDefinitionsAndAssignmentsUseDistinctKeys() {
        val travel = "${AppClassification.CUSTOM_PREFIX}travel"
        val classification = AppClassification(mapOf(
            travel to "Travel",
            "com.example.bookings" to travel,
            "com.example.transit" to travel,
            "com.example.missing" to "${AppClassification.CUSTOM_PREFIX}missing",
        ))

        val custom = classification.categories.single { it.isCustom }
        assertEquals(travel, custom.id)
        assertEquals("Travel", custom.title)
        assertEquals(custom, classification.categoryFor("com.example.bookings"))
        assertEquals(custom, classification.categoryFor("com.example.transit"))
        assertNull(classification.categoryFor("com.example.missing"))
        assertEquals(2, classification.countClassified())
        assertNull(classification.newCategoryTitle(" travel "))
    }

    @Test fun categoryNamesAreValidatedBeforeStorage() {
        val classification = AppClassification(emptyMap<String, String>())

        assertEquals("旅行", classification.newCategoryTitle(" 旅行 "))
        assertNull(classification.newCategoryTitle("游戏"))
        assertNull(classification.newCategoryTitle("未分类"))
        assertNull(classification.newCategoryTitle("\t"))
        assertNull(classification.newCategoryTitle("a\nb"))
        assertNull(classification.newCategoryTitle("a".repeat(33)))
    }

    @Test fun suggestionsPreferAndroidMetadataAndDoNotConfirmAssignments() {
        val packageName = "com.google.android.youtube"
        val classification = AppClassification(emptyMap<String, String>())

        assertEquals(AppCategory.Audio, suggestedAppCategory(packageName, AppCategory.Audio))
        assertEquals(AppCategory.Video, suggestedAppCategory(packageName, null))
        assertNull(suggestedAppCategory("$packageName.clone", null))
        assertNull(classification.categoryFor(packageName))
        assertEquals(0, classification.countClassified())
    }
}

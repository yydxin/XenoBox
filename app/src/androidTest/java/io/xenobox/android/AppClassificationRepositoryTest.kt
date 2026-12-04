package io.xenobox.android

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.drawable.ColorDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.xenobox.android.data.AppCategory
import io.xenobox.android.data.AppFilter
import io.xenobox.android.data.AppSort
import io.xenobox.android.data.ApplicationRepository
import io.xenobox.android.data.ManagedApp
import io.xenobox.android.data.filterManagedApps
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppClassificationRepositoryTest {
    @Test fun legacyAndBatchAssignmentsSurviveRepositoryRecreation() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val filename = "xenobox_test_categories_${UUID.randomUUID()}"
        val prefs = base.getSharedPreferences(filename, Context.MODE_PRIVATE)
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
        }
        try {
            prefs.edit().putString("com.example.legacy", "Game").commit()
            val repository = ApplicationRepository(context)
            repository.createCategory("工作")
            val category = repository.classification().categories.single { it.isCustom }
            repository.categorize(setOf("com.example.alpha", "com.example.beta"), category)

            val restored = ApplicationRepository(context)
            val saved = restored.classification()
            assertEquals("Game", saved.categoryFor("com.example.legacy")?.id)
            assertEquals(category, saved.categoryFor("com.example.alpha"))
            assertEquals(category, saved.categoryFor("com.example.beta"))
            assertEquals(3, restored.countClassified())

            restored.categorize(setOf("com.example.alpha"), null)
            assertNull(restored.classification().categoryFor("com.example.alpha"))
            assertEquals(category, restored.classification().categoryFor("com.example.beta"))
            assertEquals(2, restored.countClassified())
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun filtersAndSortsOnlyConfirmedCategories() {
        val game = AppCategory.builtIn.single { it.id == "Game" }
        val installed = listOf(
            ManagedApp("com.android.camera", "相机", ColorDrawable(), null, null, isSystem = true),
            ManagedApp("com.example.zeta", "Adventure", ColorDrawable(), null, game, isSystem = false),
            ManagedApp("com.example.alpha", "Puzzles", ColorDrawable(), game, null, isSystem = false),
        )

        val matches = filterManagedApps(installed, " example ", AppFilter.ThirdParty, null, AppSort.PackageName)
        assertEquals(listOf("com.example.alpha", "com.example.zeta"), matches.map { it.packageName })
        assertEquals(listOf("Adventure"), filterManagedApps(
            installed, "ADVENTURE", AppFilter.Unclassified, null, AppSort.Name,
        ).map { it.name })
        assertEquals(listOf("Puzzles"), filterManagedApps(
            installed, "", AppFilter.Classified, game.id, AppSort.Category,
        ).map { it.name })
        assertEquals(listOf("相机"), filterManagedApps(installed, "", AppFilter.System, null, AppSort.Name).map { it.name })
    }

    @Test fun failedBatchRestoresEarlierAssignmentsInMemory() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = base.getSharedPreferences("xenobox_test_categories_${UUID.randomUUID()}", Context.MODE_PRIVATE)
        val failingPreferences = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val delegate = prefs.edit()
                return object : SharedPreferences.Editor by delegate {
                    override fun commit(): Boolean {
                        delegate.commit()
                        return false
                    }
                }
            }
        }
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = failingPreferences
        }
        try {
            prefs.edit().putString("com.example.alpha", "Game").commit()
            val repository = ApplicationRepository(context)
            val video = AppCategory.builtIn.single { it.id == "Video" }
            assertTrue(runCatching {
                repository.categorize(setOf("com.example.alpha", "com.example.beta"), video)
            }.exceptionOrNull() is IllegalStateException)

            assertEquals("Game", repository.classification().categoryFor("com.example.alpha")?.id)
            assertNull(repository.classification().categoryFor("com.example.beta"))
        } finally {
            prefs.edit().clear().commit()
        }
    }
}

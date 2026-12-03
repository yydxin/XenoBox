package io.xenobox.android

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.database.SagerDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class XenoDatabaseTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SagerDatabase::class.java,
    )

    @Test fun migrateLegacyV1GroupToV6WithoutLosingData() {
        val name = "xenobox-profile-migration"
        helper.createDatabase(name, 1).use {
            it.execSQL(
                "INSERT INTO proxy_groups (id, userOrder, ungrouped, name, type, [order]) VALUES (1, 1, 0, 'Existing group', 0, 0)"
            )
        }
        helper.runMigrationsAndValidate(name, 6, true, SagerDatabase.migration1To2).use { database ->
            database.query("SELECT name, isSelector, frontProxy, landingProxy FROM proxy_groups WHERE id = 1").use { cursor ->
                cursor.moveToFirst()
                assertEquals("Existing group", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                assertEquals(-1, cursor.getInt(2))
                assertEquals(-1, cursor.getInt(3))
            }
        }
    }
}

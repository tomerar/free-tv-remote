package io.github.tomerar.freetvremote.data

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.testDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShortcutTargetsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `a shortcut opens a link on Android TV and an app id on Samsung`() {
        val netflix = AppShortcut.defaults.first { it.id == "netflix" }
        assertEquals("https://www.netflix.com/title", netflix.targetFor(TvPlatform.ANDROID_TV))
        assertEquals("3201907018807", netflix.targetFor(TvPlatform.SAMSUNG))
        assertEquals("netflix", netflix.targetFor(TvPlatform.LG_WEBOS))
        assertNull(AppShortcut("custom-1", "Mine", "myapp://").targetFor(TvPlatform.SAMSUNG))
        assertNull(AppShortcut("custom-1", "Mine", "myapp://").targetFor(TvPlatform.LG_WEBOS))
        assertTrue(
            "every built-in that opens on Samsung also opens on LG",
            AppShortcut.defaults.all {
                it.samsungAppId == null ||
                    it.lgAppId != null
            },
        )
    }

    @Test
    fun `built-in shortcuts saved before Samsung support get their Samsung id back`() =
        runBlocking {
            val store = testDataStore(scope, tmp.root)
            val repo = ShortcutsRepository(store)
            // As saved by v0.3.2: no samsungAppId field.
            store.updateData { prefs ->
                prefs.toMutablePreferences().apply {
                    set(
                        androidx.datastore.preferences.core
                            .stringPreferencesKey("shortcuts"),
                        """[{"id":"youtube","name":"YouTube","link":"https://www.youtube.com","builtIn":true,"enabled":true}]""",
                    )
                }
            }
            val youtube = repo.all.first().single()
            assertEquals("111299001912", youtube.samsungAppId)
            assertEquals("youtube.leanback.v4", youtube.lgAppId)
        }
}

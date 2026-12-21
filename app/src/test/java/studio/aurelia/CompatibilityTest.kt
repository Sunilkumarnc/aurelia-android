package studio.aurelia

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.aurelia.art.previewIntent
import studio.aurelia.domain.Rotation
import studio.aurelia.domain.collection
import studio.aurelia.intelligence.Nano
import studio.aurelia.reminders.Reminders
import studio.aurelia.reminders.exactAllowed
import studio.aurelia.reminders.notificationChannels

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26])
class CompatibilityTest {
    @Test fun minimumSdkCreatesChannelsAndSkipsUnsupportedModel() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        Reminders(context)
        val manager=context.getSystemService(NotificationManager::class.java)
        assertTrue(manager.notificationChannels.map {it.id}.containsAll(notificationChannels.keys))
        assertTrue(exactAllowed(context))
        assertFalse(runBlocking { Nano().ready() })
    }

    @Test fun allPrintsAndRotationPoliciesHaveIndependentPreviewServices() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val previews=collection.map {previewIntent(context,it)} +
            listOf(Rotation.Time,Rotation.Daily).map {previewIntent(context,collection.first(),it)}
        val services=previews.map { intent->
            @Suppress("DEPRECATION")
            val service=intent.getParcelableExtra<android.content.ComponentName>(
                android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT)
            requireNotNull(service)
            val info=context.packageManager.getServiceInfo(service,0)
            assertEquals("android.permission.BIND_WALLPAPER",info.permission)
            assertEquals(context.packageName,service.packageName)
            service
        }
        assertEquals(previews.size,services.distinct().size)
    }
}

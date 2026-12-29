package flow

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @Test fun recreateWithCurrentPermission() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.recreate()
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
                assertEquals(activity.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
                    PackageManager.PERMISSION_GRANTED, activity.canRead())
            }
        }
    }

    @Test fun isolatedDatabaseRestart() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "instrumentation-${System.nanoTime()}.db"
        try {
            val first = Book.open(app, name)
            first.library().add(listOf("fixture"))
            first.close()
            val second = Book.open(app, name)
            assertEquals("fixture", second.library().stars().first().single().key)
            second.close()
        } finally { app.deleteDatabase(name) }
    }
}

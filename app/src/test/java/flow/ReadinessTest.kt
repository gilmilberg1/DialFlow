package flow

import android.Manifest
import android.content.*
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import kotlin.system.measureNanoTime

class ScaleTest {
    @Test fun largeDirectory() {
        val people = (1..5000).map { Person("key$it", "אביב Test $it", null, listOf(Line("050-$it", ""))) }
        val times = (1..20).map {
            measureNanoTime {
                assertEquals(1, people.count { it.matches("test 5000") })
                assertEquals(1, people.count { it.matches("0505000") })
                assertEquals(5000, people.count { "2252" in t9(it.name) })
            } / 1_000_000.0
        }.sorted()
        println("Three scans over 5000 contacts in ms, median=${times[10]} max=${times.last()}")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class ReadinessTest {
    @Test fun deniedGrantedRevoked() {
        val app = RuntimeEnvironment.getApplication()
        val shadow = Shadows.shadowOf(app)
        val permission = Manifest.permission.READ_CONTACTS
        val book = Book.open(app,"permission.db")
        val model = Model(app, object : Directory {
            override suspend fun load(id: Long?) = listOf(Person("1","A", null, emptyList()))
            override suspend fun resolve(key: String) = null
        }, book.library())
        shadow.denyPermissions(permission)
        model.refresh()
        assertTrue(model.address.value.denied)
        shadow.grantPermissions(permission)
        model.refresh()
        val main = Shadows.shadowOf(android.os.Looper.getMainLooper())
        for (i in 0..100) {
            main.idle()
            if (model.address.value.people.isNotEmpty()) break
            Thread.sleep(20)
        }
        assertEquals(1, model.address.value.people.size)
        shadow.denyPermissions(permission)
        model.refresh()
        assertTrue(model.address.value.denied)
        assertTrue(model.address.value.people.isEmpty())
        model.stop()
        model.viewModelScope.cancel()
        book.close()
    }

    @Test fun fourDigitStarCallsKeepTheStarAndOtherCodesStayProtected() {
        val captured = mutableListOf<Intent>()
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun startActivity(intent: Intent) { captured.add(intent) }
        }
        Shadows.shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY, true)
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CALL_PHONE)
        val routes = mutableListOf<Route>()
        val dispatcher = AndroidDispatcher(context, Route.Start, "IL") { routes.add(it) }
        for (number in listOf("*2700", "*3450")) {
            assertTrue(dispatcher.send(Request(Action.Call, null, number)))
            assertEquals(Intent.ACTION_CALL, captured.last().action)
            assertEquals(number, captured.last().data?.schemeSpecificPart)
        }
        assertTrue(routes.isEmpty())
        for (code in listOf("112", "100", "1234", "*123", "*12345", "*1234#", "**1234", "#1234", "*21*1234567#")) {
            dispatcher.send(Request(Action.Call, null, code))
            assertEquals(Route.Dial, routes.removeAt(0))
        }
        assertEquals(2, captured.size)
    }

    @Test fun noHandlerAndServiceCode() {
        val captured = mutableListOf<Intent>()
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun startActivity(intent: Intent) {
                captured.add(intent)
                throw ActivityNotFoundException()
            }
        }
        val routes = mutableListOf<Route>()
        val dispatcher = AndroidDispatcher(context, Route.Start, "IL") { routes.add(it) }
        assertTrue(dispatcher.send(Request(Action.Call,null,"*123#")))
        assertEquals(listOf(Route.Dial), routes)
        assertTrue(captured.isEmpty())
        assertFalse(dispatcher.send(Request(Action.Sms,null,"123")))
        assertEquals(Intent.ACTION_SENDTO,captured.single().action)
        assertEquals("smsto",captured.single().data?.scheme)
    }

    @Test fun recreateActivity() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        controller.recreate()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }
}

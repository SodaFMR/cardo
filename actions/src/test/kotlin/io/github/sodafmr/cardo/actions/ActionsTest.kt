package io.github.sodafmr.cardo.actions

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Looper
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.messages.MessageStore
import io.github.sodafmr.cardo.actions.people.AddressBook
import io.github.sodafmr.cardo.actions.people.Contact
import io.github.sodafmr.cardo.actions.people.EmailEntry
import io.github.sodafmr.cardo.actions.people.PhoneEntry
import io.github.sodafmr.cardo.actions.store.CardoDatabase
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Relation
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.net.NetAnswer
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.net.NetQuery
import io.github.sodafmr.cardo.net.OnlineServices
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowSystemClock

/** The phone's time, which only moves when a test says so. */
class TestClock(var now: Instant, var zoneId: ZoneId) : Clock() {
    override fun getZone() = zoneId

    override fun withZone(zone: ZoneId) = TestClock(now, zone)

    override fun instant() = now

    fun advance(by: Duration) {
        now += by
        ShadowSystemClock.advanceBy(by)
    }
}

/** Cardo on a phone in Spain, on Tuesday 22 December 2026 at ten in the morning, with every access granted. */
@RunWith(RobolectricTestRunner::class)
abstract class ActionsTest {
    protected val context: Application = RuntimeEnvironment.getApplication()
    protected val clock = TestClock(LocalDateTime.of(2026, 12, 22, 10, 0).atZone(MADRID).toInstant(), MADRID)
    protected val started = mutableListOf<Intent>()
    protected val spoken = mutableListOf<Intent>()
    protected var onVoice: (Intent) -> Boolean = { false }
    protected val granted = CardoPermission.entries.toMutableSet()
    protected var lang = Lang.EN
    protected var locked = false
    protected var beforeCall: () -> Unit = {}

    /** Null = the access goes away between the check and the reading. */
    protected var book: AddressBook? = BOOK
    protected val settings = TestSettings()
    protected val net = FakeNet()

    protected lateinit var core: ClockCore
    protected lateinit var env: ActionEnv
    protected lateinit var actions: CardoActions

    @Before
    fun openCardo() {
        Locale.setDefault(Locale.forLanguageTag("es-ES"))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, true)
        shadowOf(context.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 80)
        core = ClockCore(context, clock)
        ClockCore.replace(core)
        val launcher = object : Launcher {
            override fun start(intent: Intent) = started.add(intent)

            override fun startVoice(intent: Intent): Boolean {
                spoken += intent
                return onVoice(intent)
            }
        }
        val permissions = object : PermissionGate {
            override fun has(permission: CardoPermission) = permission in granted
        }
        env = ActionEnv(context, clock, { lang }, launcher, permissions, settings, { beforeCall() }) { locked }
        actions = CardoActions(env, net, net.choices) {
            book ?: throw SecurityException("no longer allowed").also { granted -= CardoPermission.CONTACTS }
        }
    }

    @After
    fun closeCardo() {
        CardoDatabase.close()
        ClockCore.replace(null)
        MessageStore.clear()
        MessageStore.allowed = { emptySet() }
    }

    /** The main thread goes on with its work meanwhile, as on a phone: broadcasts arrive in it. */
    protected fun run(command: Command, chosen: Choice? = null, confirmed: Boolean = false): ActionResult =
        runBlocking {
            val result = async(Dispatchers.IO) { actions.execute(command, chosen, confirmed) }
            while (!result.isCompleted) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(1)
            }
            result.await()
        }

    protected inline fun <reified T : Outcome> done(command: Command, chosen: Choice? = null, confirmed: Boolean = false): T {
        val result = run(command, chosen, confirmed)
        val outcome = (result as? ActionResult.Done)?.outcome ?: throw AssertionError("$command gave $result")
        return outcome as? T ?: throw AssertionError("$command gave $outcome")
    }

    /** Checks that [command] asks first, and says yes to what it asked about. */
    protected inline fun <reified T : Outcome> agreed(command: Command): T {
        val question = run(command) as? ActionResult.NeedsConfirmation ?: throw AssertionError("$command did not ask")
        return done(question.command, question.chosen, confirmed = true)
    }

    protected fun assertFails(reason: FailReason, command: Command) = assertEquals(reason, (run(command) as? ActionResult.Failed ?: throw AssertionError("$command gave ${run(command)}")).reason)

    protected fun assertNeeds(permission: CardoPermission, command: Command, confirmed: Boolean = false) = assertEquals(ActionResult.NeedsPermission(permission), run(command, confirmed = confirmed))

    protected fun install(packageName: String, label: String, vararg filters: IntentFilter) {
        val app = ApplicationInfo().apply {
            this.packageName = packageName
            nonLocalizedLabel = label
            flags = ApplicationInfo.FLAG_INSTALLED
            sourceDir = "/data/app/$packageName-${UUID.randomUUID()}/base.apk"
            enabled = true
        }
        val main = ActivityInfo().apply {
            this.packageName = packageName
            name = "$packageName.Main"
            applicationInfo = app
            nonLocalizedLabel = label
            exported = true
        }
        val packages = shadowOf(context.packageManager)
        packages.installPackage(
            PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = app
            },
        )
        packages.addOrUpdateActivity(main)
        val home = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        for (filter in listOf(home, *filters)) packages.addIntentFilterForActivity(ComponentName(packageName, main.name), filter)
    }

    protected fun accepts(action: String, scheme: String? = null, type: String? = null, category: String? = null) = IntentFilter(action).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        category?.let(::addCategory)
        scheme?.let(::addDataScheme)
        type?.let(::addDataType)
    }

    protected companion object {
        val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
        val ANA = Contact(1, "Ana Pérez", phones = listOf(PhoneEntry(11, "600111222", NumberLabel.MOBILE, false)), emails = listOf(EmailEntry(12, "ana@example.com", false)), addresses = listOf("Calle Sol 3, Cádiz"), birthday = "1990-05-12")
        val LUIS = Contact(2, "Luis Gómez", phones = listOf(PhoneEntry(21, "600333444", NumberLabel.MOBILE, false), PhoneEntry(22, "956000111", NumberLabel.WORK, false)))
        val MARTA_ONE = Contact(3, "Marta Ruiz", phones = listOf(PhoneEntry(31, "600555666", NumberLabel.MOBILE, false)))
        val MARTA_TWO = Contact(4, "Marta Soler", phones = listOf(PhoneEntry(41, "600777888", NumberLabel.MOBILE, false)))
        val CARMEN = Contact(5, "Carmen Díaz", phones = listOf(PhoneEntry(51, "600999000", NumberLabel.HOME, false)))
        val PLUMBER = Contact(6, "Fontanero")
        val BOOK = AddressBook(listOf(ANA, LUIS, MARTA_ONE, MARTA_TWO, CARMEN, PLUMBER), mapOf(Relation.MOTHER to "Carmen Díaz"), home = "Calle Luna 5, Cádiz")
    }
}

class TestSettings : ActionSettings {
    override var calendarId: Long? = null
    override var searchEngine = SearchEngine.DUCKDUCKGO
    override var sendWithoutConfirming = false
    override var homeAddress: String? = null
    override var workAddress: String? = null
    override var homeCity: String? = null
    override var musicApp: String? = null

    override fun rememberHomeCity(name: String) {
        homeCity = name
    }

    override fun rememberMusicApp(packageName: String) {
        musicApp = packageName
    }
}

/** Answers from a list instead of the internet, and remembers what would have gone out. */
class FakeNet : OnlineServices {
    override var availableModes = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS)
    override val hosts = setOf("example.com")
    val asked = mutableListOf<NetQuery>()
    var answer: (NetQuery) -> NetAnswer = { NetAnswer.NotFound }
    var mode: NetMode? = NetMode.ONLINE_ANSWERS
    val choices = object : NetChoices {
        override val mode get() = this@FakeNet.mode

        override fun accepts(host: String) = true
    }

    override suspend fun ask(query: NetQuery): NetAnswer {
        asked += query
        return answer(query)
    }
}

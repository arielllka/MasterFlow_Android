package com.ariellka.masterflow

import com.ariellka.masterflow.data.local.BackgroundSyncDao

import com.ariellka.masterflow.data.local.AppointmentDao

import com.ariellka.masterflow.model.Appointment
import com.ariellka.masterflow.model.Service
import com.ariellka.masterflow.ui.DashboardAction
import com.ariellka.masterflow.ui.DashboardStatus
import com.ariellka.masterflow.ui.DashboardViewModel

import com.ariellka.masterflow.data.remote.AppointmentDataSource
import com.ariellka.masterflow.data.local.AppointmentEntity
import com.ariellka.masterflow.data.repository.AppointmentPage
import com.ariellka.masterflow.data.repository.AppointmentRepository
import com.ariellka.masterflow.data.local.AppointmentSnapshot
import com.ariellka.masterflow.data.local.ClientEntity
import com.ariellka.masterflow.data.MasterFlowDatabase
import com.ariellka.masterflow.data.remote.NetworkClient
import com.ariellka.masterflow.data.local.RoomAppointmentLocalDataSource
import com.ariellka.masterflow.data.local.ServiceEntity
import com.ariellka.masterflow.data.preferences.ThemePreferences

import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class OfflineStorageTest {
    private lateinit var db: MasterFlowDatabase
    private lateinit var local: RoomAppointmentLocalDataSource
    private val store = ViewModelStore()
    private val fixedClock = Clock.fixed(Instant.ofEpochMilli(100_000), ZoneOffset.UTC)
    private val anna = Client(1, "Анна К.", "+7 900 000-01-01", "anna@example.com", "Напомнить о визите")
    private val service = Service(1, "Услуга")
    private val record = Appointment(42, anna.name, service.name, LocalTime.of(16, 30), 60, 3, 1, 1)

    private class Remote(private val record: Appointment, private val client: Client, private val service: Service) : AppointmentDataSource {
        var calls = 0
        var error: NetworkError? = null
        var failNextPage = false
        override suspend fun page(query: String, serviceId: Int, cursor: String?): AppointmentPage {
            calls++
            error?.let { throw NetworkException(it) }
            if (cursor != null && failNextPage) throw NetworkException(NetworkError.Server(500))
            return AppointmentPage(listOf(record), if (failNextPage) "page2" else null, 1, 3, record, listOf(record))
        }
        override suspend fun services() = listOf(service)
        override suspend fun clients() = listOf(client)
        override suspend fun appointment(id: Int) = record
        override suspend fun authorize() {}
    }

    @Before fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MasterFlowDatabase::class.java)
            .allowMainThreadQueries().build()
        local = RoomAppointmentLocalDataSource(db.appointmentDao())
    }

    @After fun tearDown() {
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun seed() = local.replace(listOf(record), listOf(service), listOf(anna), 100_000)
    private fun repository(remote: Remote, clock: Clock = fixedClock) = AppointmentRepository(remote, local, clock)

    private fun model(repository: AppointmentRepository) = DashboardViewModel(repository = repository).also {
        store.put("dashboard", it)
        it.loadOnce()
    }

    @Test fun prefilledDatabaseWorksWithoutNetworkIncludingSearchAndDetail() = runBlocking {
        seed()
        val remote = Remote(record, anna, service).apply { error = NetworkError.Connection }
        val vm = model(repository(remote))
        val initial = withTimeout(5_000) { vm.uiState.first { it.status == DashboardStatus.CONTENT } }
        assertEquals(anna.phone, initial.clients.single().phone)
        assertEquals(0, remote.calls)
        vm.onAction(DashboardAction.QueryChanged("  аНнА  "))
        val filtered = withTimeout(5_000) { vm.uiState.first { it.searchQuery == "  аНнА  " && it.scheduleAppointments.size == 1 } }
        assertEquals(record.id, filtered.scheduleAppointments.single().id)
        vm.onAction(DashboardAction.LoadDetail(record.id))
        assertEquals(record, withTimeout(5_000) { vm.uiState.first { it.detailAppointment != null } }.detailAppointment)
        assertEquals(0, remote.calls)
    }

    @Test fun serverErrorKeepsCachedDataAndSuccessfulSyncTime() = runBlocking {
        seed()
        val remote = Remote(record, anna, service).apply { error = NetworkError.Server(500) }
        val repo = repository(remote)
        try { repo.refresh(); fail("Expected a server error") } catch (error: NetworkException) {
            assertEquals(NetworkError.Server(500), error.error)
        }
        val saved = withTimeout(5_000) { repo.snapshots.first() }
        assertEquals(listOf(record), saved.appointments)
        assertEquals(100_000L, saved.lastSuccessfulSync)
        assertEquals(anna, saved.clients.single())
    }

    @Test fun secondPageErrorDoesNotSaveAPartialCatalog() = runBlocking {
        seed()
        val remote = Remote(record.copy(id = 9), anna, service).apply { failNextPage = true }
        val repo = repository(remote)
        try { repo.refresh(); fail("Expected second page error") } catch (error: NetworkException) {
            assertEquals(NetworkError.Server(500), error.error)
        }
        assertEquals(2, remote.calls)
        assertEquals(listOf(record), repo.snapshots.first().appointments)
    }

    @Test fun roomChangesUpdateViewModelAndRelatedClientInformation() = runBlocking {
        seed()
        val remote = Remote(record, anna, service)
        val vm = model(repository(remote))
        withTimeout(5_000) { vm.uiState.first { it.status == DashboardStatus.CONTENT } }
        db.appointmentDao().saveClients(listOf(ClientEntity(1, "Анна Новая", anna.phone, anna.email, notes = "Новая заметка")))
        val changed = withTimeout(5_000) { vm.uiState.first { it.appointments.firstOrNull()?.clientName == "Анна Новая" } }
        assertEquals("Новая заметка", changed.clients.single().notes)
        assertEquals(0, remote.calls)
    }

    @Test fun relatedTablesChangeAtomicallyAndRollbackOnFailure() = runBlocking {
        seed()
        val seen = CopyOnWriteArrayList<AppointmentSnapshot>()
        val watcher = launch { local.observe().collect { seen.add(it) } }
        withTimeout(5_000) { local.observe().first { it.appointments.isNotEmpty() } }
        try {
            db.appointmentDao().replaceSchedule(
                listOf(AppointmentEntity(9, 1, 999, "10:00", 60, 8)),
                listOf(ServiceEntity(1, "Новая услуга")),
                listOf(ClientEntity(1, "Новое имя", "", "")), 200_000)
            fail("Expected a foreign key violation")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }
        assertEquals(record, local.observe().first().appointments.single())
        val newClient = anna.copy(name = "Новое имя")
        val newService = service.copy(name = "Новая услуга")
        local.replace(listOf(record), listOf(newService), listOf(newClient), 200_000)
        val changed = withTimeout(5_000) { local.observe().first { it.lastSuccessfulSync == 200_000L } }
        assertEquals(newClient.name, changed.appointments.single().clientName)
        assertEquals(newService.name, changed.appointments.single().serviceName)
        watcher.cancelAndJoin()
        assertTrue(seen.all { snapshot -> snapshot.appointments.all { appointment ->
            if (snapshot.lastSuccessfulSync == 100_000L) appointment.clientName == anna.name && appointment.serviceName == service.name
            else appointment.clientName == newClient.name && appointment.serviceName == newService.name
        } })
    }

    @Test fun staleCacheRefreshesAutomaticallyButFreshCacheDoesNot() = runBlocking {
        seed()
        val remote = Remote(record, anna, service)
        val freshRepo = repository(remote)
        assertFalse(freshRepo.isStale(freshRepo.snapshots.first()))
        freshRepo.refresh(force = false)
        assertEquals(0, remote.calls)
        val later = Clock.fixed(Instant.ofEpochMilli(160_000), ZoneOffset.UTC)
        val staleRepo = repository(remote, later)
        assertTrue(staleRepo.isStale(staleRepo.snapshots.first()))
        staleRepo.refresh(force = false)
        assertEquals(1, remote.calls)
        assertEquals(160_000L, staleRepo.snapshots.first().lastSuccessfulSync)
        assertFalse(staleRepo.isStale(staleRepo.snapshots.first()))
    }

    @Test fun migrationFromVersionOneKeepsExistingRecordsAndAddsClientNotes() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val schema = NetworkClient.json.parseToJsonElement(checkNotNull(javaClass.getResource(
            "/com.ariellka.masterflow.MasterFlowDatabase/1.json")).readText()).jsonObject["database"]!!.jsonObject
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    schema["entities"]!!.jsonArray.forEach { entry ->
                        val entity = entry.jsonObject
                        val table = entity["tableName"]!!.jsonPrimitive.content
                        db.execSQL(entity["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                        entity["indices"]?.jsonArray?.forEach { index ->
                            db.execSQL(index.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                        }
                    }
                    schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            }).build())
        helper.writableDatabase.apply {
            execSQL("INSERT INTO clients(id,name,phone,email,cacheId) VALUES(1,'Анна К.','123','anna@example.com',1)")
            execSQL("INSERT INTO services(id,name,cacheId) VALUES(1,'Услуга',1)")
            execSQL("INSERT INTO appointments(id,clientId,serviceId,startTime,durationMinutes,price,cacheId) VALUES(42,1,1,'16:30',60,3,1)")
            execSQL("INSERT INTO sync_metadata(id,lastSuccessfulSync) VALUES(1,100000)")
        }
        helper.close()
        val migrated = Room.databaseBuilder(context, MasterFlowDatabase::class.java, name)
            .addMigrations(MasterFlowDatabase.MIGRATION_1_2, MasterFlowDatabase.MIGRATION_2_3).allowMainThreadQueries().build()
        try {
            val saved = withTimeout(5_000) { RoomAppointmentLocalDataSource(migrated.appointmentDao()).observe().first() }
            assertEquals(42, saved.appointments.single().id)
            assertEquals("123", saved.clients.single().phone)
            assertEquals("", saved.clients.single().notes)
            assertEquals(100_000L, saved.lastSuccessfulSync)
            assertEquals(3, migrated.openHelper.readableDatabase.version)
            assertNull(migrated.backgroundSyncDao().observeLatest().first())
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun dataStoreMigratesAndPersistsThemePreference() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("masterflow", 0).edit().putString("theme", "dark").commit()
        val preferences = ThemePreferences(context)
        assertEquals("dark", withTimeout(5_000) { preferences.theme.first() })
        preferences.setTheme("light")
        assertEquals("light", withTimeout(5_000) { ThemePreferences(context).theme.first() })
    }
}

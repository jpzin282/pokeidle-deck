mkdir -p app/src/main/java/com/pokeidle/deck/{data,session,automation,config,ui/theme} app/src/main/res/{values,raw} .github/workflows

cat << 'EOF' > settings.gradle.kts
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven.mozilla.org/maven2/")
    }
}
rootProject.name = "PokeIdleDeck"
include(":app")
EOF

cat << 'EOF' > build.gradle.kts
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    id("com.google.devtools.ksp") version "1.9.24-1.0.20" apply false
}
EOF

cat << 'EOF' > gradle.properties
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
EOF

cat << 'EOF' > app/build.gradle.kts
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}
android {
    namespace = "com.pokeidle.deck"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.pokeidle.deck"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.mozilla.geckoview:geckoview:130.0.20240913135334")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
EOF

cat << 'EOF' > app/proguard-rules.pro
-keep class org.mozilla.geckoview.** { *; }
-dontwarn org.mozilla.**
EOF

cat << 'EOF' > app/src/main/AndroidManifest.xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <application
        android:name=".DeckApp"
        android:allowBackup="false"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:usesCleartextTraffic="false"
        android:theme="@style/Theme.PokeIdleDeck">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|uiMode"
            android:windowSoftInputMode="adjustResize"
            android:theme="@style/Theme.PokeIdleDeck">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
EOF

cat << 'EOF' > app/src/main/res/values/strings.xml
<resources>
    <string name="app_name">PokeIdle Deck</string>
</resources>
EOF

cat << 'EOF' > app/src/main/res/values/themes.xml
<resources>
    <style name="Theme.PokeIdleDeck" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:windowBackground">@android:color/white</item>
    </style>
</resources>
EOF

cat << 'EOF' > app/src/main/res/raw/vote.js
(function () { return { ok: false, note: "placeholder" }; })();
EOF

cat << 'EOF' > app/src/main/res/raw/restock.js
(function () { return { ok: false, note: "placeholder" }; })();
EOF

cat << 'EOF' > app/src/main/res/raw/ultra.css
/* placeholder */
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/DeckApp.kt
package com.pokeidle.deck
import android.app.Application
import android.content.Context
import com.pokeidle.deck.automation.RemoteScriptRepository
import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.DeckDatabase
import com.pokeidle.deck.session.SessionManager
import org.mozilla.geckoview.GeckoRuntime
class DeckApp : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
class AppContainer(private val ctx: Context) {
    val db: DeckDatabase by lazy { DeckDatabase.get(ctx) }
    val runtime: GeckoRuntime by lazy { GeckoRuntime.create(ctx) }
    val scriptRepo: RemoteScriptRepository by lazy { RemoteScriptRepository(ctx) }
    val configApplier: ConfigApplier by lazy { ConfigApplier() }
    val sessionManager: SessionManager by lazy { SessionManager(runtime, configApplier) }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/MainActivity.kt
package com.pokeidle.deck
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pokeidle.deck.ui.DeckRoot
import com.pokeidle.deck.ui.DeckViewModel
import com.pokeidle.deck.ui.theme.PokeIdleDeckTheme
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DeckApp
        setContent {
            PokeIdleDeckTheme {
                val vm: DeckViewModel = viewModel(factory = DeckViewModel.factory(app.container))
                DeckRoot(vm = vm, sessionManager = app.container.sessionManager)
            }
        }
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/Account.kt
package com.pokeidle.deck.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isEnabled: Boolean = true
)
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/AccountConfig.kt
package com.pokeidle.deck.data
import androidx.room.ColumnInfo
import androidx.room.Entity
@Entity(tableName = "account_config", primaryKeys = ["accountId"])
data class AccountConfig(
    @ColumnInfo(name = "accountId") val accountId: Long,
    val restockBalls: Boolean = true,
    val restockRevives: Boolean = true,
    val restockPotions: Boolean = true,
    val minGold: Int = 1000,
    val ultraMode: Boolean = false,
    val reduceAnimations: Boolean = false,
    val zoomPercent: Int = 100,
    val voteEnabled: Boolean = true
)
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/OperationLog.kt
package com.pokeidle.deck.data
import androidx.room.Entity
import androidx.room.PrimaryKey
@Entity(tableName = "operation_log")
data class OperationLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val type: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/AccountDao.kt
package com.pokeidle.deck.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY id")
    fun observeAll(): Flow<List<Account>>
    @Query("SELECT * FROM accounts ORDER BY id")
    suspend fun all(): List<Account>
    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun byId(id: Long): Account?
    @Insert
    suspend fun insert(a: Account): Long
    @Update
    suspend fun update(a: Account)
    @Delete
    suspend fun delete(a: Account)
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/ConfigDao.kt
package com.pokeidle.deck.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao
interface ConfigDao {
    @Query("SELECT * FROM account_config WHERE accountId = :id")
    fun observe(id: Long): Flow<AccountConfig?>
    @Query("SELECT * FROM account_config WHERE accountId = :id")
    suspend fun get(id: Long): AccountConfig?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(c: AccountConfig)
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/LogDao.kt
package com.pokeidle.deck.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow
@Dao
interface LogDao {
    @Query("SELECT * FROM operation_log ORDER BY timestamp DESC LIMIT 500")
    fun observeRecent(): Flow<List<OperationLog>>
    @Insert
    suspend fun insert(log: OperationLog)
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/DeckDatabase.kt
package com.pokeidle.deck.data
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
@Database(entities = [Account::class, AccountConfig::class, OperationLog::class], version = 1, exportSchema = false)
abstract class DeckDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun configDao(): ConfigDao
    abstract fun logDao(): LogDao
    companion object {
        @Volatile private var INSTANCE: DeckDatabase? = null
        fun get(ctx: Context): DeckDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(ctx.applicationContext, DeckDatabase::class.java, "deck.db").fallbackToDestructiveMigration().build().also { INSTANCE = it }
        }
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/data/AccountRepository.kt
package com.pokeidle.deck.data
import kotlinx.coroutines.flow.Flow
class AccountRepository(private val db: DeckDatabase) {
    fun observeAccounts(): Flow<List<Account>> = db.accountDao().observeAll()
    suspend fun accountsOnce(): List<Account> = db.accountDao().all()
    fun observeConfig(accountId: Long): Flow<AccountConfig?> = db.configDao().observe(accountId)
    suspend fun create(label: String): Long {
        val id = db.accountDao().insert(Account(label = label))
        db.configDao().upsert(AccountConfig(accountId = id))
        return id
    }
    suspend fun rename(id: Long, label: String) {
        val acc = db.accountDao().byId(id) ?: return
        db.accountDao().update(acc.copy(label = label))
    }
    suspend fun delete(id: Long) {
        val acc = db.accountDao().byId(id) ?: return
        db.accountDao().delete(acc)
    }
    suspend fun config(id: Long): AccountConfig = db.configDao().get(id) ?: AccountConfig(accountId = id)
    suspend fun updateConfig(c: AccountConfig) = db.configDao().upsert(c)
    suspend fun resetConfig(accountId: Long) { db.configDao().upsert(AccountConfig(accountId = accountId)) }
    suspend fun log(accountId: Long, type: String, message: String) {
        db.logDao().insert(OperationLog(accountId = accountId, type = type, message = message))
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/session/SessionState.kt
package com.pokeidle.deck.session
sealed interface SessionState {
    data object Loaded : SessionState
    data object Suspended : SessionState
    data object Active : SessionState
    data class Error(val message: String) : SessionState
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/session/SessionManager.kt
package com.pokeidle.deck.session
import com.pokeidle.deck.config.ConfigApplier
import com.pokeidle.deck.data.AccountConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
class SessionManager(private val runtime: GeckoRuntime, private val configApplier: ConfigApplier) {
    private val sessions = mutableMapOf<Long, GeckoSession>()
    private val configs = mutableMapOf<Long, AccountConfig>()
    private val _states = MutableStateFlow<Map<Long, SessionState>>(emptyMap())
    val states: StateFlow<Map<Long, SessionState>> = _states.asStateFlow()
    @Synchronized
    fun setConfig(accountId: Long, config: AccountConfig) {
        configs[accountId] = config
        sessions[accountId]?.let { configApplier.apply(it, config) }
    }
    @Synchronized
    fun getOrCreate(accountId: Long): GeckoSession {
        sessions[accountId]?.let { return it }
        val settings = GeckoSessionSettings.Builder()
            .contextId("acct-$accountId")
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .suspendMediaWhenInactive(true)
            .build()
        val session = GeckoSession(settings)
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (success) configs[accountId]?.let { configApplier.apply(session, it) }
            }
        }
        session.open(runtime)
        sessions[accountId] = session
        _states.update { it + (accountId to SessionState.Suspended) }
        return session
    }
    @Synchronized fun activate(accountId: Long) { _states.update { it + (accountId to SessionState.Active) } }
    @Synchronized fun suspend(accountId: Long) { if (_states.value[accountId] is SessionState.Active) _states.update { it + (accountId to SessionState.Suspended) } }
    @Synchronized fun close(accountId: Long) { sessions.remove(accountId)?.close(); _states.update { it + (accountId to SessionState.Loaded) } }
    @Synchronized fun clearSessionData(accountId: Long) {
        val session = sessions[accountId] ?: return
        val js = "try{localStorage.clear();sessionStorage.clear();document.cookie.split(';').forEach(function(c){var e=c.indexOf('=');var n=e>-1?c.substr(0,e).trim():c.trim();document.cookie=n+'=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';});}catch(e){};"
        session.evaluateJS(js)
        session.reload()
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/config/ConfigApplier.kt
package com.pokeidle.deck.config
import com.pokeidle.deck.data.AccountConfig
import org.mozilla.geckoview.GeckoSession
class ConfigApplier {
    fun apply(session: GeckoSession, config: AccountConfig) {
        val css = buildCss(config)
        if (css.isNotBlank()) injectCss(session, css)
    }
    private fun buildCss(config: AccountConfig): String {
        val sb = StringBuilder()
        if (config.ultraMode) sb.append(ULTRA_CSS) else if (config.reduceAnimations) sb.append(REDUCE_MOTION_CSS)
        val z = config.zoomPercent.coerceIn(50, 200)
        if (z != 100) sb.append("html { zoom: ").append(z / 100.0).append(" !important; }\n")
        return sb.toString()
    }
    private fun injectCss(session: GeckoSession, css: String) {
        val js = "(function(){var id='__deck_style__';var el=document.getElementById(id);if(!el){el=document.createElement('style');el.id=id;(document.head||document.documentElement).appendChild(el);}el.textContent=${jsString(css)};return true;})();"
        session.evaluateJS(js)
    }
    private fun jsString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n") + "\""
    companion object {
        private val REDUCE_MOTION_CSS = "*, *::before, *::after { animation-duration: 0.001ms !important; animation-iteration-count: 1 !important; transition-duration: 0.001ms !important; scroll-behavior: auto !important; }\n"
        private val ULTRA_CSS = "*, *::before, *::after { animation: none !important; transition: none !important; box-shadow: none !important; text-shadow: none !important; filter: none !important; backdrop-filter: none !important; } video, .ad, .ads, [class*=\"banner\"], [id*=\"banner\"] { display: none !important; }\n"
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/automation/ScriptUpdateStatus.kt
package com.pokeidle.deck.automation
sealed interface ScriptUpdateStatus {
    data object Idle : ScriptUpdateStatus
    data object Checking : ScriptUpdateStatus
    data class Updated(val version: String) : ScriptUpdateStatus
    data class UpToDate(val version: String) : ScriptUpdateStatus
    data class Failed(val message: String) : ScriptUpdateStatus
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/automation/RemoteScriptRepository.kt
package com.pokeidle.deck.automation
import android.content.Context
import com.pokeidle.deck.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
class RemoteScriptRepository(private val ctx: Context) {
    private val manifestUrl = "https://example.com/pokeidle-deck/manifest.json"
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val dir = File(ctx.filesDir, "scripts").apply { mkdirs() }
    private val manifestFile = File(dir, "manifest.json")
    suspend fun refreshIfNewer(): ScriptUpdateStatus = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(manifestUrl).get().build()
            val body = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext ScriptUpdateStatus.Failed("HTTP ${resp.code}")
                resp.body?.string() ?: return@withContext ScriptUpdateStatus.Failed("empty manifest")
            }
            val remote = JSONObject(body)
            val remoteVersion = remote.optString("version", "0")
            if (localVersion() == remoteVersion) return@withContext ScriptUpdateStatus.UpToDate(remoteVersion)
            val scripts = remote.optJSONObject("scripts") ?: JSONObject()
            val keys = scripts.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val meta = scripts.getJSONObject(name)
                val ok = downloadVerified(meta.getString("url"), meta.getString("sha256").lowercase(), name)
                if (!ok) return@withContext ScriptUpdateStatus.Failed("hash mismatch: $name")
            }
            manifestFile.writeText(body)
            ScriptUpdateStatus.Updated(remoteVersion)
        } catch (e: Exception) { ScriptUpdateStatus.Failed(e.message ?: e.javaClass.simpleName) }
    }
    private fun localVersion(): String? = try { if (manifestFile.exists()) JSONObject(manifestFile.readText()).optString("version") else null } catch (_: Exception) { null }
    private fun downloadVerified(url: String, expectedSha256: String, targetName: String): Boolean {
        val req = Request.Builder().url(url).get().build()
        val bytes = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            resp.body?.bytes() ?: return false
        }
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != expectedSha256) return false
        File(dir, targetName).writeBytes(bytes)
        return true
    }
    fun read(name: String): String {
        val remote = File(dir, name)
        if (remote.exists() && remote.length() > 0) return try { remote.readText() } catch (_: Exception) { bundled(name) }
        return bundled(name)
    }
    private fun bundled(name: String): String {
        val resId = when (name) { "vote.js" -> R.raw.vote; "restock.js" -> R.raw.restock; "ultra.css" -> R.raw.ultra; else -> return "" }
        return ctx.resources.openRawResource(resId).bufferedReader().use { it.readText() }
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/theme/PokeIdleDeckTheme.kt
package com.pokeidle.deck.ui.theme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
@Composable
fun PokeIdleDeckTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (darkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = scheme, content = content)
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/DeckViewModel.kt
package com.pokeidle.deck.ui
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pokeidle.deck.AppContainer
import com.pokeidle.deck.automation.RemoteScriptRepository
import com.pokeidle.deck.automation.ScriptUpdateStatus
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.data.AccountRepository
import com.pokeidle.deck.session.SessionManager
import com.pokeidle.deck.session.SessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
@OptIn(ExperimentalCoroutinesApi::class)
class DeckViewModel(private val repo: AccountRepository, val sessionManager: SessionManager, private val scriptRepo: RemoteScriptRepository) : ViewModel() {
    val accounts: StateFlow<List<Account>> = repo.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sessionStates: StateFlow<Map<Long, SessionState>> = sessionManager.states
    private val _focused = MutableStateFlow<Long?>(null)
    val focused: StateFlow<Long?> = _focused.asStateFlow()
    private val _settingsFor = MutableStateFlow<Long?>(null)
    val settingsFor: StateFlow<Long?> = _settingsFor.asStateFlow()
    val focusedConfig: StateFlow<AccountConfig?> = _focused.flatMapLatest { id -> if (id == null) flowOf(null) else repo.observeConfig(id) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val settingsConfig: StateFlow<AccountConfig?> = _settingsFor.flatMapLatest { id -> if (id == null) flowOf(null) else repo.observeConfig(id) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _scriptStatus = MutableStateFlow<ScriptUpdateStatus>(ScriptUpdateStatus.Idle)
    val scriptStatus: StateFlow<ScriptUpdateStatus> = _scriptStatus.asStateFlow()
    init {
        viewModelScope.launch { if (repo.accountsOnce().isEmpty()) repeat(4) { i -> repo.create(label = "Conta ${i + 1}") } }
        viewModelScope.launch { _scriptStatus.value = ScriptUpdateStatus.Checking; _scriptStatus.value = scriptRepo.refreshIfNewer() }
    }
    fun focus(accountId: Long) = viewModelScope.launch { repo.config(accountId).let { sessionManager.setConfig(accountId, it) }; _focused.value = accountId; sessionManager.activate(accountId) }
    fun unfocus() { _focused.value?.let { sessionManager.suspend(it) }; _focused.value = null }
    fun openSettings(accountId: Long) { _settingsFor.value = accountId }
    fun closeSettings() { _settingsFor.value = null }
    fun rename(accountId: Long, newLabel: String) = viewModelScope.launch { repo.rename(accountId, newLabel) }
    fun saveConfig(config: AccountConfig) = viewModelScope.launch { repo.updateConfig(config); sessionManager.setConfig(config.accountId, config); repo.log(config.accountId, "config_update", "Configuração atualizada") }
    fun deleteAccount(accountId: Long) = viewModelScope.launch { sessionManager.close(accountId); repo.delete(accountId); repo.log(accountId, "delete", "Conta excluída") }
    fun clearAccountData(accountId: Long) = viewModelScope.launch { sessionManager.clearSessionData(accountId); repo.resetConfig(accountId); repo.log(accountId, "clear_data", "Dados da conta limpos") }
    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory { initializer { DeckViewModel(AccountRepository(container.db), container.sessionManager, container.scriptRepo) } }
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/DeckRoot.kt
package com.pokeidle.deck.ui
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pokeidle.deck.session.SessionManager
@Composable
fun DeckRoot(vm: DeckViewModel, sessionManager: SessionManager) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val states by vm.sessionStates.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val settingsFor by vm.settingsFor.collectAsStateWithLifecycle()
    val focusedConfig by vm.focusedConfig.collectAsStateWithLifecycle()
    val settingsConfig by vm.settingsConfig.collectAsStateWithLifecycle()
    val focusedAccount = focused?.let { id -> accounts.find { it.id == id } }
    val settingsAccount = settingsFor?.let { id -> accounts.find { it.id == id } }
    when {
        settingsAccount != null && settingsConfig != null -> SettingsScreen(settingsAccount, settingsConfig!!, { vm.saveConfig(it) }, { vm.closeSettings() }, { vm.clearAccountData(settingsAccount.id) })
        focusedAccount != null -> AccountFocusScreen(focusedAccount, focusedConfig, sessionManager) { vm.unfocus() }
        else -> DeckScreen(accounts, states, { vm.focus(it) }, { vm.openSettings(it) }, { id, name -> vm.rename(id, name) }, { vm.deleteAccount(it) })
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/DeckScreen.kt
package com.pokeidle.deck.ui
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.session.SessionState
@Composable
fun DeckScreen(accounts: List<Account>, states: Map<Long, SessionState>, onFocus: (Long) -> Unit, onSettings: (Long) -> Unit, onRename: (Long, String) -> Unit, onDelete: (Long) -> Unit) {
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        for (row in 0 until 2) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                for (col in 0 until 2) {
                    val acc = accounts.getOrNull(row * 2 + col)
                    Box(Modifier.weight(1f).fillMaxHeight().padding(4.dp)) {
                        if (acc != null) AccountTile(acc, states[acc.id], { onFocus(acc.id) }, { onSettings(acc.id) }, { onRename(acc.id, it) }, { onDelete(acc.id) })
                    }
                }
            }
        }
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/AccountTile.kt
package com.pokeidle.deck.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.session.SessionState
@Composable
fun AccountTile(account: Account, state: SessionState?, onFocus: () -> Unit, onSettings: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(account.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Ajustes") }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Renomear") }, onClick = { menuOpen = false; renameOpen = true })
                        DropdownMenuItem(text = { Text("Excluir") }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(text = when (state) { is SessionState.Active -> "Ativa"; is SessionState.Suspended -> "Suspensa"; is SessionState.Error -> "Erro: ${state.message}"; else -> "Carregada" }, style = MaterialTheme.typography.bodySmall, color = when (state) { is SessionState.Active -> MaterialTheme.colorScheme.primary; is SessionState.Error -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant })
            Spacer(Modifier.weight(1f))
            Button(onClick = onFocus, modifier = Modifier.fillMaxWidth()) { Text("Abrir") }
        }
    }
    if (renameOpen) {
        var text by remember(account.id) { mutableStateOf(account.label) }
        AlertDialog(onDismissRequest = { renameOpen = false }, title = { Text("Renomear conta") }, text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) }, confirmButton = { TextButton(onClick = { renameOpen = false; onRename(text.trim().ifBlank { account.label }) }) { Text("Salvar") } }, dismissButton = { TextButton(onClick = { renameOpen = false }) { Text("Cancelar") } })
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/AccountFocusScreen.kt
package com.pokeidle.deck.ui
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.session.SessionManager
import org.mozilla.geckoview.GeckoView
@Composable
fun AccountFocusScreen(account: Account, config: AccountConfig?, sessionManager: SessionManager, onBack: () -> Unit) {
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }
    LaunchedEffect(account.id, config) { config?.let { sessionManager.setConfig(account.id, it) } }
    DisposableEffect(account.id) { sessionManager.activate(account.id); onDispose { sessionManager.suspend(account.id) } }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") }
            Text(account.label, style = MaterialTheme.typography.titleMedium)
        }
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx -> GeckoView(ctx).apply { setSession(session); if (session.sessionState?.url.isNullOrBlank()) session.loadUri("https://pokeidle.io/") } })
    }
}
EOF

cat << 'EOF' > app/src/main/java/com/pokeidle/deck/ui/SettingsScreen.kt
package com.pokeidle.deck.ui
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(account: Account, config: AccountConfig, onSave: (AccountConfig) -> Unit, onBack: () -> Unit, onClearData: () -> Unit) {
    var draft by remember(config) { mutableStateOf(config) }
    var confirmClear by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { Text("Ajustes — ${account.label}") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") } }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            SectionHeader("Recompra automática")
            SwitchRow("Pokébolas", draft.restockBalls) { draft = draft.copy(restockBalls = it) }
            SwitchRow("Revives", draft.restockRevives) { draft = draft.copy(restockRevives = it) }
            SwitchRow("Poções", draft.restockPotions) { draft = draft.copy(restockPotions = it) }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = draft.minGold.toString(), onValueChange = { txt -> txt.toIntOrNull()?.let { v -> draft = draft.copy(minGold = v.coerceAtLeast(0)) } }, label = { Text("Ouro mínimo") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            SectionHeader("Desempenho")
            SwitchRow("Modo ULTRA", draft.ultraMode) { draft = draft.copy(ultraMode = it) }
            SwitchRow("Reduzir animações", draft.reduceAnimations) { draft = draft.copy(reduceAnimations = it) }
            Spacer(Modifier.height(24.dp))
            SectionHeader("Visualização")
            Text("Zoom: ${draft.zoomPercent}%", style = MaterialTheme.typography.bodyMedium)
            Slider(value = draft.zoomPercent.toFloat(), onValueChange = { draft = draft.copy(zoomPercent = it.toInt()) }, valueRange = 50f..150f, steps = 19, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            SectionHeader("Votação")
            SwitchRow("Habilitar voto no IdleHub", draft.voteEnabled) { draft = draft.copy(voteEnabled = it) }
            Spacer(Modifier.height(32.dp))
            Button(onClick = { onSave(draft); onBack() }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Limpar dados da conta") }
        }
    }
    if (confirmClear) {
        AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Limpar dados?") }, text = { Text("Cookies e configurações desta conta serão apagados.") }, confirmButton = { TextButton(onClick = { confirmClear = false; onClearData(); onBack() }) { Text("Limpar") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } })
    }
}
@Composable private fun SectionHeader(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp))
@Composable private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
EOF

package com.acessolivre.launcher

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Home, AppsList, Settings }

class MainActivity : ComponentActivity() {

    private lateinit var dataStore: DataStoreManager
    private var appCache: List<AppInfo>? = null

    private var _accState = mutableStateOf(AccessibilityState())
    val accState: State<AccessibilityState> = _accState

    private lateinit var accessibilityObserver: ContentObserver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dataStore = DataStoreManager(this)
        setupAccessibilityMonitoring()
        setContent { AcessoLivreMain() }
    }

    private fun setupAccessibilityMonitoring() {
        val handler = Handler(Looper.getMainLooper())
        accessibilityObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) { updateAccessibilityState() }
        }
        contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, accessibilityObserver)
        contentResolver.registerContentObserver(Settings.System.getUriFor("font_scale"), false, accessibilityObserver)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor("accessibility_display_inversion_enabled"), false, accessibilityObserver)
        updateAccessibilityState()
    }

    private fun updateAccessibilityState() {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val isTalkBackEnabled = am.isEnabled && am.isTouchExplorationEnabled
        val fontScale = resources.configuration.fontScale
        val animScale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f)
        _accState.value = AccessibilityState(fontScale, isTalkBackEnabled, animScale > 0, true)
    }

    override fun onDestroy() {
        super.onDestroy()
        contentResolver.unregisterContentObserver(accessibilityObserver)
        appCache = null
    }

    @Composable
    fun AcessoLivreMain() {
        val context = this
        val currentAccState by accState

        // --- DATASTORES STATES ---
        val themeName by dataStore.themeNameFlow.collectAsStateWithLifecycle(initialValue = null)
        val manualContacts by dataStore.allManualContactsFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
        val homeApps by dataStore.allHomeAppsFlow.collectAsStateWithLifecycle(initialValue = emptyMap())

        var currentTheme by remember { mutableStateOf(HighContrastPresets.CyberYellow) }
        var currentScreen by remember { mutableStateOf(Screen.Home) }
        var isEditing by remember { mutableStateOf(false) }
        var installedApps by remember { mutableStateOf(emptyList<AppInfo>()) }
        var pendingSlot by remember { mutableStateOf(-1) }

        // Sync local theme state with DataStore
        LaunchedEffect(themeName) {
            themeName?.let { name ->
                val theme = when(name) {
                    "CyberYellow" -> HighContrastPresets.CyberYellow
                    "StarkWhite" -> HighContrastPresets.StarkWhite
                    "NeonGreen" -> HighContrastPresets.NeonGreen
                    "ElectricCyan" -> HighContrastPresets.ElectricCyan
                    "SafetyOrange" -> HighContrastPresets.SafetyOrange
                    "CyberMagenta" -> HighContrastPresets.CyberMagenta
                    "ElectricViolet" -> HighContrastPresets.ElectricViolet
                    "SafetyRed" -> HighContrastPresets.SafetyRed
                    "ModoLimpo" -> HighContrastPresets.ModoLimpo
                    else -> HighContrastPresets.CyberYellow
                }
                currentTheme = theme
            }
        }

        // MANIFESTO DE PERMISSÕES GLOBAIS (ESTRITO: TELEFONE E CONTATOS)
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { perms ->
            val allGranted = perms.values.all { it }
            if (!allGranted) Toast.makeText(context, "Permissões de Telefone e Contatos são necessárias.", Toast.LENGTH_SHORT).show()
        }

        // PICKER DE CONTATOS NATIVO COM EXTRAÇÃO CORRETA
        val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
            uri?.let {
                lifecycleScope.launch(Dispatchers.IO) {
                    val contact = getContactDetails(it)
                    if (contact != null && pendingSlot != -1) {
                        dataStore.saveContact(pendingSlot, contact.name, contact.number)
                    }
                }
            }
        }

        LaunchedEffect(Unit) {
            permissionLauncher.launch(arrayOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.WRITE_CONTACTS
            ))
            lifecycleScope.launch(Dispatchers.IO) {
                if (appCache == null) appCache = getInstalledApps(context)
                withContext(Dispatchers.Main) {
                    installedApps = appCache!!
                }
            }
        }

        BackHandler(currentScreen != Screen.Home || isEditing) {
            if (currentScreen != Screen.Home) currentScreen = Screen.Home
            else isEditing = false
        }

        HighContrastThemeProvider(colors = currentTheme) {
            Crossfade(targetState = currentScreen, label = "Navigation") { screen ->
                when (screen) {
                    Screen.Home -> NeoAccessHomeScreen(
                        manualContacts = manualContacts,
                        favoriteApps = homeApps,
                        isEditing = isEditing,
                        onCallClick = { num -> makeCall(num) },
                        onWhatsAppClick = { num -> openWhatsApp(num) },
                        onAppClick = { idx, pkg -> if (pkg == null) { pendingSlot = idx; currentScreen = Screen.AppsList } else { launchApp(pkg) } },
                        onContactClick = { idx -> pendingSlot = idx; contactPicker.launch(null) },
                        onRemoveFavorite = { idx -> lifecycleScope.launch { dataStore.removeApp(idx) } },
                        onRemoveContact = { idx -> lifecycleScope.launch { dataStore.removeContact(idx) } },
                        onSwapContacts = { from, to -> lifecycleScope.launch { dataStore.swapContacts(from, to) } },
                        onSwapApps = { from, to -> lifecycleScope.launch { dataStore.swapApps(from, to) } },
                        onCameraClick = { launchApp("com.sec.android.app.camera") },
                        onAccessibilityClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onNavigateToApps = { currentScreen = Screen.AppsList },
                        onNavigateToSettings = { currentScreen = Screen.Settings },
                        onToggleEdit = { isEditing = !isEditing },
                        context = context
                    )
                    Screen.AppsList -> AppsListScreen(
                        installedApps = installedApps,
                        onAppSelect = { app ->
                            if (pendingSlot != -1) {
                                lifecycleScope.launch {
                                    dataStore.saveApp(pendingSlot, app.packageName, app.name)
                                    currentScreen = Screen.Home
                                    pendingSlot = -1
                                }
                            } else {
                                launchApp(app.packageName)
                            }
                        },
                        onBack = { currentScreen = Screen.Home }
                    )
                    Screen.Settings -> SettingsScreen(
                        currentTheme = currentTheme,
                        onThemeChange = { theme ->
                            val name = when(theme) {
                                HighContrastPresets.CyberYellow -> "CyberYellow"
                                HighContrastPresets.StarkWhite -> "StarkWhite"
                                HighContrastPresets.NeonGreen -> "NeonGreen"
                                HighContrastPresets.ElectricCyan -> "ElectricCyan"
                                HighContrastPresets.SafetyOrange -> "SafetyOrange"
                                HighContrastPresets.CyberMagenta -> "CyberMagenta"
                                HighContrastPresets.ElectricViolet -> "ElectricViolet"
                                HighContrastPresets.SafetyRed -> "SafetyRed"
                                HighContrastPresets.ModoLimpo -> "ModoLimpo"
                                else -> "CyberYellow"
                            }
                            lifecycleScope.launch { dataStore.saveThemeName(name) }
                        },
                        onBack = { currentScreen = Screen.Home }
                    )
                }
            }
        }
    }

    private fun getInstalledApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val targetSize = 128 // OTIMIZAÇÃO: Tamanho ideal para cards 1:1 economizando RAM
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map {
                val drawable = it.loadIcon(pm)
                val bmp = drawable.toBitmap()
                val scaledBmp = android.graphics.Bitmap.createScaledBitmap(bmp, targetSize, targetSize, true)
                val iconBitmap = scaledBmp.asImageBitmap()
                AppInfo(it.loadLabel(pm).toString(), it.packageName, iconBitmap)
            }
            .sortedBy { it.name }
    }

    private fun launchApp(pkg: String) {
        try {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) startActivity(intent)
        } catch (e: Exception) { Toast.makeText(this, "App não encontrado", Toast.LENGTH_SHORT).show() }
    }

    private fun makeCall(num: String) {
        try {
            val intent = if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
                Intent(Intent.ACTION_CALL, Uri.parse("tel:$num"))
            else
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num"))
            startActivity(intent)
        } catch (e: Exception) { Toast.makeText(this, "Erro", Toast.LENGTH_SHORT).show() }
    }

    private fun openWhatsApp(num: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$num"))
            startActivity(intent)
        } catch (e: Exception) { Toast.makeText(this, "WhatsApp não instalado", Toast.LENGTH_SHORT).show() }
    }

    private fun getContactDetails(uri: Uri): ManualContact? {
        var name: String? = null
        var number: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)

                if (idIdx != -1 && nameIdx != -1) {
                    val id = cursor.getString(idIdx)
                    name = cursor.getString(nameIdx)

                    // Busca o telefone pelo ID do contato
                    contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        null,
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(id),
                        null
                    )?.use { phoneCursor ->
                        if (phoneCursor.moveToFirst()) {
                            val numIdx = phoneCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            if (numIdx != -1) number = phoneCursor.getString(numIdx)
                        }
                    }
                }
            }
        }
        return if (name != null && number != null) ManualContact(name!!, number!!) else null
    }

    class MainViewModel(private val dataStore: DataStoreManager, private val pm: PackageManager) : ViewModel() {
        val themeName = dataStore.themeNameFlow
        val manualContacts = dataStore.allManualContactsFlow
        val homeApps = dataStore.allHomeAppsFlow

        private val _installedApps = MutableStateFlow<List<AppInfo>>(emptyList())
        val installedApps = _installedApps.asStateFlow()

        fun loadApps(context: Context) {
            viewModelScope.launch(Dispatchers.IO) {
                val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                    .map {
                        val icon = getIcon(context, it.packageName)
                        AppInfo(it.loadLabel(pm).toString(), it.packageName, icon)
                    }
                _installedApps.value = apps
            }
        }
    }

}
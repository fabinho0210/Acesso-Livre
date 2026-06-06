package com.acessolivre.launcher

import android.Manifest
import android.content.Context
import android.content.Intent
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.content.ContextCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil.ImageLoader
import coil.ImageLoaderFactory

enum class Screen { Home, AppsList, VisualConfig, EditContact, EmergencyConfig }

class MainActivity : ComponentActivity() {

    private lateinit var dataStore: DataStoreManager
    private var appCache: List<AppInfo>? = null

    private var _accState = mutableStateOf(AccessibilityState())
    val accState: State<AccessibilityState> = _accState

    private lateinit var accessibilityObserver: ContentObserver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dataStore = DataStoreManager(this)
        
        // Inicializa o observer mas não registra ainda
        val handler = Handler(Looper.getMainLooper())
        accessibilityObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) { updateAccessibilityState() }
        }
        
        // Pré-carregamento apenas se necessário
        if (appCache == null) {
            lifecycleScope.launch(Dispatchers.IO) {
                appCache = getInstalledApps(this@MainActivity)
            }
        }
        
        setContent { AcessoLivreMain() }
    }

    override fun onStart() {
        super.onStart()
        // Registra observers apenas quando visível para evitar wakelocks
        contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, accessibilityObserver)
        contentResolver.registerContentObserver(Settings.System.getUriFor("font_scale"), false, accessibilityObserver)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor("accessibility_display_inversion_enabled"), false, accessibilityObserver)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor("high_text_contrast_enabled"), false, accessibilityObserver)
        updateAccessibilityState()
    }

    override fun onStop() {
        super.onStop()
        // Blindagem de bateria: Remove monitoramento em background
        contentResolver.unregisterContentObserver(accessibilityObserver)
    }

    private fun updateAccessibilityState() {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val isTalkBackEnabled = am.isEnabled && am.isTouchExplorationEnabled
        val fontScale = resources.configuration.fontScale
        val animScale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f)
        val highContrastText = Settings.Secure.getInt(contentResolver, "high_text_contrast_enabled", 0) == 1
        val inversionEnabled = Settings.Secure.getInt(contentResolver, "accessibility_display_inversion_enabled", 0) == 1
        
        _accState.value = AccessibilityState(fontScale, isTalkBackEnabled, animScale > 0, highContrastText || inversionEnabled)
    }

    override fun onDestroy() {
        super.onDestroy()
        appCache = null
    }

    @Composable
    fun AcessoLivreMain() {
        val context = this
        val currentAccState by accState

        val animationSpec = remember(currentAccState.animationsEnabled) {
            // ANIMAÇÕES SUAVES DE TRANSIÇÃO (ENGINE V21 - ALIVE UI)
            if (currentAccState.animationsEnabled) {
                tween<Float>(durationMillis = 400, easing = FastOutSlowInEasing)
            } else {
                snap<Float>()
            }
        }

        // --- DATASTORES STATES ---
        val themeName by dataStore.themeNameFlow.collectAsStateWithLifecycle(initialValue = null)
        val manualContacts by dataStore.allManualContactsFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
        val homeApps by dataStore.allHomeAppsFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
        val emergencyContacts by dataStore.allEmergencyContactsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

        var currentTheme by remember { mutableStateOf(AppTheme.Amarelo) }
        
        // OTIMIZAÇÃO CPU: derivedStateOf evita recomposição se o valor final do tema não mudar
        val effectiveTheme by remember(currentAccState.highContrastEnabled, currentTheme) {
            derivedStateOf {
                if (currentAccState.highContrastEnabled) AppTheme.Branco else currentTheme
            }
        }
        
        var currentScreen by remember { mutableStateOf(Screen.Home) }
        var isEditing by remember { mutableStateOf(false) }
        var installedApps by remember { mutableStateOf(emptyList<AppInfo>()) }
        var pendingSlot by remember { mutableIntStateOf(-1) }
        var showErrorDialog by remember { mutableStateOf(false) }
        var showEmergencySentDialog by remember { mutableStateOf(false) }
        var showRationaleDialog by remember { mutableStateOf(false) }
        var showPrivacyDialog by remember { mutableStateOf(false) }

        // Sync local theme state with DataStore
        LaunchedEffect(themeName) {
            themeName?.let { name ->
                val theme = when(name) {
                    "Amarelo" -> AppTheme.Amarelo
                    "Branco" -> AppTheme.Branco
                    "Ambar" -> AppTheme.Ambar
                    "Verde" -> AppTheme.Verde
                    "Ciano" -> AppTheme.Ciano
                    "FORCE_LIGHT" -> AppTheme.FORCE_LIGHT
                    "FORCE_DARK" -> AppTheme.FORCE_DARK
                    "SYSTEM_DEFAULT" -> AppTheme.SYSTEM_DEFAULT
                    else -> AppTheme.SYSTEM_DEFAULT
                }
                currentTheme = theme
            }
        }

        // MANIFESTO DE PERMISSÕES GLOBAIS (ESTRITO: TELEFONE E CONTATOS)
        val msgPermsRequired = stringResource(R.string.toast_perms_required)
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { perms ->
            val allGranted = perms.values.all { it }
            if (!allGranted) Toast.makeText(context, msgPermsRequired, Toast.LENGTH_SHORT).show()
        }

        // PICKER DE CONTATOS NATIVO COM EXTRAÇÃO CORRETA
        val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
            uri?.let {
                lifecycleScope.launch(Dispatchers.IO) {
                    val contact = getContactDetails(it)
                    if (contact != null && pendingSlot != -1) {
                        dataStore.saveContact(pendingSlot, contact.name, contact.number, contact.photoUri)
                    }
                }
            }
        }

        // PICKER DE CONTATOS DE EMERGÊNCIA
        val emergencyContactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
            uri?.let {
                lifecycleScope.launch(Dispatchers.IO) {
                    val contact = getContactDetails(it)
                    if (contact != null && pendingSlot != -1) {
                        dataStore.saveEmergencyContact(pendingSlot, contact.name, contact.number)
                    }
                }
            }
        }

        LaunchedEffect(Unit) {
            // VERIFICA SE AS PERMISSÕES JÁ FORAM CONCEDIDAS
            val requiredPerms = arrayOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.WRITE_CONTACTS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            val allGranted = requiredPerms.all { 
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED 
            }

            if (!allGranted) {
                showRationaleDialog = true
            }

            // INICIALIZAÇÃO DE DEFAULTS DA HOME (V16.4)
            val dialerPkg = packageManager.resolveActivity(Intent(Intent.ACTION_DIAL), 0)?.activityInfo?.packageName ?: "com.google.android.dialer"
            val contactsPkg = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_CONTACTS) }, 0)?.activityInfo?.packageName ?: "com.google.android.contacts"
            
            val defaults = mapOf(
                0 to (dialerPkg to getString(R.string.label_phone)),
                1 to ("com.whatsapp" to getString(R.string.label_whatsapp)),
                2 to (contactsPkg to getString(R.string.label_contacts)),
                3 to ("com.facebook.katana" to getString(R.string.label_facebook)),
                4 to (SOS_PKG to getString(R.string.label_sos)),
                5 to ("com.android.chrome" to getString(R.string.label_chrome))
            )
            dataStore.initializeHomeDefaults(defaults)

            // OTIMIZAÇÃO V17: Garantir que a UI receba o cache pré-carregado
            if (installedApps.isEmpty()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val apps = appCache ?: getInstalledApps(context)
                    withContext(Dispatchers.Main) {
                        installedApps = apps
                    }
                }
            }
        }

        BackHandler(currentScreen != Screen.Home || isEditing) {
            if (currentScreen != Screen.Home) currentScreen = Screen.Home
            else isEditing = false
        }

        // --- OTIMIZAÇÃO: MEMORIZAÇÃO DE LAMBDAS DE NAVEGAÇÃO E AÇÃO (Engine V18) ---
        val onCallClick = remember { { num: String -> if (!makeCall(num)) showErrorDialog = true } }
        val onWhatsAppClick = remember { { num: String -> if (!openWhatsApp(num)) showErrorDialog = true } }
        val onAppClick = remember(isEditing) { { idx: Int, pkg: String? -> 
            if (isEditing || pkg == null) {
                pendingSlot = idx; currentScreen = Screen.AppsList 
            } else { 
                if (!launchApp(pkg)) showErrorDialog = true 
            } 
        } }
        val onContactClick = remember(isEditing, contactPicker) { 
            { idx: Int -> 
                pendingSlot = idx
                if (isEditing) {
                    currentScreen = Screen.EditContact 
                } else {
                    contactPicker.launch(null) 
                }
            } 
        }
        val onRemoveFavorite = remember { { idx: Int -> lifecycleScope.launch { dataStore.removeApp(idx) }; Unit } }
        val onRemoveContact = remember { { idx: Int -> lifecycleScope.launch { dataStore.removeContact(idx) }; Unit } }
        val onSwapContacts = remember { { from: Int, to: Int, defFrom: ManualContact?, defTo: ManualContact? -> 
            lifecycleScope.launch { dataStore.swapContacts(from, to, defFrom, defTo) }; Unit 
        } }
        val onSwapApps = remember { { from: Int, to: Int, defFrom: Pair<String, String>?, defTo: Pair<String, String>? -> 
            lifecycleScope.launch { dataStore.swapApps(from, to, defFrom, defTo) }; Unit
        } }
        val onCameraClick = remember { { if (!launchApp("com.sec.android.app.camera")) showErrorDialog = true } }
        val onAccessibilityClick = remember { { 
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                showErrorDialog = true
            }
        } }
        val onNavigateToApps = remember { { currentScreen = Screen.AppsList } }
        val onNavigateToSettings = remember { { currentScreen = Screen.VisualConfig } }
        val onNavigateToEmergency = remember { { currentScreen = Screen.EmergencyConfig } }
        val onToggleEdit = remember { { isEditing = !isEditing } }
        
        val emergencyManager = remember { EmergencyManager(context) }
        val onEmergencyTriggered = remember(emergencyContacts, emergencyContactPicker) {
            {
                if (emergencyContacts.isEmpty()) {
                    Toast.makeText(context, "CADASTRE UM CONTATO DE EMERGÊNCIA PRIMEIRO", Toast.LENGTH_LONG).show()
                    pendingSlot = 0
                    emergencyContactPicker.launch(null)
                } else {
                    lifecycleScope.launch {
                        // Protocolo de Emergência V16: SMS com Localização + Chamada Automática
                        val success = emergencyManager.sendEmergencyAlert(emergencyContacts)
                        
                        // Dispara a chamada para o primeiro contato de emergência configurado
                        emergencyContacts.firstOrNull()?.let { contact ->
                            makeCall(contact.number)
                        }

                        if (success) {
                            showEmergencySentDialog = true
                        } else {
                            showErrorDialog = true
                        }
                    }
                }
                Unit
            }
        }

        AcessoLivreTheme(theme = effectiveTheme, accessibilityState = currentAccState) {
            val theme = LocalHighContrastColors.current

            if (showErrorDialog) {
                AppErrorDialog(onDismiss = { showErrorDialog = false; currentScreen = Screen.Home })
            }

            if (showEmergencySentDialog) {
                AlertDialog(
                    onDismissRequest = { showEmergencySentDialog = false },
                    containerColor = theme.backgroundColor,
                    modifier = Modifier.border(4.dp, theme.borderColor, RoundedCornerShape(28.dp)),
                    title = { AutoScaleText(stringResource(R.string.msg_emergency_sent), color = theme.mainColor) },
                    confirmButton = {
                        BotaoAcessivel(label = "OK", icon = Icons.Outlined.CheckCircle, onClick = { showEmergencySentDialog = false })
                    }
                )
            }

            if (showRationaleDialog) {
                AlertDialog(
                    onDismissRequest = { },
                    containerColor = theme.backgroundColor,
                    modifier = Modifier.border(4.dp, theme.borderColor, RoundedCornerShape(28.dp)),
                    title = { AutoScaleText(stringResource(R.string.title_permissions_rationale), color = theme.mainColor) },
                    text = { AutoScaleText(stringResource(R.string.msg_permissions_rationale), color = theme.mainColor, baseFontSize = 16) },
                    confirmButton = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            BotaoAcessivel(
                                label = stringResource(R.string.btn_understand), 
                                icon = Icons.Outlined.CheckCircle, 
                                onClick = { 
                                    showRationaleDialog = false
                                    permissionLauncher.launch(arrayOf(
                                        Manifest.permission.CALL_PHONE,
                                        Manifest.permission.READ_CONTACTS,
                                        Manifest.permission.WRITE_CONTACTS,
                                        Manifest.permission.SEND_SMS,
                                        Manifest.permission.ACCESS_FINE_LOCATION
                                    ))
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { showPrivacyDialog = true }) {
                                AutoScaleText(stringResource(R.string.label_view_privacy), color = theme.mainColor, baseFontSize = 14)
                            }
                        }
                    }
                )
            }

            if (showPrivacyDialog) {
                AlertDialog(
                    onDismissRequest = { showPrivacyDialog = false },
                    containerColor = theme.backgroundColor,
                    modifier = Modifier.border(4.dp, theme.borderColor, RoundedCornerShape(28.dp)),
                    title = { AutoScaleText(stringResource(R.string.title_privacy_policy), color = theme.mainColor) },
                    text = { AutoScaleText(stringResource(R.string.msg_privacy_policy), color = theme.mainColor, baseFontSize = 16) },
                    confirmButton = {
                        BotaoAcessivel(label = stringResource(R.string.btn_close), icon = Icons.Outlined.Close, onClick = { showPrivacyDialog = false })
                    }
                )
            }

            // SOM DE TRANSIÇÃO DE TELA (REMOVIDO PARA EVITAR DUPLICIDADE)
            LaunchedEffect(currentScreen) {
                // Deixamos o sistema gerenciar o som nativo
            }

            Crossfade(targetState = currentScreen, animationSpec = animationSpec, label = "Navigation") { screen ->
                when (screen) {
                    Screen.Home -> NeoAccessHomeScreen(
                        manualContacts = manualContacts,
                        favoriteApps = homeApps,
                        isEditing = isEditing,
                        onCallClick = onCallClick,
                        onWhatsAppClick = onWhatsAppClick,
                        onAppClick = onAppClick,
                        onContactClick = onContactClick,
                        onRemoveFavorite = onRemoveFavorite,
                        onRemoveContact = onRemoveContact,
                        onSwapContacts = onSwapContacts,
                        onSwapApps = onSwapApps,
                        onCameraClick = onCameraClick,
                        onAccessibilityClick = onAccessibilityClick,
                        onNavigateToApps = onNavigateToApps,
                        onNavigateToSettings = onNavigateToSettings,
                        onEmergencyTriggered = onEmergencyTriggered,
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
                                if (!launchApp(app.packageName)) showErrorDialog = true
                            }
                        },
                        onBack = { currentScreen = Screen.Home }
                    )
                    Screen.VisualConfig -> ConfiguracoesVisualScreen(
                        currentTheme = currentTheme,
                        onThemeChange = { theme ->
                            val name = when(theme) {
                                AppTheme.Amarelo -> "Amarelo"
                                AppTheme.Branco -> "Branco"
                                AppTheme.Ambar -> "Ambar"
                                AppTheme.Verde -> "Verde"
                                AppTheme.Ciano -> "Ciano"
                                AppTheme.SYSTEM_DEFAULT -> "SYSTEM_DEFAULT"
                                AppTheme.FORCE_LIGHT -> "FORCE_LIGHT"
                                AppTheme.FORCE_DARK -> "FORCE_DARK"
                            }
                            lifecycleScope.launch { dataStore.saveThemeName(name) }
                        },
                        isEditing = isEditing,
                        onToggleEdit = onToggleEdit,
                        onNavigateToEmergency = onNavigateToEmergency,
                        onBack = { currentScreen = Screen.Home },
                        dataStoreManager = dataStore
                    )
                    Screen.EditContact -> ContactScreen(
                        slotIndex = pendingSlot,
                        dataStoreManager = dataStore,
                        onBack = { currentScreen = Screen.Home }
                    )
                    Screen.EmergencyConfig -> EmergencyConfigScreen(
                        contacts = emergencyContacts,
                        onPickContact = { idx ->
                            pendingSlot = idx
                            emergencyContactPicker.launch(null)
                        },
                        onRemoveContact = { idx ->
                            lifecycleScope.launch { dataStore.removeEmergencyContact(idx) }
                        },
                        onBack = { currentScreen = Screen.Home }
                    )
                }
            }
        }
    }

    private fun getInstalledApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map {
                AppInfo(it.loadLabel(pm).toString(), it.packageName)
            }
            .toMutableList()

        // Adiciona o Botão SOS como uma opção "virtual" na lista de apps
        apps.add(AppInfo("Botão SOS (Emergência)", SOS_PKG))

        return apps.sortedBy { it.name }
    }

    private fun launchApp(pkg: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                startActivity(intent)
                true
            } else false
        } catch (e: Exception) { false }
    }

    private fun makeCall(num: String): Boolean {
        return try {
            val uri = Uri.parse("tel:${num}")
            val canCall = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            
            // Intent de emergência/chamada robusto
            val intent = if (num.isNotEmpty() && canCall) {
                Intent(Intent.ACTION_CALL, uri)
            } else {
                Intent(Intent.ACTION_DIAL, uri)
            }

            // Validação rigorosa para evitar "Aplicativo não encontrado"
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
                true
            } else {
                // Fallback para o discador genérico se o URI tel falhar
                val fallbackIntent = Intent(Intent.ACTION_DIAL)
                if (fallbackIntent.resolveActivity(packageManager) != null) {
                    startActivity(fallbackIntent)
                    true
                } else false
            }
        } catch (e: Exception) { false }
    }

    private fun openWhatsApp(num: String): Boolean {
        return try {
            val intent = if (num.isEmpty()) {
                packageManager.getLaunchIntentForPackage("com.whatsapp")
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$num"))
            }
            if (intent != null) {
                startActivity(intent)
                true
            } else false
        } catch (e: Exception) { false }
    }

    private fun getContactDetails(uri: Uri): ManualContact? {
        var name: String? = null
        var number: String? = null
        var photoUri: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                val photoIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)

                if (idIdx != -1 && nameIdx != -1) {
                    val id = cursor.getString(idIdx)
                    name = cursor.getString(nameIdx)
                    if (photoIdx != -1) photoUri = cursor.getString(photoIdx)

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
        return if (name != null && number != null) ManualContact(name!!, number!!, photoUri) else null
    }
}
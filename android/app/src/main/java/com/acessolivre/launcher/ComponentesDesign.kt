package com.acessolivre.launcher

import android.graphics.drawable.Drawable
import android.content.Intent
import android.os.BatteryManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import android.view.SoundEffectConstants
import android.widget.Toast
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.request.ImageRequest
import coil.ImageLoaderFactory
import coil.fetch.FetchResult
import java.util.Locale
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AppIconFetcher(private val packageName: String, private val context: android.content.Context) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        return try {
            val pm = context.packageManager
            // OTIMIZAÇÃO V16.3: Busca direta via ApplicationInfo para maior compatibilidade
            val appInfo = pm.getApplicationInfo(packageName, android.content.pm.PackageManager.GET_META_DATA)
            val drawable = appInfo.loadIcon(pm)
            DrawableResult(
                drawable = drawable,
                isSampled = false,
                dataSource = DataSource.DISK
            )
        } catch (e: Exception) {
            // Log de erro silencioso - permite que o Coil tente o próximo fetcher ou mostre erro
            null
        }
    }

    class Factory(private val context: android.content.Context) : Fetcher.Factory<String> {
        override fun create(data: String, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.startsWith("pkg:")) {
                val packageName = data.substring(4)
                return AppIconFetcher(packageName, context)
            }
            // Fallback para strings que parecem pacotes (compatibilidade)
            if (data.contains(".") && !data.contains("/") && !data.startsWith("http") && data != SOS_PKG) {
                return AppIconFetcher(data, context)
            }
            return null
        }
    }
}

// --- DATA MODELS ---
@Immutable
data class BatteryState(val level: Int, val isCharging: Boolean)

@Immutable
data class AppInfo(val name: String, val packageName: String)

@Immutable
data class ManualContact(val name: String, val number: String, val photoUri: String? = null)

@Immutable
data class AccessibilityState(
    val fontScale: Float = 1.0f,
    val isTalkBackEnabled: Boolean = false,
    val animationsEnabled: Boolean = true,
    val highContrastEnabled: Boolean = false
)

// --- NORMALIZAÇÃO UNIVERSAL DE TEXTO (IGNORA ACENTOS E CASE) ---
fun String.normalize(): String {
    return Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        .lowercase(Locale.getDefault())
}

// --- CONSTANTES DE DESIGN (PROTOCOLO FAST-ACCESS) ---
val PrimaryActionAlpha = 1.0f
val SecondaryActionAlpha = 0.85f
const val SOS_PKG = "com.acessolivre.sos"

// --- AUTO-SCALING TEXT ENGINE ---
@Composable
fun AutoScaleText(
    text: String, 
    color: Color, 
    baseFontSize: Int = 20, 
    modifier: Modifier = Modifier,
    useShadow: Boolean = true
) {
    var fontSizeValue by remember(text) { mutableStateOf(baseFontSize.sp) }
    var readyToDraw by remember(text) { mutableStateOf(false) }

    // Sombra de contraste para garantir legibilidade absoluta (WCAG + Fast-Access)
    val textShadow = if (useShadow) Shadow(
        color = Color.Black.copy(alpha = 0.7f),
        offset = Offset(2f, 2f),
        blurRadius = 3f
    ) else null

    Text(
        text = text.uppercase(),
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = fontSizeValue,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = TextAlign.Center,
        style = TextStyle(
            shadow = textShadow,
            letterSpacing = 0.05.em // Otimização de Kerning para baixa visão (V16)
        ),
        modifier = modifier.graphicsLayer { 
            alpha = if (readyToDraw) 1f else 0f 
            // OTIMIZAÇÃO GPU: Garante que o texto seja renderizado como uma camada se estiver em transição
            renderEffect = null 
        },
        onTextLayout = { res ->
            if (res.hasVisualOverflow && fontSizeValue.value > 12f) {
                fontSizeValue = (fontSizeValue.value * 0.92f).sp // Multiplicador levemente maior para estabilidade
            } else {
                readyToDraw = true
            }
        }
    )
}

// --- POINTER STACKING MODIFIER (EXPANDED TOUCH ZONE / HIT SLOP) ---
fun Modifier.pointerStacking(padding: androidx.compose.ui.unit.Dp = 0.dp) = this.then(
    // Eliminado padding externo para garantir que a zona de toque ocupe 100% do slot da grade
    Modifier.padding(padding) 
)

// --- PROGRESSIVE HAPTIC LONG PRESS (PROTEÇÃO DE 1 SEGUNDO) ---
@Composable
fun Modifier.progressiveHapticLongPress(
    enabled: Boolean = true,
    onLongPress: () -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    
    if (!enabled) return this

    return this.pointerInput(Unit) {
        detectTapGestures(
            onPress = {
                val startTime = System.currentTimeMillis()
                var isStillPressed = true
                val job = scope.launch {
                    // Feedback progressivo por 1 segundo (8 pulsos de 120ms)
                    repeat(8) { i ->
                        if (isStillPressed) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            delay(120L)
                        }
                    }
                }
                try {
                    awaitRelease()
                    val duration = System.currentTimeMillis() - startTime
                    if (duration >= 1000L) {
                        onLongPress()
                    }
                } finally {
                    isStillPressed = false
                    job.cancel()
                }
            }
        )
    }
}

// --- UNIDADE GEOMÉTRICA PADRONIZADA (SQUARE CARD) ---
@Composable
fun UnifiedSquareCard(
    label: String,
    icon: Any? = null,
    modifier: Modifier = Modifier,
    isSmall: Boolean = false,
    alpha: Float = PrimaryActionAlpha, // Hierarquia de Contraste (Spatial Grouping)
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isActive = isPressed || isFocused

    // Melhoria A11y: Feedback háptico ao receber foco (D-Pad/TalkBack)
    LaunchedEffect(isFocused) {
        if (isFocused) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // ANIMAÇÃO DE RESPIRAÇÃO (IDLE BREATH - ENGINE V21)
    val breathTransition = rememberInfiniteTransition(label = "IdleBreath")
    val breathScale by breathTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (!isActive) 1.01f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "BreathScale"
    )

    // OTIMIZAÇÃO: Animação de escala (Visual Ring)
    val interactionScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "VisualRing"
    )
    
    val finalScale = if (isActive) interactionScale else breathScale
    
    // OTIMIZAÇÃO: derivedStateOf para cálculos de estado reativos
    val bgColor by remember(isActive, theme) {
        derivedStateOf { if (isActive) theme.mainColor else theme.backgroundColor }
    }
    val contentColor by remember(isActive, theme) {
        derivedStateOf { if (isActive) theme.backgroundColor else theme.mainColor }
    }

    // Hierarquia de Espessura de Borda (Foco Dinâmico e Ajuste por Tamanho)
    val borderStroke = remember(isActive, theme, isSmall) {
        if (isActive) {
            BorderStroke(4.dp, theme.mainColor)
        } else {
            // Blocos menores (mais precisão) = 2.5dp | Blocos grandes = 2.0dp (Protocolo V19)
            BorderStroke(if (isSmall) 2.5.dp else 2.0.dp, theme.borderColor)
        }
    }

    // OTIMIZAÇÃO: Lambda de clique memorizado para evitar recomposição
    val rememberedOnClick = remember(onClick, haptic, view) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(SoundEffectConstants.CLICK)
            onClick()
        }
    }

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer { 
                this.alpha = alpha 
                this.scaleX = finalScale
                this.scaleY = finalScale
            }
            .pointerStacking()
            .progressiveHapticLongPress { onLongClick?.invoke() }
            .semantics { 
                role = Role.Button
                contentDescription = label.uppercase() 
            }
            .clickable(
                interactionSource = interactionSource, 
                indication = null, // Som manual ativado
                onClick = rememberedOnClick
            ),
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        border = borderStroke,
        shadowElevation = 0.dp, // Remoção de sombras desnecessárias
        tonalElevation = 0.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(4.dp)
        ) {
            if (icon != null) {
                when (icon) {
                    is ImageBitmap -> Image(bitmap = icon, null, Modifier.size(if(isSmall) 36.dp else 54.dp))
                    is Drawable -> Image(bitmap = icon.toBitmap().asImageBitmap(), null, Modifier.size(if(isSmall) 36.dp else 54.dp))
                    is ImageVector -> Icon(icon, null, tint = contentColor, modifier = Modifier.size(if(isSmall) 28.dp else 36.dp))
                    is String -> {
                        val isSOS = icon == SOS_PKG
                        if (isSOS) {
                            Icon(
                                Icons.Outlined.Warning, 
                                null, 
                                tint = contentColor, 
                                modifier = Modifier.size(if(isSmall) 28.dp else 36.dp)
                            )
                        } else {
                            val model = if (icon.startsWith("pkg:") || icon.contains(".")) icon else "pkg:$icon"
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(model)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = null,
                                modifier = Modifier.size(if(isSmall) 36.dp else 54.dp),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            AutoScaleText(
                text = label,
                color = contentColor,
                baseFontSize = if (isSmall) 16 else 20,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
fun TopClockSection() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val view = androidx.compose.ui.platform.LocalView.current
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    
    val sdfTime = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val sdfDate = remember { SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")) }
    
    var time by remember { mutableStateOf(sdfTime.format(Date())) }
    var date by remember { mutableStateOf(sdfDate.format(Date())) }
    
    // OTIMIZAÇÃO: StateFlow para bateria (StateFlow já é distinct por natureza)
    val batteryFlow = remember { MutableStateFlow(BatteryState(100, false)) }
    val batteryState by batteryFlow.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {
                val now = Date()
                time = sdfTime.format(now)
                date = sdfDate.format(now)
                
                if (intent?.action == android.content.Intent.ACTION_BATTERY_CHANGED) {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                    batteryFlow.value = BatteryState(level, charging)
                }
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_TIME_TICK)
            addAction(android.content.Intent.ACTION_BATTERY_CHANGED)
        }

        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                context.registerReceiver(receiver, filter)
                val batteryStatus = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                batteryFlow.value = BatteryState(level, charging)
                
                val now = Date()
                time = sdfTime.format(now)
                date = sdfDate.format(now)
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                try { context.unregisterReceiver(receiver) } catch (e: Exception) { }
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try { context.unregisterReceiver(receiver) } catch (e: Exception) { }
        }
    }

    // LÓGICA DE CORES USANDO derivedStateOf PARA ESTABILIDADE
    val batteryColor by remember(batteryState.level) {
        derivedStateOf {
            when {
                batteryState.level > 50 -> FastAccessColors.Siga
                batteryState.level >= 20 -> FastAccessColors.Atencao
                else -> FastAccessColors.Pare
            }
        }
    }
    
    val statusLabel by remember(batteryState.level) {
        derivedStateOf {
            when {
                batteryState.level > 50 -> context.getString(R.string.acc_label_battery_ok)
                batteryState.level >= 20 -> context.getString(R.string.acc_label_battery_low)
                else -> context.getString(R.string.acc_label_battery_critical)
            }
        }
    }

    val batteryIcon by remember(batteryState.level, batteryState.isCharging) {
        derivedStateOf {
            when {
                batteryState.isCharging -> Icons.Outlined.BatteryChargingFull
                batteryState.level < 20 -> Icons.Outlined.BatteryAlert
                else -> Icons.Outlined.BatteryStd
            }
        }
    }

    // ANIMAÇÃO DE PULSAR PARA BATERIA CRÍTICA (ENGINE V21)
    val infiniteTransition = rememberInfiniteTransition(label = "CriticalPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (batteryState.level < 20 && !batteryState.isCharging) 0.6f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseAlpha"
    )

    val statusContentDescription by remember(time, date, batteryState.level, statusLabel) {
        derivedStateOf {
            context.getString(R.string.acc_status_bar_desc, time, date, batteryState.level, statusLabel)
        }
    }

    val rememberedOnClick = remember(haptic, view, batteryState.level, scope) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(android.view.SoundEffectConstants.CLICK)
            if (batteryState.level < 20) {
                scope.launch {
                    delay(150)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(130.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = statusContentDescription
            }
            .clickable(
                onClick = rememberedOnClick,
                interactionSource = remember { MutableInteractionSource() },
                indication = null // Som manual ativado
            ),
        color = theme.backgroundColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(2.dp, theme.borderColor), // 2.dp Estável
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // LADO ESQUERDO: HORA E DATA
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedContent(
                    targetState = time,
                    transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(500)) },
                    label = "TimeAnimation"
                ) { targetTime ->
                    AutoScaleText(
                        text = targetTime,
                        color = theme.mainColor,
                        baseFontSize = 52
                    )
                }
                AutoScaleText(
                    text = date,
                    color = theme.mainColor,
                    baseFontSize = 18
                )
            }

            Spacer(Modifier.width(8.dp))

            // LADO DIREITO: BATERIA (ALINHADO E CENTRALIZADO)
            Column(
                modifier = Modifier
                    .wrapContentSize()
                    .graphicsLayer { alpha = pulseAlpha }, // Aplica o pulsar se crítico
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    AnimatedContent(
                        targetState = batteryIcon,
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
                        label = "BatteryIconAnimation"
                    ) { targetIcon ->
                        Icon(
                            imageVector = targetIcon,
                            contentDescription = null,
                            tint = batteryColor,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                AnimatedContent(
                    targetState = batteryState.level,
                    transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(500)) },
                    label = "BatteryLevelAnimation"
                ) { targetLevel ->
                    AutoScaleText(
                        text = "$targetLevel%",
                        color = batteryColor,
                        baseFontSize = 24
                    )
                }
                if (batteryState.isCharging) {
                    AutoScaleText(
                        text = "CARREGANDO",
                        color = FastAccessColors.Siga,
                        baseFontSize = 10
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NeoAccessHomeScreen(
    manualContacts: Map<Int, ManualContact?>,
    favoriteApps: Map<Int, Pair<String, String>?>,
    isEditing: Boolean,
    onCallClick: (String) -> Unit,
    onWhatsAppClick: (String) -> Unit,
    onAppClick: (Int, String?) -> Unit,
    onContactClick: (Int) -> Unit,
    onRemoveFavorite: (Int) -> Unit,
    onRemoveContact: (Int) -> Unit,
    onSwapContacts: (Int, Int, ManualContact?, ManualContact?) -> Unit,
    onSwapApps: (Int, Int, Pair<String, String>?, Pair<String, String>?) -> Unit,
    onCameraClick: () -> Unit,
    onAccessibilityClick: () -> Unit,
    onNavigateToApps: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onEmergencyTriggered: () -> Unit,
    context: android.content.Context
) {
    val theme = LocalHighContrastColors.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })

    // ANÚNCIO DE MUDANÇA DE PÁGINA PARA TALKBACK
    val msgPageContacts = stringResource(R.string.acc_page_contacts)
    val msgPageApps = stringResource(R.string.acc_page_apps)
    LaunchedEffect(pagerState.currentPage) {
        val am = context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        if (am.isEnabled) {
            val message = if (pagerState.currentPage == 0) msgPageContacts else msgPageApps
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT)
            event.text.add(message)
            am.sendAccessibilityEvent(event)
        }
    }

    // ANÚNCIO DE MODO EDIÇÃO
    val msgEditOn = stringResource(R.string.acc_edit_on)
    val msgEditOff = stringResource(R.string.acc_edit_off)

    val msgMoveLeft = stringResource(R.string.acc_move_left)
    val msgMoveRight = stringResource(R.string.acc_move_right)
    val msgMoveUp = stringResource(R.string.acc_move_up)
    val msgMoveDown = stringResource(R.string.acc_move_down)
    val msgDeleteContact = stringResource(R.string.acc_delete_contact)
    val msgDeleteApp = stringResource(R.string.acc_delete_app)

    LaunchedEffect(isEditing) {
        val am = context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        if (am.isEnabled) {
            val message = if (isEditing) msgEditOn else msgEditOff
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT)
            event.text.add(message)
            am.sendAccessibilityEvent(event)
        }
    }

    var draggingIdx by remember { mutableStateOf(-1) }
    var draggingPage by remember { mutableStateOf(-1) }
    
    // --- ESTADO DE DIÁLOGOS DE CONFIRMAÇÃO ---
    var showDeleteDialog by remember { mutableStateOf(false) }
    var itemToDeleteIdx by remember { mutableIntStateOf(-1) }
    var isDeletingContact by remember { mutableStateOf(true) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = theme.backgroundColor,
            titleContentColor = theme.mainColor,
            textContentColor = theme.mainColor,
            tonalElevation = 0.dp,
            modifier = Modifier.border(2.dp, theme.borderColor, RoundedCornerShape(28.dp)),
            title = { 
                AutoScaleText(
                    text = stringResource(R.string.title_confirm_delete), 
                    color = theme.mainColor,
                    modifier = Modifier.fillMaxWidth()
                ) 
            },
            text = { 
                AutoScaleText(
                    text = stringResource(R.string.msg_confirm_delete), 
                    color = theme.mainColor,
                    modifier = Modifier.fillMaxWidth()
                ) 
            },
            confirmButton = {
                Surface(
                    onClick = {
                        if (isDeletingContact) {
                            onRemoveContact(itemToDeleteIdx)
                            onContactClick(itemToDeleteIdx)
                        } else {
                            onRemoveFavorite(itemToDeleteIdx)
                            onAppClick(itemToDeleteIdx, null)
                        }
                        showDeleteDialog = false
                    },
                    color = theme.mainColor,
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier.height(64.dp).fillMaxWidth(0.45f)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(Icons.Outlined.Check, null, tint = theme.backgroundColor, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        AutoScaleText(stringResource(R.string.btn_yes), color = theme.backgroundColor)
                    }
                }
            },
            dismissButton = {
                Surface(
                    onClick = { 
                        showDeleteDialog = false 
                    },
                    color = theme.backgroundColor,
                    border = BorderStroke(2.dp, theme.borderColor),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier.height(64.dp).fillMaxWidth(0.45f)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(Icons.Outlined.Close, null, tint = theme.mainColor, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        AutoScaleText(stringResource(R.string.btn_no), color = theme.mainColor)
                    }
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
        Box(modifier = Modifier.weight(0.20f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            TopClockSection()
        }

        HorizontalPager(state = pagerState, modifier = Modifier.weight(0.65f).fillMaxWidth()) { page ->
            if (page == 0) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2), 
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp), // Reduzido padding lateral para compensar o interno
                    verticalArrangement = Arrangement.Center, 
                    horizontalArrangement = Arrangement.Center
                ) {
                    items(count = 6, key = { it }) { idx ->
                        val contact = manualContacts[idx]
                        val isDragging = draggingIdx == idx && draggingPage == 0

                        // ANIMAÇÃO DE ENTRADA SUAVE (ENGINE V21)
                        val entryAlpha by animateFloatAsState(
                            targetValue = 1f,
                            animationSpec = tween(600, delayMillis = idx * 50),
                            label = "EntryFade"
                        )

                        Box(modifier = Modifier
                            .padding(8.dp) // Espaçamento visual (ZONA DE TOQUE EXPANDIDA)
                            .graphicsLayer {
                                alpha = if (isDragging) 0.6f else entryAlpha
                                scaleX = if (isDragging) 1.1f else 1f
                                scaleY = if (isDragging) 1.1f else 1f
                            }
                        ) {
                            if (contact == null) {
                                UnifiedSquareCard(
                                    label = stringResource(R.string.label_add),
                                    icon = Icons.Outlined.Add,
                                    modifier = Modifier.fillMaxWidth(),
                                    alpha = SecondaryActionAlpha, // Spatial Grouping
                                    onLongClick = null
                                ) {
                                    // ADICIONAR: Clique rápido conforme nova orientação
                                    onContactClick(idx)
                                }
                            } else {
                                Box(modifier = Modifier.clickable(
                                    enabled = isEditing,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { 
                                    view.playSoundEffect(SoundEffectConstants.CLICK)
                                    onContactClick(idx) 
                                }) {
                                    ContactMiniCard(
                                        contact = contact,
                                        onCallClick = onCallClick,
                                        onWhatsAppClick = onWhatsAppClick,
                                        isEditing = false, // Desativamos o X interno do card para usar o global
                                        onRemove = { onRemoveContact(idx) },
                                        onLongClick = null
                                    )
                                }
                            }

                            if (isEditing) {
                                // CAMADA DE EDIÇÃO TOTAL (Z-Index Máximo: 500)
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .zIndex(500f)
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onTap = { onContactClick(idx) }
                                            )
                                        }
                                ) {
                                    // 1. SETAS DE MOVIMENTAÇÃO (48dp - Minimalista Acessível)
                                    val iconSize = 48.dp
                                    val arrowPadding = 0.dp
                                    
                                    if (idx % 2 != 0) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.CenterStart).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(2.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp, // Remoção de sombras
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapContacts(idx, idx - 1, contact, manualContacts[idx - 1]) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowBack, 
                                                contentDescription = msgMoveLeft, 
                                                tint = theme.backgroundColor, 
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                    if (idx % 2 == 0) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.CenterEnd).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapContacts(idx, idx + 1, contact, manualContacts[idx + 1]) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForward, 
                                                contentDescription = msgMoveRight, 
                                                tint = theme.backgroundColor, 
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                    if (idx > 1) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.TopCenter).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapContacts(idx, idx - 2, contact, manualContacts[idx - 2]) }
                                        ) {
                                            Icon(Icons.Outlined.ArrowUpward, msgMoveUp, tint = theme.backgroundColor, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                    if (idx < 4) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.BottomCenter).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapContacts(idx, idx + 2, contact, manualContacts[idx + 2]) }
                                        ) {
                                            Icon(Icons.Outlined.ArrowDownward, msgMoveDown, tint = theme.backgroundColor, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                    
                                    // 2. BOTÃO EXCLUIR (X) - Sempre visível se houver contato
                                    if (contact != null) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.TopEnd).size(iconSize).padding(arrowPadding)
                                                .semantics { 
                                                    role = Role.Button
                                                    contentDescription = "REMOVER CONTATO ${contact.name.uppercase()}" 
                                                },
                                            shape = CircleShape,
                                            color = theme.backgroundColor,
                                            border = BorderStroke(2.dp, theme.mainColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { 
                                                itemToDeleteIdx = idx
                                                isDeletingContact = true
                                                showDeleteDialog = true 
                                            }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                AutoScaleText("X", color = theme.mainColor, baseFontSize = 20)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2), 
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp), 
                    verticalArrangement = Arrangement.Center, 
                    horizontalArrangement = Arrangement.Center
                ) {
                    items(count = 6, key = { it }) { idx ->
                        val data = favoriteApps[idx]
                        val isDragging = draggingIdx == idx && draggingPage == 1

                        // ANIMAÇÃO DE ENTRADA SUAVE (ENGINE V21)
                        val entryAlpha by animateFloatAsState(
                            targetValue = 1f,
                            animationSpec = tween(600, delayMillis = idx * 50),
                            label = "EntryFade"
                        )

                        val labelAdd = stringResource(R.string.label_add)
                        val label = data?.second ?: labelAdd
                        val pkg = data?.first
                        val isSOS = pkg == SOS_PKG

                        val icon: Any? = if (isSOS) null else {
                            pkg ?: Icons.Outlined.Add
                        }

                        Box(modifier = Modifier
                            .padding(8.dp) // Espaçamento visual (ZONA DE TOQUE EXPANDIDA)
                            .graphicsLayer {
                                alpha = if (isDragging) 0.6f else entryAlpha
                                scaleX = if (isDragging) 1.1f else 1f
                                scaleY = if (isDragging) 1.1f else 1f
                            }
                        ) {
                            if (isSOS) {
                                BotaoSOS(
                                    isEditing = isEditing,
                                    onEmergencyTriggered = onEmergencyTriggered
                                )
                            } else {
                                UnifiedSquareCard(
                                    label = label,
                                    icon = icon,
                                    modifier = Modifier.fillMaxWidth(),
                                    alpha = SecondaryActionAlpha, // Spatial Grouping (Hierarquia de Contraste)
                                    onLongClick = null
                                ) {
                                    // Se estiver editando, o clique no card não faz nada
                                    if (!isEditing) {
                                        if (pkg != null) {
                                            onAppClick(idx, pkg)
                                        } else {
                                            // ADICIONAR: Clique rápido conforme nova orientação
                                            onAppClick(idx, null)
                                        }
                                    }
                                }
                            }

                            if (isEditing) {
                                // CAMADA DE EDIÇÃO TOTAL (Z-Index Máximo: 500)
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .zIndex(500f)
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onTap = { onAppClick(idx, pkg) }
                                            )
                                        }
                                ) {
                                    // 1. SETAS DE MOVIMENTAÇÃO (48dp - Minimalista Acessível)
                                    val iconSize = 48.dp
                                    val arrowPadding = 0.dp

                                    if (idx % 2 != 0) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.CenterStart).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapApps(idx, idx - 1, data, favoriteApps[idx - 1]) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowBack, 
                                                contentDescription = msgMoveLeft, 
                                                tint = theme.backgroundColor, 
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                    if (idx % 2 == 0) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.CenterEnd).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapApps(idx, idx + 1, data, favoriteApps[idx + 1]) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForward, 
                                                contentDescription = msgMoveRight, 
                                                tint = theme.backgroundColor, 
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                    if (idx > 1) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.TopCenter).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapApps(idx, idx - 2, data, favoriteApps[idx - 2]) }
                                        ) {
                                            Icon(Icons.Outlined.ArrowUpward, msgMoveUp, tint = theme.backgroundColor, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                    if (idx < 4) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.BottomCenter).size(iconSize).padding(arrowPadding),
                                            shape = CircleShape,
                                            color = theme.mainColor,
                                            border = BorderStroke(4.dp, theme.backgroundColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = { onSwapApps(idx, idx + 2, data, favoriteApps[idx + 2]) }
                                        ) {
                                            Icon(Icons.Outlined.ArrowDownward, msgMoveDown, tint = theme.backgroundColor, modifier = Modifier.padding(8.dp))
                                        }
                                    }

                                    // 2. BOTÃO EXCLUIR (X) - Sempre visível se houver app
                                    if (pkg != null) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.TopEnd).size(iconSize).padding(arrowPadding)
                                                .semantics { 
                                                    role = Role.Button
                                                    contentDescription = "REMOVER APLICATIVO FAVORITO ${label.uppercase()}" 
                                                },
                                            shape = CircleShape,
                                            color = theme.backgroundColor,
                                            border = BorderStroke(2.dp, theme.mainColor),
                                            shadowElevation = 0.dp,
                                            tonalElevation = 0.dp,
                                            onClick = {
                                                itemToDeleteIdx = idx
                                                isDeletingContact = false
                                                showDeleteDialog = true
                                            }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                AutoScaleText("X", color = theme.mainColor, baseFontSize = 20)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // INDICADOR DE PÁGINA
        val pagerDescription = if (pagerState.currentPage == 0) msgPageContacts else msgPageApps
        Column(
            modifier = Modifier
                .wrapContentHeight()
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    contentDescription = "VOCÊ ESTÁ NA $pagerDescription. PÁGINA ${pagerState.currentPage + 1} DE 2."
                }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val p1Color = if (pagerState.currentPage == 0) theme.mainColor else theme.mainColor.copy(alpha = 0.4f)
                val p2Color = if (pagerState.currentPage == 1) theme.mainColor else theme.mainColor.copy(alpha = 0.4f)
                
                AutoScaleText(stringResource(R.string.label_contacts), color = p1Color)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(10.dp).clip(CircleShape).background(p1Color))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(10.dp).clip(CircleShape).background(p2Color))
                Spacer(Modifier.width(12.dp))
                AutoScaleText(stringResource(R.string.label_apps), color = p2Color)
            }
            Surface(modifier = Modifier.fillMaxWidth(), color = theme.backgroundColor) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), 
                    horizontalArrangement = Arrangement.Center
                ) {
                    FooterButton(stringResource(R.string.label_camera), Icons.Outlined.CameraAlt, Modifier.weight(1f).padding(4.dp), onCameraClick)
                    FooterButton(stringResource(R.string.label_accessibility), Icons.Outlined.AccessibilityNew, Modifier.weight(1f).padding(4.dp), onAccessibilityClick)
                    
                    // CONFIGURAÇÕES COM TRAVA DE 1 SEGUNDO (UPGRADED V16)
                    val haptic = LocalHapticFeedback.current
                    var isPressingConfig by remember { mutableStateOf(false) }
                    var configProgress by remember { mutableFloatStateOf(0f) }

                    LaunchedEffect(isPressingConfig) {
                        if (isPressingConfig) {
                            val startTime = System.currentTimeMillis()
                            while (isPressingConfig && configProgress < 1f) {
                                configProgress = ((System.currentTimeMillis() - startTime).toFloat() / 1000f).coerceIn(0f, 1f)
                                if (configProgress >= 1f) {
                                    view.playSoundEffect(SoundEffectConstants.CLICK)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onNavigateToSettings()
                                    isPressingConfig = false
                                }
                                delay(16)
                            }
                        } else {
                            configProgress = 0f
                        }
                    }

                    val descConfig = stringResource(R.string.acc_config_desc)
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(84.dp)
                            .padding(4.dp)
                            .semantics { 
                                role = Role.Button
                                contentDescription = "$descConfig. Pressione e segure por 1 segundo para ativar"
                                // Melhoria A11y: Ativação direta para usuários de leitor de tela
                                onClick(label = "ABRIR CONFIGURAÇÕES") {
                                    view.playSoundEffect(SoundEffectConstants.CLICK)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onNavigateToSettings()
                                    true
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        isPressingConfig = true
                                        try {
                                            awaitRelease()
                                        } finally {
                                            isPressingConfig = false
                                        }
                                    }
                                )
                            },
                        color = theme.backgroundColor,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(if (isPressingConfig) 4.dp else 2.dp, if (isPressingConfig) theme.mainColor else theme.borderColor),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp
                    ) {
                        Box {
                            if (isPressingConfig) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(configProgress)
                                        .background(theme.mainColor.copy(alpha = 0.3f))
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally, 
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    Icons.Outlined.Settings, 
                                    null, 
                                    tint = theme.mainColor, 
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                AutoScaleText(
                                    text = if (isPressingConfig) stringResource(R.string.label_wait) else "${stringResource(R.string.label_config)} [>]", 
                                    color = theme.mainColor, 
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }

                    FooterButton(stringResource(R.string.label_menu), Icons.Outlined.Apps, Modifier.weight(1f).padding(4.dp), onNavigateToApps)
                }
            }
        }
    }
}

@Composable
fun FooterButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    // Melhoria A11y: Feedback háptico ao receber foco
    LaunchedEffect(isFocused) {
        if (isFocused) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    
    val isActive = isPressed || isFocused
    
    // ANIMAÇÃO DE RESPIRAÇÃO (IDLE BREATH - ENGINE V21)
    val breathTransition = rememberInfiniteTransition(label = "IdleBreath")
    val breathScale by breathTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (!isActive) 1.01f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "BreathScale"
    )

    // OTIMIZAÇÃO: Animação de escala (Visual Ring)
    val interactionScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "VisualRing"
    )

    val finalScale = if (isActive) interactionScale else breathScale

    // OTIMIZAÇÃO: derivedStateOf para cores reativas
    val bgColor by remember(isActive, theme) {
        derivedStateOf { if (isActive && theme.showCards) theme.mainColor else theme.backgroundColor }
    }
    val contentColor by remember(isActive, theme) {
        derivedStateOf { if (isActive && theme.showCards) theme.backgroundColor else theme.mainColor }
    }

    // OTIMIZAÇÃO: Lambda memorizado
    val rememberedOnClick = remember(onClick, haptic, view) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(SoundEffectConstants.CLICK)
            onClick()
        }
    }

    Surface(
        modifier = modifier
            .height(84.dp)
            .graphicsLayer {
                this.scaleX = finalScale
                this.scaleY = finalScale
            }
            .semantics { 
                role = Role.Button
                contentDescription = label.uppercase() 
            }
            .clickable(
                interactionSource = interactionSource, 
                indication = null,
                onClick = rememberedOnClick
            ),
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isFocused) 6.dp else 3.dp, if (isActive) theme.mainColor else theme.borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally, 
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = icon, 
                contentDescription = null, 
                tint = contentColor, 
                modifier = Modifier.size(36.dp)
            )
            Spacer(Modifier.height(4.dp))
            AutoScaleText(
                text = "$label [>]", 
                color = contentColor, 
                baseFontSize = 14,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun ContactMiniCard(
    contact: ManualContact, 
    onCallClick: (String) -> Unit, 
    onWhatsAppClick: (String) -> Unit, 
    isEditing: Boolean, 
    onRemove: () -> Unit, 
    onLongClick: (() -> Unit)?,
    alpha: Float = SecondaryActionAlpha // Contatos são considerados secundários
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    // Melhoria A11y: Feedback háptico ao receber foco
    LaunchedEffect(isFocused) {
        if (isFocused) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "VisualRing"
    )
    
    // --- LÓGICA DE CONFIRMAÇÃO DE CHAMADA (SEGURANÇA E HÁPTICO) ---
    var showCallConfirm by remember { mutableStateOf(false) }

    // --- OTIMIZAÇÃO: Lambdas memorizados para botões internos ---
    val rememberedOnCall = remember(contact.number, haptic, view) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(SoundEffectConstants.CLICK)
            showCallConfirm = true 
        }
    }
    val rememberedOnWhatsApp = remember(contact.number, haptic, view, onWhatsAppClick) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(SoundEffectConstants.CLICK)
            onWhatsAppClick(contact.number)
        }
    }
    val rememberedOnRemove = remember(haptic, view, onRemove) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(SoundEffectConstants.CLICK)
            onRemove()
        }
    }

    if (showCallConfirm) {
        AlertDialog(
            onDismissRequest = { showCallConfirm = false },
            containerColor = theme.backgroundColor,
            titleContentColor = theme.mainColor,
            textContentColor = theme.mainColor,
            tonalElevation = 0.dp,
            modifier = Modifier.border(2.dp, theme.borderColor, RoundedCornerShape(28.dp)),
            title = { 
                AutoScaleText(
                    text = stringResource(R.string.title_call_confirm, contact.name.uppercase()), 
                    color = theme.mainColor,
                    modifier = Modifier.fillMaxWidth()
                ) 
            },
            confirmButton = {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCallClick(contact.number)
                        showCallConfirm = false
                    },
                    color = theme.mainColor,
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier.height(64.dp).fillMaxWidth(0.45f)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(Icons.Outlined.Check, null, tint = theme.backgroundColor, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        AutoScaleText(stringResource(R.string.btn_yes), color = theme.backgroundColor)
                    }
                }
            },
            dismissButton = {
                val view = LocalView.current
                Surface(
                    onClick = { 
                        view.playSoundEffect(SoundEffectConstants.CLICK)
                        showCallConfirm = false 
                    },
                    color = theme.backgroundColor,
                    border = BorderStroke(2.dp, theme.borderColor),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier.height(64.dp).fillMaxWidth(0.45f)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(Icons.Outlined.Close, null, tint = theme.mainColor, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        AutoScaleText(stringResource(R.string.btn_no), color = theme.mainColor)
                    }
                }
            }
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer { 
                this.alpha = alpha 
                this.scaleX = scale
                this.scaleY = scale
            } // Spatial Grouping
            .pointerStacking()
            .progressiveHapticLongPress { onLongClick?.invoke() }
            .semantics(mergeDescendants = true) {
                contentDescription = "Contato: ${contact.name}"
            },
        color = theme.backgroundColor,
        shape = RoundedCornerShape(16.dp), // Aumentado para 16.dp para consistência com UnifiedSquareCard
        border = BorderStroke(2.dp, theme.borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // 1. FOTO CIRCULAR (Protocolo V20)
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.DarkGray)
                        .border(2.dp, theme.borderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (contact.photoUri != null) {
                        AsyncImage(
                            model = contact.photoUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = theme.mainColor,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }

                // 2. NOME IDENTIFICADOR (Sempre Presente e Legível)
                AutoScaleText(
                    text = contact.name,
                    color = theme.mainColor,
                    baseFontSize = 18,
                    modifier = Modifier.fillMaxWidth()
                )

                // 3. BOTÕES DE AÇÃO (LIGAR E WHATSAPP)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // BOTÃO LIGAR
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = rememberedOnCall
                            ),
                        shape = CircleShape,
                        color = FastAccessColors.Siga,
                        border = BorderStroke(2.dp, theme.borderColor),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Phone, 
                                contentDescription = "${stringResource(R.string.label_call)} ${contact.name}", 
                                tint = Color.Black, 
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // BOTÃO WHATSAPP
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = rememberedOnWhatsApp
                            ),
                        shape = CircleShape,
                        color = Color(0xFF25D366),
                        border = BorderStroke(2.dp, theme.borderColor),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Message, 
                                contentDescription = "${stringResource(R.string.label_whats)} ${contact.name}", 
                                tint = if (theme.isLight) Color.Black else Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            if (isEditing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Red)
                        .border(2.dp, theme.borderColor, CircleShape)
                        .semantics { 
                            role = Role.Button
                            contentDescription = "REMOVER CONTATO ${contact.name.uppercase()}"
                        }
                        .clickable(onClick = rememberedOnRemove),
                    contentAlignment = Alignment.Center
                ) {
                    Text("X", color = Color.White, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
fun BotaoSOS(
    modifier: Modifier = Modifier,
    isEditing: Boolean = false,
    onEmergencyTriggered: () -> Unit
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    
    var progress by remember { mutableFloatStateOf(0f) }
    var isPressing by remember { mutableStateOf(false) }

    // ANIMAÇÃO DE PULSAÇÃO (ALERTA VISUAL - ENGINE V21)
    val infiniteTransition = rememberInfiniteTransition(label = "SOSPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    LaunchedEffect(isPressing) {
        if (isPressing && !isEditing) {
            val startTime = System.currentTimeMillis()
            while (isPressing && progress < 1f) {
                progress = ((System.currentTimeMillis() - startTime).toFloat() / 1000f).coerceIn(0f, 1f)
                if (progress >= 1f) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    view.playSoundEffect(SoundEffectConstants.CLICK)
                    onEmergencyTriggered()
                    isPressing = false
                }
                delay(16)
            }
        } else {
            progress = 0f
        }
    }

    val sosLabel = stringResource(R.string.label_sos)
    val sosDescription = stringResource(R.string.acc_sos_description)

    // LÓGICA DE CORES ADAPTATIVA (SEGUE O SISTEMA E PROTOCOLO DE CONFORTO)
    val sosBgColor = if (theme.isLight) theme.backgroundColor else Color(0xFFFF1744)
    val sosContentColor = if (theme.isLight) theme.mainColor else Color.White
    val sosBorderColor = if (theme.isLight) Color(0xFFFF1744) else Color.White

    Box(modifier = modifier.aspectRatio(1f)) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = if (isEditing) 1f else pulseScale
                    scaleY = if (isEditing) 1f else pulseScale
                }
                .semantics {
                    role = Role.Button
                    contentDescription = sosDescription
                    // Melhoria A11y: Permite ativação direta via TalkBack para emergências
                    onClick(label = "DISPARAR EMERGÊNCIA AGORA") {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        view.playSoundEffect(SoundEffectConstants.CLICK)
                        onEmergencyTriggered()
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            if (!isEditing) {
                                isPressing = true
                                try {
                                    awaitRelease()
                                } finally {
                                    isPressing = false
                                }
                            }
                        }
                    )
                },
            color = if (isPressing) sosBorderColor else sosBgColor,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(if (isPressing || isEditing) 6.dp else 4.dp, if (isPressing) sosBgColor else sosBorderColor),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isPressing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(sosBorderColor.copy(alpha = 0.3f))
                            .fillMaxHeight(progress)
                            .align(Alignment.BottomCenter)
                    )
                }
                
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.Warning, 
                        null, 
                        tint = if (isPressing) sosBgColor else sosContentColor, 
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    AutoScaleText(
                        text = if (isPressing) stringResource(R.string.label_wait) else sosLabel,
                        color = if (isPressing) sosBgColor else sosContentColor,
                        baseFontSize = 24
                    )
                }
            }
        }
    }
}

@Composable
fun AppsListScreen(
    installedApps: List<AppInfo>,
    onAppSelect: (AppInfo) -> Unit,
    onBack: () -> Unit
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }

    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }

    LaunchedEffect(searchQuery) {
        delay(200L)
        debouncedQuery = searchQuery
    }

    Column(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
        // INDICADOR DE ROTA (BREADCRUMB)
        Box(modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp).semantics { heading() }, contentAlignment = Alignment.Center) {
            AutoScaleText(
                text = stringResource(R.string.breadcrumb_apps),
                color = theme.mainColor,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // BUSCAR NO TOPO (PROTOCOLO DE ACESSIBILIDADE V16 - SOM FORÇADO)
        val searchLabel = stringResource(R.string.hint_search)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics {
                    role = Role.Button
                    onClick(label = searchLabel) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        view.playSoundEffect(SoundEffectConstants.CLICK)
                        focusRequester.requestFocus()
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.changedToDown() }) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                view.playSoundEffect(SoundEffectConstants.CLICK)
                            }
                        }
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusRequester.requestFocus()
                }
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = { 
                    Text(
                        searchLabel, 
                        color = theme.mainColor.copy(0.5f), 
                        fontSize = 20.sp, 
                        fontWeight = FontWeight.Bold 
                    ) 
                },
                textStyle = TextStyle(fontWeight = FontWeight.Bold, color = theme.mainColor, fontSize = 20.sp),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = theme.mainColor, 
                    unfocusedBorderColor = theme.borderColor, 
                    cursorColor = theme.mainColor
                )
            )
        }

        val filteredApps = remember(debouncedQuery, installedApps) {
            val normalizedQuery = debouncedQuery.normalize()
            installedApps.filter { it.name.normalize().contains(normalizedQuery) }
        }

        // ANÚNCIO DE RESULTADOS DE BUSCA PARA TALKBACK
        val context = LocalContext.current
        LaunchedEffect(filteredApps.size, debouncedQuery) {
            if (debouncedQuery.isNotEmpty()) {
                val am = context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
                if (am.isEnabled) {
                    val message = "ENCONTRADOS ${filteredApps.size} APLICATIVOS PARA $debouncedQuery"
                    val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT)
                    event.text.add(message)
                    am.sendAccessibilityEvent(event)
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)
        ) {
            items(items = filteredApps, key = { it.packageName }) { app ->
                // ANIMAÇÃO DE ENTRADA (ENGINE V21)
                val entryAlpha by animateFloatAsState(
                    targetValue = 1f,
                    animationSpec = tween(400),
                    label = "AppEntryFade"
                )
                val rememberedOnSelect = remember(app, onAppSelect) { { onAppSelect(app) } }
                UnifiedSquareCard(
                    label = app.name,
                    icon = app.packageName,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = entryAlpha },
                    isSmall = false,
                    onClick = rememberedOnSelect
                )
            }
        }

        // --- BOTÃO DE PÂNICO (HOME) ---
        val rememberedOnBack = remember(onBack) { { onBack() } }
        HorizontalBarButton(
            label = stringResource(R.string.label_back),
            icon = Icons.Outlined.Home,
            modifier = Modifier.padding(16.dp).navigationBarsPadding(),
            onClick = rememberedOnBack
        )
    }
}

@Composable
fun BotaoAcessivel(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    themeColor: Color? = null,
    onClick: () -> Unit
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    // Melhoria A11y: Feedback háptico ao receber foco
    LaunchedEffect(isFocused) {
        if (isFocused) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    
    val isActive = isPressed || isFocused

    // ANIMAÇÃO DE RESPIRAÇÃO (IDLE BREATH - ENGINE V21)
    val breathTransition = rememberInfiniteTransition(label = "IdleBreath")
    val breathScale by breathTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (!isActive) 1.01f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "BreathScale"
    )

    // OTIMIZAÇÃO: Animação de escala (Visual Ring)
    val interactionScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "VisualRing"
    )
    
    val finalScale = if (isActive) interactionScale else breathScale

    // OTIMIZAÇÃO: derivedStateOf para cores reativas
    val bgColor by remember(isActive, theme) {
        derivedStateOf { if (isActive && theme.showCards) theme.mainColor else theme.backgroundColor }
    }
    val contentColor by remember(isActive, theme) {
        derivedStateOf { if (isActive && theme.showCards) theme.backgroundColor else theme.mainColor }
    }

    // OTIMIZAÇÃO: Lambda memorizado
    val rememberedOnClick = remember(onClick, haptic, view) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            view.playSoundEffect(SoundEffectConstants.CLICK)
            onClick()
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .graphicsLayer {
                this.scaleX = finalScale
                this.scaleY = finalScale
            }
            .semantics { 
                role = Role.Button
                contentDescription = label.uppercase()
            }
            .clickable(
                interactionSource = interactionSource, 
                indication = null,
                onClick = rememberedOnClick
            ),
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        border = if (isActive) BorderStroke(4.dp, theme.mainColor) else if (theme.showCards) BorderStroke(2.dp, theme.borderColor) else null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start // Volta para o alinhamento original à esquerda
        ) {
            if (themeColor != null) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(themeColor).border(2.dp, contentColor, CircleShape))
            } else {
                Icon(icon, null, tint = contentColor, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.width(16.dp))
            AutoScaleText(
                text = label,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun HorizontalBarButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    themeColor: Color? = null,
    onClick: () -> Unit
) {
    BotaoAcessivel(label, icon, modifier, themeColor, onClick)
}

@Composable
fun AppErrorDialog(onDismiss: () -> Unit) {
    val theme = LocalHighContrastColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.backgroundColor,
        tonalElevation = 0.dp, // Remoção de sombras
        modifier = Modifier
            .fillMaxWidth(0.8f)
            .border(2.dp, theme.borderColor, RoundedCornerShape(28.dp)),
        title = {
            Text(
                text = "APLICATIVO NÃO ENCONTRADO",
                color = theme.mainColor,
                fontWeight = FontWeight.Black,
                fontSize = 20.sp, // FIXO 20.sp
                textAlign = TextAlign.Center,
                style = TextStyle(letterSpacing = 0.05.em),
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Text(
                text = stringResource(R.string.error_feature_unavailable),
                color = theme.mainColor,
                fontSize = 20.sp, // FIXO 20.sp
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                style = TextStyle(letterSpacing = 0.05.em),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BotaoAcessivel(
                    label = stringResource(R.string.btn_back_home),
                    icon = Icons.Outlined.Home,
                    modifier = Modifier.fillMaxWidth(0.9f),
                    onClick = onDismiss
                )
            }
        }
    )
}

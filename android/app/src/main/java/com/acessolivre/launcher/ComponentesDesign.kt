package com.acessolivre.launcher

import android.graphics.drawable.Drawable
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.text.SimpleDateFormat
import java.util.*

// --- DATA MODELS ---
data class AppInfo(val name: String, val packageName: String, val icon: ImageBitmap?)
data class ManualContact(val name: String, val number: String)
data class HighContrastColors(
    val mainColor: Color, 
    val backgroundColor: Color = Color.Black,
    val showCards: Boolean = true
)

data class AccessibilityState(
    val fontScale: Float = 1.0f,
    val isTalkBackEnabled: Boolean = false,
    val animationsEnabled: Boolean = true,
    val highContrastEnabled: Boolean = false
)

// --- ACCESSIBILITY THEMES ---
object HighContrastPresets {
    val CyberYellow = HighContrastColors(mainColor = Color(0xFFFFD700))
    val StarkWhite = HighContrastColors(mainColor = Color(0xFFFFFFFF))
    val NeonGreen = HighContrastColors(mainColor = Color(0xFF39FF14))
    val ElectricCyan = HighContrastColors(mainColor = Color(0xFF00FFFF))
    val SafetyOrange = HighContrastColors(mainColor = Color(0xFFFF6600))
    val CyberMagenta = HighContrastColors(mainColor = Color(0xFFFF00FF))
    val ElectricViolet = HighContrastColors(mainColor = Color(0xFF9D00FF))
    val SafetyRed = HighContrastColors(mainColor = Color(0xFFFF0000))
    val ModoLimpo = HighContrastColors(mainColor = Color.Black, backgroundColor = Color.White, showCards = false)
}

val LocalHighContrastColors = staticCompositionLocalOf { HighContrastPresets.CyberYellow }

@Composable
fun HighContrastThemeProvider(colors: HighContrastColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHighContrastColors provides colors) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.backgroundColor) {
            content()
        }
    }
}

// --- AUTO-SCALING TEXT ENGINE ---
@Composable
fun AutoScaleText(text: String, color: Color, baseFontSize: Int, modifier: Modifier = Modifier) {
    var fontSizeValue by remember(text) { mutableStateOf(baseFontSize.sp) }
    var readyToDraw by remember(text) { mutableStateOf(false) }

    Text(
        text = text.uppercase(),
        color = color,
        fontWeight = FontWeight.Black,
        fontSize = fontSizeValue,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = modifier.graphicsLayer { alpha = if (readyToDraw) 1f else 0f },
        onTextLayout = { res ->
            if (res.hasVisualOverflow && fontSizeValue.value > 8f) {
                fontSizeValue = (fontSizeValue.value * 0.95f).sp
            } else {
                readyToDraw = true
            }
        }
    )
}
        modifier = modifier.graphicsLayer { alpha = if (readyToDraw) 1f else 0f },
        textAlign = TextAlign.Center
    )
}

// --- POINTER STACKING MODIFIER ---
fun Modifier.pointerStacking(padding: androidx.compose.ui.unit.Dp = 12.dp) = this.then(
    Modifier.padding(padding).wrapContentSize(unbounded = true)
)

// --- PROGRESSIVE HAPTIC LONG PRESS ---
@Composable
fun Modifier.progressiveHapticLongPress(
    onLongPress: () -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    
    return this.pointerInput(Unit) {
        detectTapGestures(
            onLongPress = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongPress()
            },
            onPress = {
                val job = scope.launch {
                    repeat(8) { i ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        delay(120L - (i * 12))
                    }
                }
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.all { !it.pressed }) break
                        }
                    }
                } finally {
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
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val bgColor = if (isPressed && theme.showCards) theme.mainColor else theme.backgroundColor
    val contentColor = if (isPressed && theme.showCards) theme.backgroundColor else theme.mainColor

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .pointerStacking()
            .progressiveHapticLongPress { onLongClick?.invoke() }
            .semantics { role = Role.Button; contentDescription = label }
            .clickable(interactionSource = interactionSource, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        border = if (theme.showCards) BorderStroke(2.dp, theme.mainColor) else null
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(8.dp)
        ) {
            if (icon != null) {
                when (icon) {
                    is ImageBitmap -> Image(bitmap = icon, null, Modifier.size(if(isSmall) 32.dp else 54.dp))
                    is Drawable -> Image(bitmap = icon.toBitmap().asImageBitmap(), null, Modifier.size(if(isSmall) 32.dp else 54.dp))
                    is ImageVector -> Icon(icon, null, tint = contentColor, modifier = Modifier.size(if(isSmall) 24.dp else 36.dp))
                }
                Spacer(Modifier.height(4.dp))
            }
            AutoScaleText(
                text = label,
                color = contentColor,
                baseFontSize = if (isSmall) 12 else 16,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun TopClockSection() {
    val theme = LocalHighContrastColors.current
    val sdfTime = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val sdfDate = remember { SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")) }
    var time by remember { mutableStateOf(sdfTime.format(Date())) }
    var date by remember { mutableStateOf(sdfDate.format(Date())) }

    LaunchedEffect(Unit) {
        while (true) {
            val now = Date()
            time = sdfTime.format(now)
            date = sdfDate.format(now)
            kotlinx.coroutines.delay(10000)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().wrapContentHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AutoScaleText(
            text = time,
            color = theme.mainColor,
            fontWeight = FontWeight.Black
        )
        Spacer(modifier = Modifier.height(4.dp))
        AutoScaleText(
            text = date.uppercase(),
            color = theme.mainColor,
            fontWeight = FontWeight.Bold
        )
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
    onSwapContacts: (Int, Int) -> Unit,
    onSwapApps: (Int, Int) -> Unit,
    onCameraClick: () -> Unit,
    onAccessibilityClick: () -> Unit,
    onNavigateToApps: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onToggleEdit: () -> Unit,
    context: android.content.Context
) {
    val theme = LocalHighContrastColors.current
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 2 })

    var draggingIdx by remember { mutableStateOf(-1) }
    var draggingPage by remember { mutableStateOf(-1) }

    Column(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
        Box(modifier = Modifier.weight(0.20f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            TopClockSection()
        }

        HorizontalPager(state = pagerState, modifier = Modifier.weight(0.65f).fillMaxWidth()) { page ->
            if (page == 0) {
                LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(6) { idx ->
                        val contact = manualContacts[idx]
                        val isDragging = draggingIdx == idx && draggingPage == 0

                        Box(modifier = Modifier.graphicsLayer {
                            alpha = if (isDragging) 0.6f else 1f
                            scaleX = if (isDragging) 1.1f else 1f
                            scaleY = if (isDragging) 1.1f else 1f
                        }) {
                            if (contact == null) {
                                UnifiedSquareCard(
                                    label = "ADICIONAR",
                                    icon = Icons.Default.Add,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onContactClick(idx) }
                                )
                            } else {
                                ContactMiniCard(
                                    contact = contact,
                                    onCallClick = onCallClick,
                                    onWhatsAppClick = onWhatsAppClick,
                                    isEditing = isEditing,
                                    onRemove = { onRemoveContact(idx) },
                                    onLongClick = onToggleEdit
                                )
                            }

                            if (isEditing && contact != null) {
                                Box(modifier = Modifier.matchParentSize().pointerInput(idx) {
                                    detectDragGestures(
                                        onDragStart = { draggingIdx = idx; draggingPage = 0 },
                                        onDragEnd = { draggingIdx = -1; draggingPage = -1 },
                                        onDragCancel = { draggingIdx = -1; draggingPage = -1 },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val threshold = 120f
                                            if (dragAmount.x > threshold && idx % 2 == 0) onSwapContacts(idx, idx + 1)
                                            else if (dragAmount.x < -threshold && idx % 2 != 0) onSwapContacts(idx, idx - 1)
                                            else if (dragAmount.y > threshold && idx < 4) onSwapContacts(idx, idx + 2)
                                            else if (dragAmount.y < -threshold && idx > 1) onSwapContacts(idx, idx - 2)
                                        }
                                    )
                                })
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(6) { idx ->
                        val data = favoriteApps[idx]
                        val isDragging = draggingIdx == idx && draggingPage == 1

                        Box(modifier = Modifier.graphicsLayer {
                            alpha = if (isDragging) 0.6f else 1f
                            scaleX = if (isDragging) 1.1f else 1f
                            scaleY = if (isDragging) 1.1f else 1f
                        }) {
                            UnifiedSquareCard(
                                label = data?.second ?: "ADICIONAR",
                                icon = if (data != null) getIcon(context, data.first) else null,
                                modifier = Modifier.fillMaxWidth(),
                                onLongClick = onToggleEdit
                            ) {
                                if (isEditing && data != null) {
                                    onRemoveFavorite(idx)
                                } else {
                                    onAppClick(idx, data?.first)
                                }
                            }

                            if (isEditing && data != null) {
                                Box(modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(36.dp).clip(CircleShape).background(Color.Red).border(2.dp, Color.Black, CircleShape).clickable { onRemoveFavorite(idx) }, contentAlignment = Alignment.Center) {
                                    Text("X", color = Color.White, fontWeight = FontWeight.Black)
                                }

                                Box(modifier = Modifier.matchParentSize().pointerInput(idx) {
                                    detectDragGestures(
                                        onDragStart = { draggingIdx = idx; draggingPage = 1 },
                                        onDragEnd = { draggingIdx = -1; draggingPage = -1 },
                                        onDragCancel = { draggingIdx = -1; draggingPage = -1 },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val threshold = 120f
                                            if (dragAmount.x > threshold && idx % 2 == 0) onSwapApps(idx, idx + 1)
                                            else if (dragAmount.x < -threshold && idx % 2 != 0) onSwapApps(idx, idx - 1)
                                            else if (dragAmount.y > threshold && idx < 4) onSwapApps(idx, idx + 2)
                                            else if (dragAmount.y < -threshold && idx > 1) onSwapApps(idx, idx - 2)
                                        }
                                    )
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
        // ÁREA DE EDIÇÃO
Column(modifier = Modifier.wrapContentHeight().fillMaxWidth()) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onToggleEdit,
            color = if (isEditing) theme.mainColor else theme.backgroundColor,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(3.dp, theme.mainColor),
            modifier = Modifier.defaultMinSize(minWidth = 120.dp, minHeight = 48.dp)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                AutoScaleText(
                    text = if (isEditing) "CONCLUIR" else "MODO EDIÇÃO",
                    color = if (isEditing) theme.backgroundColor else theme.mainColor,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
                repeat(2) { idx ->
                    val color = if (pagerState.currentPage == idx) theme.mainColor else Color.Gray
                    Box(Modifier.padding(6.dp).size(12.dp).clip(CircleShape).background(color))
                }
            }
            Surface(modifier = Modifier.fillMaxWidth(), color = theme.backgroundColor) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FooterButton("CÂMERA", Icons.Default.CameraAlt, Modifier.weight(1f), onCameraClick)
                    FooterButton("ACESSO", Icons.Default.AccessibilityNew, Modifier.weight(1f), onAccessibilityClick)
                    FooterButton("MENU", Icons.Default.Apps, Modifier.weight(1f), onNavigateToApps)
                    FooterButton("CONFIG.", Icons.Default.Settings, Modifier.weight(1f), onNavigateToSettings)
                }
            }
        }
    }
}

@Composable
fun FooterButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    
    val bgColor = if (isPressed && theme.showCards) theme.mainColor else theme.backgroundColor
    val contentColor = if (isPressed && theme.showCards) theme.backgroundColor else theme.mainColor

    Surface(
        modifier = modifier
            .height(84.dp)
            .clickable(interactionSource = interactionSource, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        border = if (theme.showCards) BorderStroke(2.dp, theme.mainColor) else null
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(4.dp))
            AutoScaleText(label, contentColor, 12, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        }
    }
}

@Composable
fun ContactMiniCard(contact: ManualContact, onCallClick: (String) -> Unit, onWhatsAppClick: (String) -> Unit, isEditing: Boolean, onRemove: () -> Unit, onLongClick: () -> Unit) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
            .pointerStacking()
            .progressiveHapticLongPress { onLongClick() },
        color = theme.backgroundColor,
        shape = RoundedCornerShape(16.dp),
        border = if (theme.showCards) BorderStroke(2.dp, theme.mainColor) else null
    ) {
        Box {
            Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                AutoScaleText(text = contact.name, color = theme.mainColor, baseFontSize = 14, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconButton(onClick = { onCallClick(contact.number) }, modifier = Modifier.size(44.dp).background(theme.mainColor, CircleShape)) {
                        Icon(Icons.Default.Phone, null, tint = theme.backgroundColor, modifier = Modifier.size(24.dp))
                    }
                    IconButton(onClick = { onWhatsAppClick(contact.number) }, modifier = Modifier.size(44.dp).background(Color(0xFF25D366), CircleShape)) {
                        Icon(Icons.Default.Message, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
            if (isEditing) {
                Box(modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(32.dp).clip(CircleShape).background(Color.Red).border(2.dp, Color.Black, CircleShape).clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onRemove() }, contentAlignment = Alignment.Center) {
                    Text("X", color = Color.White, fontWeight = FontWeight.Black)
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
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }

    // OTIMIZAÇÃO: Debounce de 200ms para evitar sobrecarga na busca em celulares lentos
    LaunchedEffect(searchQuery) {
        delay(200L)
        debouncedQuery = searchQuery
    }

    Column(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
        // --- BOTÃO VOLTAR COMPACTO (BARRA HORIZONTAL NO TOPO) ---
        HorizontalBarButton(
            label = "VOLTAR",
            icon = Icons.Default.ArrowBack,
            modifier = Modifier.padding(8.dp),
            onClick = onBack
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("BUSCAR...", color = theme.mainColor.copy(0.5f)) },
            textStyle = TextStyle(fontWeight = FontWeight.Black, color = theme.mainColor, fontSize = 20.sp),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = theme.mainColor, unfocusedBorderColor = theme.mainColor.copy(0.5f), cursorColor = theme.mainColor)
        )

        val filteredApps = remember(debouncedQuery, installedApps) {
            installedApps.filter { it.name.contains(debouncedQuery, ignoreCase = true) }
        }

        // GRID DE 2 COLUNAS (ALINHAMENTO BLINDADO E GEOMETRIA UNIFICADA)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(16.dp)
        ) {
            items(items = filteredApps, key = { it.packageName }) { app ->
                UnifiedSquareCard(
                    label = app.name,
                    icon = app.icon,
                    isSmall = true
                ) {
                    onAppSelect(app)
                }
            }
        }
        
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun HorizontalBarButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val theme = LocalHighContrastColors.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val bgColor = if (isPressed && theme.showCards) theme.mainColor else theme.backgroundColor
    val contentColor = if (isPressed && theme.showCards) theme.backgroundColor else theme.mainColor

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .clickable(interactionSource = interactionSource, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        border = if (theme.showCards) BorderStroke(2.dp, theme.mainColor) else null
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            AutoScaleText(
                text = label,
                color = contentColor,
                baseFontSize = 18,
                modifier = Modifier.wrapContentWidth()
            )
        }
    }
}

@Composable
fun SettingsScreen(currentTheme: HighContrastColors, onThemeChange: (HighContrastColors) -> Unit, onBack: () -> Unit) {
    val presets = listOf(
        "TEMA AMARELO" to HighContrastPresets.CyberYellow,
        "TEMA BRANCO" to HighContrastPresets.StarkWhite,
        "TEMA VERDE" to HighContrastPresets.NeonGreen,
        "TEMA AZUL" to HighContrastPresets.ElectricCyan,
        "TEMA LARANJA" to HighContrastPresets.SafetyOrange,
        "TEMA MAGENTA" to HighContrastPresets.CyberMagenta,
        "TEMA ROXO" to HighContrastPresets.ElectricViolet,
        "TEMA VERMELHO" to HighContrastPresets.SafetyRed,
        "MODO LIMPO" to HighContrastPresets.ModoLimpo
    )

    LazyColumn(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("ESTILO VISUAL", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black) }
        
        items(presets) { (name, preset) ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onThemeChange(preset) }.border(if(preset.showCards) 2.dp else 0.dp, preset.mainColor, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(preset.mainColor))
                Spacer(Modifier.width(12.dp))
                Text(name, color = if(currentTheme.backgroundColor == Color.White) Color.Black else Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        }
        item {
            HorizontalBarButton(
                label = "SALVAR E VOLTAR",
                icon = Icons.Default.Check,
                onClick = onBack
            )
        }
    }
}

private val iconCache = mutableMapOf<String, ImageBitmap>()

private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
private val cacheSize = maxMemory / 8
private val iconCache = object : android.util.LruCache<String, ImageBitmap>(cacheSize) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4) / 1024
}

fun getIcon(context: android.content.Context, pkg: String): ImageBitmap {
    iconCache.get(pkg)?.let { return it }
    val targetSize = 128
    return try {
        val drawable = context.packageManager.getApplicationIcon(pkg)
        val bmp = drawable.toBitmap()
        val scaledBmp = android.graphics.Bitmap.createScaledBitmap(bmp, targetSize, targetSize, true)
        val icon = scaledBmp.asImageBitmap()
        iconCache.put(pkg, icon)
        icon
    } catch (e: Exception) {
        // Retorna um bitmap transparente padrão em caso de erro para o app não fechar
        android.graphics.Bitmap.createBitmap(targetSize, targetSize, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
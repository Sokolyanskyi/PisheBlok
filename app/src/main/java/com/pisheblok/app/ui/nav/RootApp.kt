package com.pisheblok.app.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.LunchDining
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pisheblok.app.PisheBlokApp
import com.pisheblok.app.R
import com.pisheblok.app.auth.AuthState
import com.pisheblok.app.data.model.Section
import com.pisheblok.app.sync.SyncStatus
import com.pisheblok.app.ui.auth.AuthScreen
import com.pisheblok.app.ui.catalog.CatalogScreen
import com.pisheblok.app.ui.components.FridgeMark
import com.pisheblok.app.ui.components.LocalAppContainer
import com.pisheblok.app.ui.locations.LocationsScreen
import com.pisheblok.app.ui.motion.LocalMotionEnabled
import com.pisheblok.app.ui.motion.components.PillTab
import com.pisheblok.app.ui.motion.components.SpringPillNav
import com.pisheblok.app.ui.motion.rememberMotionEnabled
import com.pisheblok.app.ui.shopping.ShoppingScreen
import com.pisheblok.app.ui.theme.LocalSchemeState
import com.pisheblok.app.ui.theme.ThemeScheme
import com.pisheblok.app.ui.theme.previewColors
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private object Routes {
    const val FOOD = "food"
    const val SHOPPING = "shopping"
    const val CHEM = "chem"
    const val CATALOG = "catalog"
}

private data class MainTabSpec(val route: String, val icon: ImageVector, val labelRes: Int)

private val mainTabs = listOf(
    MainTabSpec(Routes.FOOD, Icons.Rounded.LunchDining, R.string.tab_food),
    MainTabSpec(Routes.SHOPPING, Icons.Rounded.ShoppingCart, R.string.tab_shopping),
    MainTabSpec(Routes.CHEM, Icons.Rounded.Science, R.string.tab_chem),
    MainTabSpec(Routes.CATALOG, Icons.Rounded.Inventory2, R.string.tab_catalog),
)

@Composable
fun RootApp() {
    val container = (LocalContext.current.applicationContext as PisheBlokApp).container
    val authState by container.auth.state.collectAsStateWithLifecycle()
    val motionOn = rememberMotionEnabled()

    CompositionLocalProvider(
        LocalAppContainer provides container,
        LocalMotionEnabled provides motionOn,
    ) {
        val needsAuth = authState.cloudReady && authState.user == null

        // Спецификации переходов захватываются ДО лямбд: внутри
        // transitionSpec/AnimatedContent-лямбд вызывать @Composable нельзя.
        val authFadeIn = if (motionOn) tween<Float>(260) else snap<Float>()
        val authFadeOut = if (motionOn) tween<Float>(200) else snap<Float>()

        AnimatedContent(
            targetState = needsAuth,
            transitionSpec = {
                fadeIn(authFadeIn) togetherWith fadeOut(authFadeOut)
            },
            label = "root",
        ) { auth ->
            if (auth) {
                AuthScreen(container)
            } else {
                MainScaffold()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainScaffold() {
    val container = LocalAppContainer.current
    val authState by container.auth.state.collectAsStateWithLifecycle()
    val syncStatus by container.sync.status.collectAsStateWithLifecycle()
    val motionOn = LocalMotionEnabled.current

    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { mainTabs.size })
    val shoppingIndex = mainTabs.indexOfFirst { it.route == Routes.SHOPPING }

    // Соседнюю страницу докручиваем пружиной; далёкую ставим сразу —
    // пролёт через все страницы выглядит мельтешением и стоит кадров.
    val tabScroll: AnimationSpec<Float> = if (motionOn)
        spring(dampingRatio = 0.85f, stiffness = 320f)
    else snap()

    val selectTab: (String) -> Unit = { route ->
        val index = mainTabs.indexOfFirst { it.route == route }
        if (index >= 0 && index != pagerState.currentPage) {
            scope.launch {
                if ((index - pagerState.currentPage).absoluteValue == 1) {
                    pagerState.animateScrollToPage(index, animationSpec = tabScroll)
                } else {
                    pagerState.scrollToPage(index)
                }
            }
        }
    }

    // Раньше «назад» разбирал стек навигации: с любой вкладки возвращает на первую.
    BackHandler(enabled = pagerState.currentPage != 0) {
        scope.launch { pagerState.animateScrollToPage(0, animationSpec = tabScroll) }
    }

    // Из LocationsScreen («перейти к покупкам») ведём пейджер, а не навигацию.
    val goToShopping: () -> Unit = {
        scope.launch { pagerState.animateScrollToPage(shoppingIndex, animationSpec = tabScroll) }
    }

    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }

    // Уведомления просим не на старте, а после первого полезного действия:
    // когда пользователь впервые открыл список покупок. Один раз, с объяснением.
    val context = LocalContext.current
    val notifPrefs = remember {
        context.getSharedPreferences("pisheblok_settings", android.content.Context.MODE_PRIVATE)
    }
    var showNotifRationale by rememberSaveable { mutableStateOf(false) }
    val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(pagerState.currentPage) {
        val canAsk = android.os.Build.VERSION.SDK_INT >= 33 &&
            !notifPrefs.getBoolean("notif_asked", false) &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (mainTabs[pagerState.currentPage].route == Routes.SHOPPING && canAsk) {
            // Фиксируем факт вопроса сразу: отказ не должен всплывать снова.
            notifPrefs.edit().putBoolean("notif_asked", true).apply()
            showNotifRationale = true
        }
    }

    // imePadding: при edge-to-edge окно не ресайзится под клавиатуру,
    // поэтому поднимаем всё приложение на высоту IME.
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            MainTopBar(
                authState = authState,
                syncStatus = syncStatus,
                onLanguage = { showLanguageDialog = true },
                onTheme = { showThemeDialog = true },
                onSignOut = { container.auth.signOut() },
            )
        },
        bottomBar = {
            SpringPillNav(
                tabs = mainTabs.map { PillTab(it.route, stringResource(it.labelRes), it.icon) },
                selectedRoute = mainTabs[pagerState.currentPage].route,
                onSelect = { tab -> selectTab(tab.route) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!authState.cloudReady) {
                LocalModeBanner()
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { mainTabs[it].route },
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    // Один свайп — одна вкладка: без перескока через страницу.
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                ),
            ) { page ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (motionOn) {
                                // Лёгкая глубина: уходящая страница чуть гаснет,
                                // приходящая проявляется. Читается в слое, без
                                // рекомпозиции на кадр.
                                val distance = (
                                    (pagerState.currentPage - page) +
                                        pagerState.currentPageOffsetFraction
                                ).absoluteValue.coerceIn(0f, 1f)
                                alpha = 1f - 0.12f * distance
                            }
                        },
                ) {
                    when (mainTabs[page].route) {
                        Routes.FOOD -> LocationsScreen(
                            section = Section.FOOD,
                            title = stringResource(R.string.food_title),
                            onGoShopping = goToShopping,
                        )
                        Routes.SHOPPING -> ShoppingScreen()
                        Routes.CHEM -> LocationsScreen(
                            section = Section.CHEM,
                            title = stringResource(R.string.chem_title),
                            onGoShopping = goToShopping,
                        )
                        Routes.CATALOG -> CatalogScreen()
                    }
                }
            }
        }
    }

    if (showNotifRationale) {
        AlertDialog(
            onDismissRequest = { showNotifRationale = false },
            title = { Text(stringResource(R.string.notif_rationale_title)) },
            text = { Text(stringResource(R.string.notif_rationale_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showNotifRationale = false
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) { Text(stringResource(R.string.notif_allow)) }
            },
            dismissButton = {
                TextButton(onClick = { showNotifRationale = false }) {
                    Text(stringResource(R.string.notif_later))
                }
            },
        )
    }
    if (showLanguageDialog) {
        LanguageDialog(onDismiss = { showLanguageDialog = false })
    }
    if (showThemeDialog) {
        ThemeDialog(onDismiss = { showThemeDialog = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    authState: AuthState,
    syncStatus: SyncStatus,
    onLanguage: () -> Unit,
    onTheme: () -> Unit,
    onSignOut: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val syncing = syncStatus is SyncStatus.Syncing
    val motionOn = LocalMotionEnabled.current

    // Вращение «облака» — постоянный Animatable вместо пересоздаваемого
    // infinite-перехода: без телепорта иконки с ~300° на 0° при окончании
    // синка и без рестарта с нуля при каждом новом синке.
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(syncing, motionOn) {
        if (!motionOn) {
            rotation.snapTo(0f)
            return@LaunchedEffect
        }
        if (syncing) {
            while (isActive) {
                // Защита от накопления float: раз в цикл нормализуем угол.
                if (rotation.value >= 360_000f) rotation.snapTo(rotation.value % 360f)
                rotation.animateTo(
                    rotation.value + 360f,
                    tween(1200, easing = LinearEasing),
                )
            }
        } else {
            // Докрутить до ближайшей «верха» — иконка останавливается ровно.
            val tail = rotation.value % 360f
            if (tail != 0f) {
                rotation.animateTo(
                    rotation.value + (360f - tail),
                    tween(200, easing = LinearEasing),
                )
            }
        }
    }

    val syncIcon = when {
        !authState.cloudReady -> Icons.Rounded.CloudOff
        syncStatus is SyncStatus.Syncing -> Icons.Rounded.CloudSync
        syncStatus is SyncStatus.Ok -> Icons.Rounded.CloudDone
        syncStatus is SyncStatus.Offline -> Icons.Rounded.CloudOff
        syncStatus is SyncStatus.Error -> Icons.Rounded.SyncProblem
        else -> Icons.Rounded.CloudQueue
    }

    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Логотип-кружок на лайме: фирменный холодильник, как на
                // launcher-иконке, только инвертированный (графит на лайме).
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        FridgeMark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.app_name),
                    // Бренд — логотип, а не заголовок: он не должен
                    // конкурировать с H1 секции.
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            // Статус синхронизации читается цветом, а не только формой иконки.
            val syncTint = when {
                syncStatus is SyncStatus.Error -> MaterialTheme.colorScheme.error
                syncStatus is SyncStatus.Offline -> MaterialTheme.colorScheme.tertiary
                syncStatus is SyncStatus.Syncing -> MaterialTheme.colorScheme.primary
                !authState.cloudReady -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val syncState = when {
                !authState.cloudReady -> stringResource(R.string.sync_state_local)
                syncStatus is SyncStatus.Syncing -> stringResource(R.string.sync_state_syncing)
                syncStatus is SyncStatus.Ok -> stringResource(R.string.sync_state_ok)
                syncStatus is SyncStatus.Offline -> stringResource(R.string.sync_state_offline)
                syncStatus is SyncStatus.Error -> stringResource(R.string.sync_state_error)
                else -> stringResource(R.string.sync_state_ok)
            }
            Icon(
                syncIcon,
                contentDescription = stringResource(R.string.cd_sync),
                tint = syncTint,
                // rotationZ читается в graphicsLayer — без рекомпозиции на кадр.
                modifier = Modifier
                    .padding(end = 4.dp)
                    .graphicsLayer { rotationZ = rotation.value }
                    .semantics { stateDescription = syncState },
            )
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.Person, contentDescription = stringResource(R.string.cd_account))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        enabled = false,
                        text = {
                            Text(
                                authState.user?.email ?: stringResource(R.string.sync_mode_off),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        onClick = {},
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.theme_title)) },
                        leadingIcon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onTheme()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.language_title)) },
                        leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onLanguage()
                        },
                    )
                    if (authState.user != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.account_sign_out)) },
                            leadingIcon = { Icon(Icons.Rounded.Logout, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onSignOut()
                            },
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Composable
private fun LocalModeBanner() {
    // Баннер влетает на пружине сверху и мягко уходит — не «мигает».
    val motionOn = LocalMotionEnabled.current
    val sizeSpec = if (motionOn)
        androidx.compose.animation.core.spring<IntSize>(dampingRatio = 0.75f, stiffness = 400f)
    else androidx.compose.animation.core.snap<IntSize>()
    val fadeSpec = if (motionOn)
        androidx.compose.animation.core.spring<Float>(dampingRatio = 0.75f, stiffness = 400f)
    else androidx.compose.animation.core.snap<Float>()
    androidx.compose.animation.AnimatedVisibility(
        visible = true,
        enter = androidx.compose.animation.expandVertically(sizeSpec) +
            androidx.compose.animation.fadeIn(fadeSpec),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.sync_banner_local), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private enum class LangChoice(val tag: String?) {
    SYSTEM(null), RU("ru"), UK("uk"), EN("en")
}

@Composable
private fun LanguageDialog(onDismiss: () -> Unit) {
    val current = currentLangChoice()
    var selection by rememberSaveable { mutableStateOf(current.name) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_title)) },
        text = {
            Column {
                LangChoice.entries.forEach { choice ->
                    val label = when (choice) {
                        LangChoice.SYSTEM -> stringResource(R.string.language_system)
                        LangChoice.RU -> "Русский"
                        LangChoice.UK -> "Українська"
                        LangChoice.EN -> "English"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selection == choice.name,
                                role = Role.RadioButton,
                            ) { selection = choice.name },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selection == choice.name, onClick = null)
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val choice = LangChoice.entries.firstOrNull { it.name == selection } ?: LangChoice.SYSTEM
                AppCompatDelegate.setApplicationLocales(
                    choice.tag?.let { LocaleListCompat.forLanguageTags(it) }
                        ?: LocaleListCompat.getEmptyLocaleList()
                )
                onDismiss()
            }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private fun currentLangChoice(): LangChoice {
    val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags().lowercase()
    return when {
        tags.startsWith("ru") -> LangChoice.RU
        tags.startsWith("uk") -> LangChoice.UK
        tags.startsWith("en") -> LangChoice.EN
        else -> LangChoice.SYSTEM
    }
}

private fun ThemeScheme.nameRes(): Int = when (this) {
    ThemeScheme.NEON -> R.string.scheme_neon
    ThemeScheme.TERRACOTTA -> R.string.scheme_terracotta
    ThemeScheme.EMERALD -> R.string.scheme_emerald
    ThemeScheme.OCEAN -> R.string.scheme_ocean
    ThemeScheme.LAVANDER -> R.string.scheme_lavander
    ThemeScheme.STRAWBERRY -> R.string.scheme_strawberry
    ThemeScheme.SKY -> R.string.scheme_sky
    ThemeScheme.LIME -> R.string.scheme_lime
    ThemeScheme.INDIGO -> R.string.scheme_indigo
    ThemeScheme.COFFEE -> R.string.scheme_coffee
    ThemeScheme.SLATE -> R.string.scheme_slate
}

/** Курируемые палитры в диалоге; остальные прячутся за «Ещё». */
private val CURATED_SCHEMES = listOf(
    ThemeScheme.NEON,
    ThemeScheme.TERRACOTTA,
    ThemeScheme.EMERALD,
    ThemeScheme.OCEAN,
    ThemeScheme.LAVANDER,
)

@Composable
private fun ThemeDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val schemeState = LocalSchemeState.current
    val modeState = com.pisheblok.app.ui.theme.LocalThemeMode.current
    // Снимок для отката: выбор применяется сразу (live-preview на живом UI),
    // «Отмена» возвращает исходную тему.
    val originalScheme = remember { schemeState.value }
    val originalMode = remember { modeState.value }
    var selection by rememberSaveable { mutableStateOf(originalScheme.name) }
    var modeSelection by rememberSaveable { mutableStateOf(originalMode.name) }
    var expanded by rememberSaveable { mutableStateOf(false) }

    fun previewMode(name: String) {
        modeSelection = name
        com.pisheblok.app.ui.theme.ThemeMode.entries.firstOrNull { it.name == name }
            ?.let { modeState.value = it }
    }

    fun previewScheme(name: String) {
        selection = name
        ThemeScheme.entries.firstOrNull { it.name == name }?.let { schemeState.value = it }
    }

    fun cancel() {
        schemeState.value = originalScheme
        modeState.value = originalMode
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = { cancel() },
        title = { Text(stringResource(R.string.theme_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                // ---------- режим светлоты ----------
                Text(
                    stringResource(R.string.mode_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                com.pisheblok.app.ui.theme.ThemeMode.entries.forEach { choice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = modeSelection == choice.name,
                                role = Role.RadioButton,
                            ) { previewMode(choice.name) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // RadioButton без своего onClick: один фокусируемый узел на вариант.
                        RadioButton(
                            selected = modeSelection == choice.name,
                            onClick = null,
                        )
                        Text(
                            stringResource(
                                when (choice) {
                                    com.pisheblok.app.ui.theme.ThemeMode.SYSTEM -> R.string.mode_system
                                    com.pisheblok.app.ui.theme.ThemeMode.LIGHT -> R.string.mode_light
                                    com.pisheblok.app.ui.theme.ThemeMode.DARK -> R.string.mode_dark
                                }
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                // ---------- палитра ----------
                Text(
                    stringResource(R.string.palette_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                val schemes = if (expanded) ThemeScheme.entries else CURATED_SCHEMES
                schemes.forEach { choice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selection == choice.name,
                                role = Role.RadioButton,
                            ) { previewScheme(choice.name) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            choice.previewColors().forEach { color ->
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .background(color, CircleShape)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        RadioButton(selected = selection == choice.name, onClick = null)
                        Text(stringResource(choice.nameRes()), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(stringResource(if (expanded) R.string.scheme_less else R.string.scheme_more))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // Выбор уже применён live-preview'ом — остаётся сохранить его.
                com.pisheblok.app.ui.theme.ThemePrefs.save(context, schemeState.value)
                com.pisheblok.app.ui.theme.ThemePrefs.saveMode(context, modeState.value)
                onDismiss()
            }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = { cancel() }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

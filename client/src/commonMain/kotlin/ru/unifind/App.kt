package ru.unifind

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

val tabs = listOf(Screen.Feed, Screen.Mine, Screen.Claims, Screen.Profile)
val navIcons = listOf(Icons.Rounded.GridView, Icons.Rounded.Bookmarks, Icons.Rounded.MailOutline, Icons.Rounded.PersonOutline)
val navLabels = listOf("Лента", "Мои вещи", "Заявки", "Профиль")
val AndroidLayout = staticCompositionLocalOf { false }
val Compact = staticCompositionLocalOf { false }

private val Screen.canCreatePost get() = this == Screen.Feed || this == Screen.Mine
private val createButtonSize = 56.dp
private val createButtonMargin = 16.dp
internal val createButtonClearance = createButtonSize + createButtonMargin * 2

@Composable
fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(39.dp).clip(RoundedCornerShape(13.dp)).background(Purple), Alignment.Center) {
            Icon(Icons.Rounded.TravelExplore, null, Modifier.size(27.dp), White)
        }
        Text("UniFind", fontSize = 25.sp, letterSpacing = (-.8).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Action(
    label: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    color: Color = Purple,
    click: () -> Unit,
) {
    Button(
        onClick = click,
        modifier = modifier.heightIn(min = 47.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(curve)
            .background(White)
            .border(1.dp, Edge, curve)
            .padding(if (Compact.current) 17.dp else 25.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = body,
    )
}

@Composable
fun Heading(text: String) = Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp)

@Composable
fun Hint(text: String) = Text(text, color = Sub, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Message(m: ClientModel) {
    val error = m.error.value
    val info = m.notice.value
    if (error.isBlank() && info.isBlank()) return
    val color = if (error.isNotBlank()) Red else Mint
    Row(
        Modifier.fillMaxWidth().background(color.copy(.08f), RoundedCornerShape(14.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (error.isBlank()) Icons.Rounded.CheckCircle else Icons.Rounded.Info, null, tint = color)
        Text(error.ifBlank { info }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
fun Avatar(m: ClientModel) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(Lilac), Alignment.Center) {
        Text(
            m.user
                ?.name
                ?.take(1)
                ?.uppercase()
                .orEmpty(),
            fontWeight = FontWeight.Bold,
            color = Purple,
            fontSize = 20.sp,
        )
    }
}

@Composable
private fun Navigation(m: ClientModel) {
    if (Compact.current) {
        NavigationBar(containerColor = White, tonalElevation = 0.dp, windowInsets = WindowInsets(0)) {
            tabs.forEachIndexed { i, page ->
                NavigationBarItem(
                    m.screen == page,
                    { if (page != m.screen) m.go(page) },
                    icon = { Icon(navIcons[i], null) },
                    label = { Text(navLabels[i]) },
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = Purple,
                            selectedTextColor = Purple,
                            indicatorColor = Lilac,
                            unselectedTextColor = Sub,
                            unselectedIconColor = Sub,
                        ),
                )
            }
        }
    } else {
        Column(
            Modifier
                .width(226.dp)
                .fillMaxHeight()
                .background(White)
                .padding(horizontal = 17.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.padding(start = 10.dp, bottom = 29.dp)) { Brand() }
                tabs.forEachIndexed { i, page ->
                    if (page == Screen.Profile) return@forEachIndexed
                    val selected = m.screen == page
                    val color by animateColorAsState(if (selected) Purple else Sub)
                    val background by animateColorAsState(if (selected) Lilac else White, tween(180))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(background)
                            .clickable { if (!selected) m.go(page) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(navIcons[i], null, tint = color)
                        Text(navLabels[i], fontWeight = FontWeight.SemiBold, color = color)
                    }
                }
            }
            HorizontalDivider(color = Edge)
            val profile = m.screen == Screen.Profile
            val tint by animateColorAsState(if (profile) Lilac else White, tween(180))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(curve)
                    .background(tint)
                    .clickable(onClickLabel = "Открыть профиль") { if (!profile) m.go(Screen.Profile) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Avatar(m)
                Column(Modifier.weight(1f)) {
                    Text(m.user?.name.orEmpty(), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Мой профиль", color = if (profile) Purple else Sub, fontSize = 12.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = if (profile) Purple else Sub)
            }
        }
    }
}

@Composable
private fun Top(
    m: ClientModel,
    screen: Screen,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (m.canBack || screen == Screen.Detail) IconButton(onClick = m::back, enabled = screen == m.screen) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        Text(
            screen.title,
            Modifier.weight(1f),
            fontSize = if (Compact.current) 21.sp else 28.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 30.sp,
            letterSpacing = (-.5).sp,
        )
        if (screen.refreshable) {
            IconButton(onClick = m::requestRefresh, enabled = !m.loading.value && screen == m.screen) { Icon(Icons.Rounded.Refresh, "Обновить", tint = Sub) }
        }
        if (screen.canCreatePost && !AndroidLayout.current) {
            if (Compact.current) {
                FilledIconButton(onClick = { m.go(Screen.Create) }) { Icon(Icons.Rounded.Add, "Добавить объявление") }
            } else {
                Action("Разместить", Icons.Rounded.Add) { m.go(Screen.Create) }
            }
        }
    }
}

private const val DETAIL_SCALE = .76f
private const val DETAIL_DURATION = 320
private val reverseDetailEasing = Easing { t -> 1f - FastOutSlowInEasing.transform(1f - t) }

@Composable
private fun PageTransition(
    screen: Screen,
    body: @Composable () -> Unit,
) {
    val previous = remember { mutableStateOf(screen) }
    val androidTab = AndroidLayout.current && screen in tabs
    key(screen) {
        val progress = remember { Animatable(0f) }
        val direction =
            remember {
                val from = previous.value
                when {
                    androidTab && from == screen -> 0
                    screen in tabs && from in tabs -> if (tabs.indexOf(screen) < tabs.indexOf(from)) -1 else 1
                    screen in tabs || screen == Screen.Login || (screen == Screen.Detail && from !in tabs) -> -1
                    else -> 1
                }
            }
        LaunchedEffect(Unit) {
            previous.value = screen
            progress.animateTo(1f, tween(240, easing = LinearOutSlowInEasing))
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = direction * 22.dp.toPx() * (1f - progress.value)
                alpha = .35f + .65f * progress.value
            },
            contentAlignment = Alignment.TopCenter,
        ) { body() }
    }
}

@Composable
internal fun LoadingCards(small: Boolean) {
    val pulse by rememberInfiniteTransition().animateFloat(
        .45f,
        .9f,
        infiniteRepeatable(tween(840), RepeatMode.Reverse),
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(3) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(White, curve)
                    .padding(14.dp)
                    .graphicsLayer { alpha = pulse },
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(if (small) 78.dp else 98.dp).background(Edge, RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.fillMaxWidth(.32f).height(16.dp).background(Lilac, curve))
                    Box(Modifier.fillMaxWidth(.78f).height(14.dp).background(Edge, curve))
                    Box(Modifier.fillMaxWidth(.55f).height(12.dp).background(Edge, curve))
                }
            }
        }
    }
}

@Composable
private fun Page(
    m: ClientModel,
    mobile: Boolean,
    grid: LazyGridState,
    screen: Screen = m.screen,
) {
    val wide = screen == Screen.Feed || screen == Screen.Mine
    val current = screen == m.screen
    val slow = remember(m.loading.value) { mutableStateOf(false) }
    if (m.loading.value) {
        LaunchedEffect(Unit) {
            delay(180)
            slow.value = true
        }
    }
    Column(
        Modifier
            .fillMaxHeight()
            .widthIn(max = if (wide) 1180.dp else 760.dp)
            .fillMaxWidth()
            .padding(horizontal = if (mobile) 16.dp else 32.dp)
            .padding(top = if (mobile) 2.dp else 14.dp),
    ) {
        Top(m, screen)
        if (current && screen !in listOf(Screen.Create, Screen.Edit, Screen.Apply)) Message(m)
        Box(Modifier.fillMaxWidth().height(6.dp), Alignment.Center) {
            if (current && slow.value && m.refreshState.value == RefreshState.Idle) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
        }
        val scroll = rememberScrollState()
        RefreshArea(m, screen, atTop = { if (wide) !grid.canScrollBackward else !scroll.canScrollBackward }) {
            when {
                current && m.readFailed.value && screen != Screen.Profile -> Action("Повторить загрузку", Icons.Rounded.Refresh) { m.requestRefresh() }
                wide -> Feed(m, grid, showLoading = slow.value)
                current && m.loading.value && !m.hasResults.value -> if (slow.value) LoadingCards(mobile)
                else ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (screen) {
                            Screen.Profile -> Profile(m)
                            Screen.Detail -> Details(m)
                            Screen.Claims -> MyClaims(m)
                            else -> Editor(m)
                        }
                    }
            }
        }
    }
}

@Composable
private fun Content(m: ClientModel) {
    if (m.restoring.value) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator()
                Hint("Входим в UniFind…")
            }
        }
        return
    }
    if (m.user == null) {
        PageTransition(m.screen) { Auth(m) }
        return
    }
    val mobile = Compact.current
    Row(Modifier.fillMaxSize()) {
        if (!mobile) Navigation(m)
        val grid = remember(m.rootScreen) { LazyGridState() }
        val android = AndroidLayout.current
        val detail = android && m.screen == Screen.Detail
        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            if (!detail) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        PageTransition(m.screen) { Page(m, mobile, grid) }
                        if (android && m.screen.canCreatePost && !m.showFilters.value) {
                            FloatingActionButton(
                                onClick = { m.go(Screen.Create) },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(createButtonMargin).size(createButtonSize),
                                containerColor = Purple,
                                contentColor = White,
                            ) {
                                Icon(Icons.Rounded.Add, "Добавить объявление", Modifier.size(28.dp))
                            }
                        }
                    }
                    if (mobile && !m.canBack) Navigation(m)
                }
            }
            if (android && (detail || m.screen in tabs)) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = detail,
                    enter =
                        scaleIn(initialScale = DETAIL_SCALE, animationSpec = tween(DETAIL_DURATION, easing = FastOutSlowInEasing)) +
                            fadeIn(tween(DETAIL_DURATION / 2)),
                    exit =
                        scaleOut(targetScale = DETAIL_SCALE, animationSpec = tween(DETAIL_DURATION, easing = reverseDetailEasing)) +
                            fadeOut(tween(DETAIL_DURATION / 2, delayMillis = DETAIL_DURATION / 2, easing = reverseDetailEasing)),
                ) {
                    Box(Modifier.fillMaxSize().background(Ice), contentAlignment = Alignment.TopCenter) {
                        Page(m, mobile, grid, Screen.Detail)
                        if (!detail) {
                            // The departing card must no longer accept taps.
                            Box(
                                Modifier.matchParentSize().pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun App(
    m: ClientModel,
    androidLayout: Boolean = false,
) {
    MaterialTheme(
        colorScheme =
            lightColorScheme(
                primary = Purple,
                secondary = Purple,
                background = Ice,
                surface = White,
                onSurface = Ink,
                onBackground = Ink,
                error = Red,
                outline = Sub,
                outlineVariant = Edge,
                onSurfaceVariant = Sub,
                surfaceContainerHigh = White,
            ),
    ) {
        Surface(color = Ice, contentColor = Ink, modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                CompositionLocalProvider(Compact provides (maxWidth < 840.dp), AndroidLayout provides androidLayout) {
                    Content(m)
                }
            }
        }
        val notice = m.notice.value
        LaunchedEffect(notice) {
            if (notice.isNotEmpty()) {
                delay(3800)
                m.notice.value = ""
            }
        }
        m.confirm.value?.let { ask ->
            AlertDialog(
                onDismissRequest = { m.confirm.value = null },
                title = { Text(ask.title) },
                text = { Text(ask.text) },
                dismissButton = { TextButton({ m.confirm.value = null }) { Text("Отмена") } },
                confirmButton = { TextButton(m::perform) { Text(ask.label, color = if (ask.path.endsWith("accept") || ask.path.endsWith("return")) Purple else Red) } },
            )
        }
        if (m.writing) {
            Dialog({}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
                Surface(shape = curve) {
                    Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
                        Text(m.operation.value)
                    }
                }
            }
        }
    }
}

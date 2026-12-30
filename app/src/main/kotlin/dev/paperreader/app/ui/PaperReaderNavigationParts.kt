package dev.paperreader.app.ui

import dev.paperreader.logic.provider.PaperRelation
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.paperreader.app.R
import dev.paperreader.app.extensions.CommunityThemeCatalog
import dev.paperreader.app.extensions.ExtensionInstallState
import dev.paperreader.app.importer.IncomingPaperReferencePayload
import dev.paperreader.app.importer.IncomingPaperReferenceRequest
import dev.paperreader.app.importer.IncomingPdfRequest
import dev.paperreader.app.ui.components.paperEndRule
import dev.paperreader.app.ui.components.paperTopRule
import dev.paperreader.app.ui.model.LocalPdfImportUiState
import dev.paperreader.app.ui.model.PaperDateFormat
import dev.paperreader.app.ui.theme.paperIconPainter
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.onSelectedFill
import dev.paperreader.app.ui.theme.selectedFill
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.plugin.VerifiedExtensionRelease

internal object AppRoutes {
    const val LIBRARY = "library"
    const val DISCOVER = "discover"
    const val UPDATES = "updates"
    const val HISTORY = "history"
    const val MORE = "more"
    const val MORE_APPEARANCE = "more/appearance"
    const val MORE_APP_LANGUAGE = "more/app-language"
    const val MORE_COLLECTIONS = "more/collections"
    const val MORE_TAGS = "more/tags"
    const val MORE_READING_IMPORTS = "more/reading-imports"
    const val MORE_UPDATES = "more/updates"
    const val MORE_DATA_BACKUP = "more/data-backup"
    const val MORE_SOURCES = "more/sources"
    const val MORE_MARKETPLACE = "more/marketplace"
    const val MORE_ABOUT = "more/about"
    const val MORE_DOWNLOAD_QUEUE = "more/download-queue"
    const val MORE_STATS = "more/stats"
    const val MORE_HIGHLIGHTS = "more/highlights"
    const val MORE_READ_LATER = "more/read-later"
    const val MORE_SETTINGS = "more/settings"
    const val MORE_LIBRARY_SETTINGS = "more/settings/library"
    const val MORE_READER_SETTINGS = "more/settings/reader"
    const val DETAIL = "detail/{workId}"
    fun detail(workId: String): String = "detail/${Uri.encode(workId)}"
    const val RELATED = "detail/{workId}/related/{relation}"
    fun related(workId: String, relation: PaperRelation): String =
        "detail/${Uri.encode(workId)}/related/${relation.name.lowercase()}"
    const val READ = "read/{workId}?annotationId={annotationId}"
    fun read(workId: String, annotationId: String? = null): String =
        "read/${Uri.encode(workId)}" + annotationId?.let { "?annotationId=${Uri.encode(it)}" }.orEmpty()
}

enum class TabletUiMode(
    val storageKey: String,
) {
    AUTOMATIC("automatic"),
    COMPACT("compact"),
    WIDE("wide"),
    ;

    fun usesWideShell(maxWidthDp: Int): Boolean = when (this) {
        AUTOMATIC -> maxWidthDp >= 600
        COMPACT -> false
        WIDE -> true
    }

    companion object {
        fun fromStorageKey(value: String?): TabletUiMode = entries
            .firstOrNull { it.storageKey == value }
            ?: AUTOMATIC
    }
}

@Immutable
internal data class ExtensionInstallBindings(
    val installStates: Map<String, ExtensionInstallState>,
    val onInstallExtension: (VerifiedExtensionRelease) -> Unit,
    val onDismissInstallState: (String) -> Unit,
    val refreshingStores: Boolean,
    val onRefreshStores: () -> Unit,
)

@Immutable
internal data class AppShellSettings(
    val preset: PaperThemePreset,
    val themeKey: String,
    val themeMode: PaperThemeMode,
    val dateFormat: PaperDateFormat,
    val relativeTimeEnabled: Boolean,
    val tabletUiMode: TabletUiMode,
    val showImagesInDescription: Boolean,
    val themeCatalog: CommunityThemeCatalog,
)

@Immutable
internal data class NotificationSettingsBindings(
    val automaticRefreshEnabled: Boolean,
    val notificationsAvailable: Boolean,
    val onAutomaticRefreshChange: suspend (Boolean) -> Boolean,
    val onOpenNotificationSettings: () -> Unit,
)

@Immutable
internal data class IncomingNavigationRequests(
    val incomingPdfRequest: IncomingPdfRequest?,
    val onIncomingPdfConsumed: (Long) -> Unit,
    val incomingPaperReferenceRequest: IncomingPaperReferenceRequest?,
    val onIncomingPaperReferenceConsumed: (Long) -> Unit,
    val openUpdatesRequestId: Long?,
    val onOpenUpdatesConsumed: (Long) -> Unit,
    val openExtensionsRequestId: Long?,
    val onOpenExtensionsConsumed: (Long) -> Unit,
    val openSearchRequestId: Long?,
    val onOpenSearchConsumed: (Long) -> Unit,
    val continueReadingRequestId: Long?,
    val onContinueReadingConsumed: (Long) -> Unit,
)

internal fun isMoreRoute(route: String?): Boolean =
    route == AppRoutes.MORE || route?.startsWith("${AppRoutes.MORE}/") == true

internal fun isPrimaryRoute(route: String?): Boolean = AppDestination.entries.any { it.route == route }

internal fun switchesRootTabs(fromRoute: String?, toRoute: String?): Boolean =
    isPrimaryRoute(fromRoute) && isPrimaryRoute(toRoute)

internal fun shouldShowPrimaryNavigation(route: String?): Boolean =
    route != AppRoutes.DETAIL && route?.startsWith("${AppRoutes.MORE}/") != true

internal const val PRIMARY_NAVIGATION_TEST_TAG = "primary-navigation"
internal const val PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX = "primary-navigation-hit-"
internal const val PRIMARY_NAVIGATION_ITEM_VISUAL_TEST_TAG_PREFIX = "primary-navigation-visual-"

internal fun isDestinationSelected(destination: AppDestination, currentRoute: String?): Boolean =
    if (destination == AppDestination.MORE) isMoreRoute(currentRoute) else currentRoute == destination.route

internal enum class AppDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    val icon: PaperIconKey,
) {
    LIBRARY(AppRoutes.LIBRARY, R.string.nav_library, PaperIconKey.LIBRARY),
    DISCOVER(AppRoutes.DISCOVER, R.string.nav_discover, PaperIconKey.SEARCH),
    UPDATES(AppRoutes.UPDATES, R.string.nav_updates, PaperIconKey.UPDATES),
    HISTORY(AppRoutes.HISTORY, R.string.nav_history, PaperIconKey.HISTORY),
    MORE(AppRoutes.MORE, R.string.nav_more, PaperIconKey.MORE_HORIZONTAL),
}

@Composable
internal fun IncomingPaperReferenceEffect(
    request: IncomingPaperReferenceRequest?,
    onNavigateToDiscover: () -> Unit,
    onSearch: (String) -> Unit,
    onInvalid: () -> Unit,
    onConsumed: (Long) -> Unit,
    awaitSources: suspend () -> Unit = {},
) {
    LaunchedEffect(request) {
        val current = request ?: return@LaunchedEffect
        when (val payload = current.payload) {
            is IncomingPaperReferencePayload.Valid -> {
                awaitSources()
                onNavigateToDiscover()
                onSearch(payload.reference.query)
            }
            IncomingPaperReferencePayload.Invalid -> onInvalid()
        }
        onConsumed(current.id)
    }
}

internal fun NavHostController.navigateToPrimaryDestination(route: String) {
    if (currentDestination?.route != route) {
        navigate(route) {
            popUpTo(AppRoutes.LIBRARY) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

internal fun NavHostController.navigateToMoreBranch(route: String) {
    val currentRoute = currentDestination?.route
    if (currentRoute == route) return
    if (!isMoreRoute(currentRoute)) navigate(AppRoutes.MORE) { launchSingleTop = true }
    navigate(route) {
        popUpTo(AppRoutes.MORE) { inclusive = false }
        launchSingleTop = true
    }
}

internal fun NavHostController.navigateToMoreChild(parentRoute: String, route: String) {
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo(parentRoute) { inclusive = false }
        launchSingleTop = true
    }
}

@Composable
internal fun AdaptiveAppShell(
    destinations: List<AppDestination>,
    currentRoute: String?,
    tabletUiMode: TabletUiMode = TabletUiMode.AUTOMATIC,
    showPrimaryNavigation: Boolean = true,
    onNavigate: (AppDestination) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(PaperTheme.tokens.canvas)) {
        if (!tabletUiMode.usesWideShell(maxWidth.value.toInt())) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = PaperTheme.tokens.canvas,
                contentWindowInsets = if (showPrimaryNavigation) {
                    ScaffoldDefaults.contentWindowInsets
                } else {
                    WindowInsets(0, 0, 0, 0)
                },
                bottomBar = {
                    if (showPrimaryNavigation) {
                        NavigationBar(
                            modifier = Modifier
                                .testTag(PRIMARY_NAVIGATION_TEST_TAG)
                                .paperTopRule(),
                            containerColor = PaperTheme.tokens.surface,
                            contentColor = PaperTheme.tokens.ink,
                            tonalElevation = 0.dp,
                        ) {
                            destinations.forEach { destination ->
                                PaperDestinationItem(
                                    modifier = Modifier.weight(1f),
                                    selected = isDestinationSelected(destination, currentRoute),
                                    onClick = { onNavigate(destination) },
                                    icon = destination.icon,
                                    label = stringResource(destination.labelRes),
                                    testKey = destination.route,
                                )
                            }
                        }
                    }
                },
            ) { padding -> content(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) }
        } else {
            val compactRail = maxHeight < 480.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (showPrimaryNavigation) {
                    NavigationRail(
                        modifier = Modifier.testTag(PRIMARY_NAVIGATION_TEST_TAG).paperEndRule(),
                        containerColor = PaperTheme.tokens.surface,
                        contentColor = PaperTheme.tokens.ink,
                        windowInsets = NavigationRailDefaults.windowInsets,
                    ) {
                        destinations.forEach { destination ->
                            PaperDestinationItem(
                                modifier = Modifier.padding(vertical = if (compactRail) 2.dp else 4.dp).width(80.dp),
                                selected = isDestinationSelected(destination, currentRoute),
                                onClick = { onNavigate(destination) },
                                icon = destination.icon,
                                label = stringResource(destination.labelRes),
                                testKey = destination.route,
                                itemHeight = if (compactRail) 56.dp else 72.dp,
                                visualPadding = PaddingValues(if (compactRail) 2.dp else 4.dp),
                            )
                        }
                    }
                }
                content(Modifier.weight(1f).fillMaxSize())
            }
        }
    }
}

@Composable
private fun PaperDestinationItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: PaperIconKey,
    label: String,
    modifier: Modifier = Modifier,
    testKey: String,
    itemHeight: Dp = 72.dp,
    visualPadding: PaddingValues = PaddingValues(4.dp),
) {
    val tokens = PaperTheme.tokens
    val hideVisibleLabel = LocalDensity.current.fontScale >= 1.35f
    val selection by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "primary navigation selection",
    )
    Box(
        modifier = modifier.height(itemHeight)
            .testTag("$PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX$testKey")
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(visualPadding)
                .testTag("$PRIMARY_NAVIGATION_ITEM_VISUAL_TEST_TAG_PREFIX$testKey")
                .drawBehind {
                    val radius = CornerRadius(tokens.cornerRadius.toPx())
                    drawRoundRect(lerp(Color.Transparent, tokens.selectedFill, selection), cornerRadius = radius)
                    val stroke = if (tokens.outlined) tokens.borderWidth.coerceAtLeast(1.dp).toPx() * selection else 0f
                    if (stroke > 0f) {
                        val inset = stroke / 2f
                        drawRoundRect(
                            color = tokens.border,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius = CornerRadius((radius.x - inset).coerceAtLeast(0f)),
                            style = Stroke(stroke),
                        )
                    }
                }
                .clipToBounds(),
        ) {
            val contentColor = ColorProducer { lerp(tokens.inkMuted, tokens.onSelectedFill, selection) }
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                val painter = paperIconPainter(icon)
                Spacer(
                    Modifier.size(24.dp)
                        .graphicsLayer {
                            val scale = 1f + 0.04f * selection
                            scaleX = scale
                            scaleY = scale
                        }
                        .drawBehind {
                            with(painter) { draw(size, colorFilter = ColorFilter.tint(contentColor())) }
                        },
                )
                if (!hideVisibleLabel) {
                    BasicText(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                        ),
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

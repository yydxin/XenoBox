@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.xenobox.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.nekohasekai.sagernet.R
import io.xenobox.android.data.BlurTarget

internal val HeaderHeight = 52.dp
internal val HeaderTopMargin = 8.dp
internal val NavigationBottomMargin = 12.dp
internal val CompactNavigationHeight = 52.dp
internal val LabeledNavigationHeight = 68.dp

@Composable
private fun ChromeCapsule(
    backdrop: BackdropSettings,
    target: BlurTarget,
    fallbackOpacity: Float,
    modifier: Modifier = Modifier,
    inPreview: Boolean = false,
    elastic: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (LocalUiStyle.current.isGlass) {
        // Liquid glass capsule: same shape and layout, real Glasmio material.
        // It samples the chrome backdrop (wallpaper + page content), so the
        // bar refracts whatever scrolls beneath it, and it can be grabbed
        // with a long press and dragged elastically. Preview instances sit
        // INSIDE the recorded content layer, so they must not sample it
        // (self-sampling crashes); they fall back to the wallpaper backdrop.
        val chromeBackdrop = if (inPreview) null else LocalChromeGlassBackdrop.current
        val surfaceModifier = modifier.shadow(2.dp, CircleShape, clip = false)
            .let { if (elastic) it.glassElastic() else it }
        if (chromeBackdrop != null) {
            io.github.neoruaa.glasmio.glass.GlassSurface(
                surfaceModifier, backdrop = chromeBackdrop, shape = CircleShape,
                contentAlignment = Alignment.TopStart,
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurface) { content() }
            }
        } else {
            io.github.neoruaa.glasmio.glass.GlassSurface(
                surfaceModifier, shape = CircleShape,
                contentAlignment = Alignment.TopStart,
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurface) { content() }
            }
        }
        return
    }
    Box(modifier.shadow(2.dp, CircleShape, clip = false).clip(CircleShape)
        .frostedSurface(backdrop, target, colors.background, colors.surfaceContainer, fallbackOpacity)) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) { content() }
    }
}

private data class HeaderTitle(val text: String, val brand: Boolean, val back: Boolean)

@Composable
internal fun FloatingHeader(
    title: String,
    brand: Boolean,
    back: (() -> Unit)?,
    configuration: Boolean,
    configMenu: androidx.compose.runtime.MutableState<ConfigMenu?>,
    switchTheme: () -> Unit,
    scrolled: Boolean,
    backdrop: BackdropSettings,
    modifier: Modifier = Modifier,
    maxContentWidth: Dp = 460.dp,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val fallbackOpacity by animateFloatAsState(if (scrolled) .91f else .82f, tween(230), label = "顶部胶囊背景")
    Box(modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .padding(horizontal = 16.dp).padding(top = HeaderTopMargin), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = maxContentWidth).fillMaxWidth().height(HeaderHeight)) {
            val actionWidth by animateDpAsState(if (configuration) 144.dp else HeaderHeight, motion.fastSpatialSpec(),
                label = "顶部操作宽度")
            val titleLimit = (maxWidth - actionWidth - 10.dp).coerceAtLeast(1.dp)
            ChromeCapsule(backdrop, BlurTarget.Title, fallbackOpacity,
                Modifier.align(Alignment.CenterStart).widthIn(max = titleLimit).height(HeaderHeight)
                    .animateContentSize(motion.fastSpatialSpec(), alignment = Alignment.CenterStart)) {
                AnimatedContent(HeaderTitle(title, brand, back != null), transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(110))
                }, label = "悬浮标题") { page ->
                    Row(Modifier.height(HeaderHeight).padding(end = 16.dp, start = if (page.back) 2.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (page.back && back != null) {
                            ChromeIconButton("返回", onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
                        } else if (page.brand) {
                            Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.size(30.dp))
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(page.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            ChromeCapsule(backdrop, BlurTarget.Actions, fallbackOpacity,
                Modifier.align(Alignment.CenterEnd).size(actionWidth, HeaderHeight)) {
                AnimatedContent(configuration, modifier = Modifier.align(Alignment.Center),
                    transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(110)) }, label = "顶部操作") { config ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (config) ConfigurationActions(configMenu)
                        else ChromeIconButton("切换深浅主题", onClick = switchTheme) {
                            if (colors.background.luminance() < .5f) {
                                Icon(painterResource(R.drawable.ic_baseline_wb_sunny_24), null, Modifier.size(22.dp))
                            } else {
                                Text("☾", style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChromeIconButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .85f else 1f,
        spring(dampingRatio = .65f, stiffness = 490f), label = "图标操作按压")
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).glassElastic().semantics { contentDescription = label },
        shape = CircleShape, interactionSource = interactions) {
        Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { icon() }
    }
}

@Composable
internal fun FloatingNavigation(
    selected: Tab,
    hideLabels: Boolean,
    height: Dp,
    labeledHeight: Dp,
    onSelect: (Tab) -> Unit,
    backdrop: BackdropSettings,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    // Glass styles use Glasmio's own navigation bar (liquid lens indicator,
    // native drag-to-select), fed with the chrome backdrop so it refracts
    // the page content scrolling beneath it.
    if (LocalUiStyle.current.isGlass) {
        GlassNavigationBar(selected, onSelect, modifier, preview)
        return
    }
    // One frosted floating bar for both styles. The Miuix FloatingNavigationBar
    // rendered as an opaque flat pill and lost the app's gaussian-blur capsule
    // (and its animated selection pill); the shared bar already follows the
    // Miuix palette in Miuix mode through the mapped color scheme.
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ChromeCapsule(backdrop, BlurTarget.Navigation, .88f, Modifier.widthIn(max = 414.dp).fillMaxWidth().height(height), inPreview = preview, elastic = false) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val edge = 4.dp
                val slot = ((maxWidth - edge * 2) / Tab.entries.size).coerceAtLeast(1.dp)
                val progress by animateFloatAsState(selected.ordinal.toFloat(), motion.defaultSpatialSpec(), label = "导航选中位置")
                val pillHeight = (height - 10.dp).coerceAtLeast(1.dp)
                val pillModifier = Modifier.align(Alignment.CenterStart).offset(x = edge + slot * progress + 2.dp)
                    .size((slot - 4.dp).coerceAtLeast(1.dp), pillHeight)
                if (LocalUiStyle.current.isGlass) {
                    // Glass styles: the selection indicator is a liquid-glass
                    // lens sliding over the bar, not a solid color pill. The
                    // preview bar sits inside the recorded content layer, so
                    // its lens must not sample that layer either.
                    val chromeBackdrop = if (preview) null else LocalChromeGlassBackdrop.current
                    if (chromeBackdrop != null) {
                        io.github.neoruaa.glasmio.glass.GlassSurface(
                            pillModifier, backdrop = chromeBackdrop, shape = CircleShape,
                        ) {}
                    } else {
                        io.github.neoruaa.glasmio.glass.GlassSurface(pillModifier, shape = CircleShape) {}
                    }
                } else {
                    Box(pillModifier.background(colors.primary, CircleShape))
                }
                val currentSelected by rememberUpdatedState(selected)
                val currentOnSelect by rememberUpdatedState(onSelect)
                Row(Modifier.fillMaxSize().padding(horizontal = edge)
                    .pointerInput(Unit) {
                        // iOS-style scrubbing: slide a finger across the bar
                        // and the selection follows it live, switching tabs
                        // along the way; plain taps keep working as before.
                        detectDragGestures(
                            onDragStart = { offset -> scrubTo(offset.x, size.width, currentSelected, currentOnSelect) },
                            onDrag = { change, _ ->
                                change.consume()
                                scrubTo(change.position.x, size.width, currentSelected, currentOnSelect)
                            },
                        )
                    }
                    .selectableGroup()) {
                    Tab.entries.forEach { tab ->
                        val current = tab == selected
                        val selectedTint = if (LocalUiStyle.current.isGlass) colors.primary else colors.onPrimary
                        val color by animateColorAsState(if (current) selectedTint else colors.onSurfaceVariant,
                            tween(245), label = "导航前景色")
                        val interactions = remember { MutableInteractionSource() }
                        val pressed by interactions.collectIsPressedAsState()
                        val scale by animateFloatAsState(when {
                            pressed -> .86f
                            current -> 1.07f
                            else -> 1f
                        }, spring(dampingRatio = .7f, stiffness = 440f), label = "导航图标位置和大小")
                        Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                            .selectable(current, interactionSource = interactions, indication = androidx.compose.material3.ripple(),
                                role = Role.Tab, onClick = { onSelect(tab) })
                            .semantics { contentDescription = if (preview) "预览${tab.title}" else tab.title },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(tab.icon, null, Modifier.size(21.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = color)
                            val extraHeight = labeledHeight - CompactNavigationHeight
                            val labelHeight = (height - CompactNavigationHeight).coerceIn(0.dp, extraHeight)
                            val captionOpacity = (labelHeight / extraHeight).coerceIn(0f, 1f)
                            if (!hideLabels || labelHeight > 0.dp) {
                                Box(Modifier.height(labelHeight).clearAndSetSemantics {}.clipToBounds(),
                                    contentAlignment = Alignment.BottomCenter) {
                                    Text(tab.title, color = color.copy(alpha = captionOpacity), maxLines = 1,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Maps an x position inside the navigation row to a tab and selects it. */
private fun scrubTo(x: Float, width: Int, selected: Tab, onSelect: (Tab) -> Unit) {
    if (width <= 0) return
    val slotWidth = width.toFloat() / Tab.entries.size
    val index = (x / slotWidth).toInt().coerceIn(0, Tab.entries.lastIndex)
    val tab = Tab.entries[index]
    if (tab != selected) onSelect(tab)
}

/**
 * Glasmio's own bottom navigation bar for the glass styles: liquid-glass
 * material with the magnifying selection lens and native drag-to-select.
 * The root bar samples the chrome backdrop (wallpaper + page content); the
 * settings preview sits inside that layer, so it keeps the default
 * wallpaper backdrop instead.
 */
@Composable
private fun GlassNavigationBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier,
    preview: Boolean,
) {
    val chromeBackdrop = if (preview) null else LocalChromeGlassBackdrop.current
    val compactProgress = remember { mutableFloatStateOf(0f) }
    val items = remember {
        listOf(
            io.github.neoruaa.glasmio.ui.GlasmioTabItem(Tab.Home, Tab.Home.title,
                io.github.neoruaa.glasmio.icons.SfSymbol.House),
            io.github.neoruaa.glasmio.ui.GlasmioTabItem(Tab.Config, Tab.Config.title,
                io.github.neoruaa.glasmio.icons.SfSymbol.Layers),
            io.github.neoruaa.glasmio.ui.GlasmioTabItem(Tab.Tools, Tab.Tools.title,
                io.github.neoruaa.glasmio.icons.SfSymbol.SquareStack),
            io.github.neoruaa.glasmio.ui.GlasmioTabItem(Tab.Settings, Tab.Settings.title,
                io.github.neoruaa.glasmio.icons.SfSymbol.Gearshape),
        )
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (chromeBackdrop != null) {
            io.github.neoruaa.glasmio.ui.GlasmioNavigationBar(
                items = items, selectedKey = selected, onSelected = onSelect,
                onExpand = {}, compactProgress = compactProgress, compactSize = 48.dp,
                backdrop = chromeBackdrop,
            )
        } else {
            io.github.neoruaa.glasmio.ui.GlasmioNavigationBar(
                items = items, selectedKey = selected, onSelected = onSelect,
                onExpand = {}, compactProgress = compactProgress, compactSize = 48.dp,
            )
        }
    }
}

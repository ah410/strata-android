package com.arceusvault.strata.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.arceusvault.strata.ui.theme.LocalPalette

/**
 * What sits behind floating glass. The content is recorded once per frame into a
 * [GraphicsLayer], and [GlassSurface] draws that layer again, blurred, under itself.
 */
class Backdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin = Offset.Zero
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** Marks the content that glass surfaces blur. Glass must not be inside this node. */
fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

/**
 * A translucent, blurred panel in the style of Apple's and Android 16's glass: the backdrop
 * blurred, a surface tint over it, and a hairline edge that is brighter at the top.
 */
@Composable
fun GlassSurface(
    backdrop: Backdrop,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPalette.current
    val here = remember { arrayOf(Offset.Zero) }
    val tint = p.surface.copy(alpha = if (p.dark) 0.62f else 0.68f)
    val edge = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = if (p.dark) 0.16f else 0.9f), p.line),
    )
    Box(
        modifier
            .onGloballyPositioned { here[0] = it.positionInRoot() }
            .clip(shape)
            .border(1.dp, edge, shape),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { renderEffect = BlurEffect(28.dp.toPx(), 28.dp.toPx(), TileMode.Clamp) }
                .drawBehind { translate(backdrop.origin.x - here[0].x, backdrop.origin.y - here[0].y) { drawLayer(backdrop.layer) } },
        )
        Box(Modifier.matchParentSize().drawBehind { drawRect(tint) })
        content()
    }
}

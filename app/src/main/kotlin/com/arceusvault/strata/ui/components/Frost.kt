package com.arceusvault.strata.ui.components

import android.view.WindowManager
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.arceusvault.strata.ui.theme.LocalPalette
import java.util.function.Consumer

/**
 * Frosts the screen behind the dialog or sheet window this is composed in, using the window
 * manager's blur-behind. Devices or battery saver can turn cross-window blur off; then it falls
 * back to a plain dim.
 */
@Composable
fun FrostBehind() {
    val view = LocalView.current
    val radius = with(LocalDensity.current) { 28.dp.roundToPx() }
    DisposableEffect(view, radius) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@DisposableEffect onDispose {}
        val wm = view.context.getSystemService(WindowManager::class.java)
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        // A light dim keeps the dialog distinct from a frosted light screen; without blur it dims fully.
        val apply = Consumer<Boolean> { on ->
            window.attributes = window.attributes.apply {
                blurBehindRadius = if (on) radius else 0
                dimAmount = if (on) 0.2f else 0.5f
            }
        }
        // Called once right away with the current state, then on every change.
        wm.addCrossWindowBlurEnabledListener(apply)
        onDispose { wm.removeCrossWindowBlurEnabledListener(apply) }
    }
}

/** Material's AlertDialog over a frosted screen. Same slots as the ones this app uses. */
@Composable
fun FrostedAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        // confirmButton is the one slot every dialog has, so the frost effect rides along there.
        confirmButton = { FrostBehind(); confirmButton() },
        dismissButton = dismissButton,
        title = title,
        text = text,
        containerColor = LocalPalette.current.surface.copy(alpha = 0.9f),
    )
}

/** Material's modal bottom sheet over a frosted screen, with a lighter scrim so the blur shows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrostedBottomSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        scrimColor = Color.Black.copy(alpha = 0.18f),
        containerColor = LocalPalette.current.surface.copy(alpha = 0.92f),
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        FrostBehind()
        content()
    }
}

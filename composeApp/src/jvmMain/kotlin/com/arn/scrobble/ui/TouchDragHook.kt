package com.arn.scrobble.ui

import androidx.compose.ui.input.pointer.PointerType

object TouchDragHook {
    private const val TOUCH_MODE_SLOP_DP = 8f
    private const val DEFAULT_TOUCH_SLOP_DP = 18f // desktop touchSlop is 18.dp.toPx()
    private const val DEFAULT_MOUSE_SLOP_DP = 0.125f // Compose's own mouse slop

    // PointerType is a value class whose int is private; its hashCode is that int.
    private val MOUSE = PointerType.Mouse.hashCode()

    //    @Volatile
    @JvmField
    var touchMode = false

    /** Called from the patched static initializer of AbstractScrollableNodeKt. */
    @JvmStatic
    fun wrap(original: (PointerType) -> Boolean): (PointerType) -> Boolean =
        { type -> touchMode || original(type) }

    /** Called from the patched ViewConfiguration.pointerSlop(PointerType). */
    @JvmStatic
    fun pointerSlop(touchSlopPx: Float, pointerType: Int): Float = when {
        pointerType != MOUSE -> touchSlopPx
        touchMode -> touchSlopPx * (TOUCH_MODE_SLOP_DP / DEFAULT_TOUCH_SLOP_DP)
        else -> touchSlopPx * (DEFAULT_MOUSE_SLOP_DP / DEFAULT_TOUCH_SLOP_DP)
    }
}
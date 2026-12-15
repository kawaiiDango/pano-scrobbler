package com.arn.scrobble.ui

import androidx.compose.ui.input.pointer.PointerType

object TouchDragHook {
    // PointerType is a value class whose int is private; its hashCode is that int.
    private val MOUSE = PointerType.Mouse.hashCode()

    //    private val TOUCH = PointerType.Touch.hashCode() // has the frameless window resize bug
    private val STYLUS = PointerType.Stylus.hashCode() // has drag to scroll too

    //    @Volatile
    @JvmField
    var touchMode = false

    /** Touch task: replaces `PointerType.Mouse` in the mediator's onMouseEvent. */
    @JvmStatic
    fun pointerType(): Int = if (touchMode) STYLUS else MOUSE

}
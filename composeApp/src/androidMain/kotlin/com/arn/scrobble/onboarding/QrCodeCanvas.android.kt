package com.arn.scrobble.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import qrcode.QRCode
import qrcode.raw.ErrorCorrectionLevel
import qrcode.render.extensions.drawQRCode

@Composable
actual fun QrCodeCanvas(url: String, modifier: Modifier) {
    // always use dark on light
    val fgColor = MaterialTheme.colorScheme.onPrimaryFixed
    val bgColor = MaterialTheme.colorScheme.primaryFixed
    val density = LocalDensity.current

    val qrCode = remember {
        QRCode.ofSquares()
            .withColor(fgColor.toArgb())
            .withErrorCorrectionLevel(ErrorCorrectionLevel.MEDIUM)
    }

    Canvas(
        modifier = modifier
            .aspectRatio(1f, true)
            .padding(8.dp)
            .background(color = bgColor)
    ) {
        drawQRCode(
            qrCode = qrCode.build(url),
            offsetTopLeft = with(density) { Offset(4.dp.toPx(), 4.dp.toPx()) }
        )
    }
}
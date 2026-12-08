package com.tvtools.app.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvtools.app.R

/**
 * The app's pixel TV + remote artwork. Replaces the old flat vector mark so the
 * launch screen, headers and empty states all share the launcher identity.
 *
 * The tint parameters are kept for source compatibility with existing call sites;
 * the artwork carries its own gradient instead of a theme tint.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    tint: Color = Color.Unspecified,
    screenTint: Color = Color.Unspecified,
) {
    Image(
        painter = painterResource(R.drawable.brand_icon),
        contentDescription = null,
        modifier = modifier.size(size),
    )
}

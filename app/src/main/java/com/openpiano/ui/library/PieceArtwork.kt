package com.openpiano.ui.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

/** Placeholder gradients; a piece keeps the same one because it is picked from its title. */
private val PLACEHOLDER_GRADIENTS = listOf(
    Color(0xFF3B5BA9) to Color(0xFF1F2A44),
    Color(0xFF7B5365) to Color(0xFF2E1F2A),
    Color(0xFF2F7A6E) to Color(0xFF16302C),
    Color(0xFFB0773A) to Color(0xFF3A2614),
    Color(0xFF6A4FB3) to Color(0xFF241A40),
)

private const val PREVIEW_SIZE = 256

/** The piece's icon filling the box, or a gradient with a note when there is no icon. */
@Composable
fun PieceArtwork(icon: ImageBitmap?, seed: String, modifier: Modifier = Modifier) {
    if (icon != null) {
        Image(icon, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        val (top, bottom) = PLACEHOLDER_GRADIENTS[seed.hashCode().absoluteValue % PLACEHOLDER_GRADIENTS.size]
        Box(modifier.background(Brush.linearGradient(listOf(top, bottom))), Alignment.Center) {
            Icon(
                Icons.Default.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
    }
}

/** Decodes a stored icon (already at most 512 px) off the main thread; null while loading or when unreadable. */
@Composable
fun rememberStoredIcon(path: String?): ImageBitmap? = rememberDecoded(path) { BitmapFactory.decodeFile(path) }

/** A small preview of a picked, not yet imported image. */
@Composable
fun rememberPickedIcon(uri: Uri?): ImageBitmap? {
    val resolver = LocalContext.current.contentResolver
    return rememberDecoded(uri) { resolver.loadThumbnail(checkNotNull(uri), Size(PREVIEW_SIZE, PREVIEW_SIZE), null) }
}

@Composable
private fun rememberDecoded(key: Any?, decode: () -> Bitmap?): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, key) {
        value = if (key == null) null else withContext(Dispatchers.IO) { runCatching(decode).getOrNull()?.asImageBitmap() }
    }
    return bitmap
}

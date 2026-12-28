package io.github.tunlezah.shedload.ui

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import coil3.compose.AsyncImage
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.photos.PhotoStore

val LocalPhotoStore = staticCompositionLocalOf<PhotoStore> { error("no photo store") }

/** Lets a tapped photo grow into its page. Absent where a screen is drawn by itself. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalPhotoMotion = staticCompositionLocalOf<SharedTransitionScope?> { null }

private const val GROW_MS = 250

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.growsWith(photoId: Long): Modifier {
    val motion = LocalPhotoMotion.current ?: return this
    return with(motion) {
        this@growsWith.sharedElement(
            rememberSharedContentState("photo-$photoId"),
            LocalNavAnimatedContentScope.current,
            boundsTransform = { _, _ -> tween(GROW_MS) },
        )
    }
}

/** A small square picture for lists. It loads the thumbnail file, never the full photo. */
@Composable
fun Thumbnail(fileName: String, modifier: Modifier = Modifier, side: Dp = 56.dp) {
    AsyncImage(
        model = LocalPhotoStore.current.thumbnail(fileName),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(side)
            .clip(MaterialTheme.shapes.small),
    )
}

/** The photos at the top of a page, one at a time, or an invitation to take some. */
@Composable
fun PhotoPager(photos: List<PhotoRow>, onOpen: (PhotoRow) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    if (photos.isEmpty()) {
        Surface(
            onClick = onAdd,
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier.fillMaxWidth().heightIn(min = 112.dp),
        ) {
            Row(Modifier.padding(20.dp), Arrangement.Center, Alignment.CenterVertically) {
                Icon(Icons.Camera, contentDescription = null, Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("Add photos", style = MaterialTheme.typography.titleMedium)
            }
        }
        return
    }

    val pager = rememberPagerState { photos.size }
    Box(modifier.fillMaxWidth().height(260.dp)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 12.dp, key = { photos[it].id }) { page ->
            val photo = photos[page]
            AsyncImage(
                model = LocalPhotoStore.current.full(photo.fileName),
                contentDescription = "Photo ${page + 1} of ${photos.size}",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .growsWith(photo.id)
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClickLabel = "Open the photo") { onOpen(photo) },
            )
        }
        if (photos.size > 1) {
            Surface(
                Modifier.align(Alignment.BottomStart).padding(16.dp),
                shape = MaterialTheme.shapes.small,
                color = Color.Black.copy(alpha = 0.7f),
                contentColor = Color.White,
            ) {
                Text(
                    "${pager.currentPage + 1} of ${photos.size}",
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp).clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        RoundButton(Icons.Camera, "Add photos", onAdd, Modifier.align(Alignment.BottomEnd).padding(12.dp))
    }
}

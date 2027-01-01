package com.comicjunction.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.ui.theme.ComicColors
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun EmptyLibraryState(
    hasAnySeries: Boolean,
    isOfflineTab: Boolean,
    isUpdatesTab: Boolean,
    isCheckingUpdates: Boolean,
    onCheckUpdates: () -> Unit,
    onAddClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(ComicColors.SurfaceElevated)
                .border(1.dp, ComicColors.Border, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    isUpdatesTab -> Icons.Rounded.NewReleases
                    isOfflineTab -> Icons.Rounded.DownloadDone
                    else -> Icons.Rounded.AutoStories
                },
                contentDescription = null,
                tint = when {
                    isUpdatesTab -> ComicColors.Sky
                    isOfflineTab -> ComicColors.Emerald
                    else -> ComicColors.Primary
                },
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = when {
                isUpdatesTab -> "No new chapters found"
                isOfflineTab -> "No offline downloads yet"
                hasAnySeries -> "No matching series"
                else -> "Your library is empty"
            },
            style = MaterialTheme.typography.titleLarge,
            color = ComicColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = when {
                isUpdatesTab -> "Checks your Reading series against MangaDex and MangaUpdates only. Tap below to run a manual check."
                isOfflineTab -> "Tap the download icon on any series card or inside the reader to save chapters for offline viewing."
                hasAnySeries -> "Try clearing your search or switching the status filter."
                else -> "Add a manhwa link to read ad-free, capture private covers, and pin a chapter tracker notification."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = ComicColors.TextSecondary,
            textAlign = TextAlign.Center
        )
        if (isUpdatesTab && hasAnySeries) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onCheckUpdates,
                enabled = !isCheckingUpdates,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ComicColors.SkyContainer,
                    contentColor = ComicColors.Sky
                ),
                border = BorderStroke(1.dp, ComicColors.Sky.copy(alpha = 0.5f))
            ) {
                if (isCheckingUpdates) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ComicColors.Sky
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isCheckingUpdates) "Checking..." else "Check Updates")
            }
        } else if (!hasAnySeries && !isOfflineTab && !isUpdatesTab) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add First Manhwa")
            }
        }
    }
}



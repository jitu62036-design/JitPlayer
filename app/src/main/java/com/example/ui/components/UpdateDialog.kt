package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Size
import com.example.R
import com.example.updater.GitHubReleaseInfo
import com.example.updater.ReleaseNoteBlock
import com.example.updater.ReleaseNoteImage
import com.example.updater.ReleaseNotesFormatter
import com.example.updater.UpdateUiState
import com.example.util.FormatUtils
import java.io.File

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onUpdateNow: (GitHubReleaseInfo) -> Unit,
    onLater: (String) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onInstallApk: (File) -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        is UpdateUiState.Available -> {
            if (!state.showDialog) return
            val release = state.release
            val appName = stringResource(R.string.app_name)
            val displayVersion = remember(release) { ReleaseNotesFormatter.formatDisplayVersion(release) }
            val sizeLabel = remember(release.apkSizeBytes) {
                release.apkSizeBytes.takeIf { it > 0L }?.let { FormatUtils.formatFileSize(it) }
            }
            val parsedNotes = remember(release.releaseNotes) {
                ReleaseNotesFormatter.parseReleaseNotes(release.releaseNotes)
            }
            val uriHandler = LocalUriHandler.current
            var fullscreenImageIndex by remember(release.tagName) { mutableIntStateOf(-1) }

            UpdateDialogShell(
                onDismissRequest = { onLater(release.tagName) }
            ) { maxDialogHeight ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxDialogHeight)
                ) {
                    // Fixed Top Header: Icon, App Name, New Version, and APK Size ONLY
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            UpdateBadgeIcon(
                                icon = Icons.Rounded.SystemUpdate,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.update_available_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.update_dialog_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Compact Summary Card: App Name, Version Pill, Download Size
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = appName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (sizeLabel != null) {
                                            "Version $displayVersion  •  $sizeLabel"
                                        } else {
                                            "Version $displayVersion"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("update_version_size_text")
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = displayVersion,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Middle Scrollable "What's New" Description + Embedded Release Images Below
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(horizontal = 22.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.update_whats_new),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        val scrollState = rememberScrollState()
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(scrollState)
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("update_whats_new_scroll"),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                parsedNotes.blocks.forEach { block ->
                                    MarkdownReleaseBlockItem(
                                        block = block,
                                        onLinkClick = { url ->
                                            runCatching { uriHandler.openUri(url) }
                                        }
                                    )
                                }

                                if (parsedNotes.images.isNotEmpty()) {
                                    if (parsedNotes.blocks.isNotEmpty()) {
                                        Spacer(Modifier.height(2.dp))
                                    }
                                    parsedNotes.images.forEachIndexed { idx, releaseImage ->
                                        ReleaseNoteImageCard(
                                            image = releaseImage,
                                            onTapImage = { fullscreenImageIndex = idx },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("release_note_image_$idx")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Fixed Bottom Action Bar (Always visible & anchored at bottom)
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onLater(release.tagName) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("update_later_button")
                        ) {
                            Text(
                                text = stringResource(R.string.update_later),
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = { onUpdateNow(release) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .heightIn(min = 48.dp)
                                .testTag("update_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.update_now),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (fullscreenImageIndex in parsedNotes.images.indices) {
                FullScreenReleaseImageDialog(
                    images = parsedNotes.images,
                    initialIndex = fullscreenImageIndex,
                    onDismiss = { fullscreenImageIndex = -1 }
                )
            }
        }

        is UpdateUiState.Downloading -> {
            val animatedProgress by animateFloatAsState(
                targetValue = state.progress.coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 180),
                label = "update_download_progress"
            )
            val pct = (animatedProgress * 100).toInt().coerceIn(0, 100)
            val displayVersion = remember(state.release) {
                ReleaseNotesFormatter.formatDisplayVersion(state.release)
            }

            UpdateDialogShell(onDismissRequest = {}) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        UpdateBadgeIcon(
                            icon = Icons.Rounded.Download,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.update_downloading),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${stringResource(R.string.app_name)} $displayVersion",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (state.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${FormatUtils.formatFileSize(state.downloadedBytes)} / ${FormatUtils.formatFileSize(state.totalBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                        )
                        Text(
                            text = FormatUtils.formatFileSize(state.downloadedBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is UpdateUiState.Verifying -> {
            UpdateDialogShell(onDismissRequest = {}) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        UpdateBadgeIcon(
                            icon = Icons.Rounded.Security,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.update_verifying),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 3.dp
                        )
                        Text(
                            text = "Checking update integrity and publisher security signature…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is UpdateUiState.ReadyToInstall -> {
            val verified = state.verifiedApk
            UpdateDialogShell(onDismissRequest = { onLater(state.release.tagName) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            UpdateBadgeIcon(
                                icon = Icons.Rounded.VerifiedUser,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (state.needsInstallPermission) {
                                        stringResource(R.string.update_install_permission_title)
                                    } else {
                                        stringResource(R.string.update_install_ready)
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${stringResource(R.string.app_name)} v${verified.versionName.removePrefix("v")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (state.needsInstallPermission) {
                                    stringResource(R.string.update_install_permission_desc)
                                } else {
                                    "Update verified and ready to install. Your playlists, settings, and library stay intact."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onLater(state.release.tagName) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.update_later))
                        }

                        if (state.needsInstallPermission) {
                            Button(
                                onClick = onOpenInstallPermission,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .heightIn(min = 48.dp)
                                    .testTag("grant_install_permission_button")
                            ) {
                                Text(stringResource(R.string.update_open_install_settings), maxLines = 1)
                            }
                        } else {
                            Button(
                                onClick = { onInstallApk(verified.apkFile) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .heightIn(min = 48.dp)
                                    .testTag("install_verified_apk_button")
                            ) {
                                Text(stringResource(R.string.update_install_ready), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        is UpdateUiState.Error -> {
            if (!state.showDialog) return
            UpdateDialogShell(onDismissRequest = onDismiss) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            UpdateBadgeIcon(
                                icon = Icons.Rounded.ErrorOutline,
                                tint = MaterialTheme.colorScheme.error,
                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                            )
                            Text(
                                text = "Update Check Notice",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val retryRelease = state.release
                        if (retryRelease != null) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.close))
                            }
                            Button(
                                onClick = { onUpdateNow(retryRelease) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Retry")
                            }
                        } else {
                            Button(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.close))
                            }
                        }
                    }
                }
            }
        }

        else -> Unit
    }
}

@Composable
private fun ReleaseNoteImageCard(
    image: ReleaseNoteImage,
    onTapImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var retryNonce by remember(image.url) { mutableIntStateOf(0) }
    val imageRequest = remember(image.url, retryNonce) {
        ImageRequest.Builder(context)
            .data(image.url)
            .size(Size.ORIGINAL)
            .diskCacheKey(image.url)
            .memoryCacheKey(image.url)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(if (retryNonce > 0) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
            .setParameter("attempt", retryNonce, memoryCacheKey = null)
            .crossfade(true)
            .build()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
        ),
        modifier = modifier.clip(RoundedCornerShape(14.dp))
    ) {
        SubcomposeAsyncImage(
            model = imageRequest,
            contentDescription = image.contentDescription,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(),
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Loading preview…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            error = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 128.dp)
                        .clickable(role = Role.Button) { retryNonce++ }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = "Could not load release image",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Tap to retry",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            },
            success = {
                val imagePainter = painter
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .clickable(
                            role = Role.Image,
                            onClickLabel = "View image full screen",
                            onClick = onTapImage
                        )
                ) {
                    val intrinsic = imagePainter.intrinsicSize
                    val aspectModifier = if (
                        intrinsic.width.isFinite() &&
                        intrinsic.height.isFinite() &&
                        intrinsic.width > 0f &&
                        intrinsic.height > 0f
                    ) {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(intrinsic.width / intrinsic.height)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                    }
                    androidx.compose.foundation.Image(
                        painter = imagePainter,
                        contentDescription = image.contentDescription,
                        contentScale = ContentScale.Fit,
                        modifier = aspectModifier
                    )

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = "Expand image",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(16.dp)
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun FullScreenReleaseImageDialog(
    images: List<ReleaseNoteImage>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    var activeIndex by remember(initialIndex, images.size) {
        mutableIntStateOf(initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)))
    }
    val activeImage = images.getOrNull(activeIndex) ?: return
    val context = LocalContext.current

    var scale by remember(activeImage.url) { mutableFloatStateOf(1f) }
    var offset by remember(activeImage.url) { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .systemBarsPadding()
        ) {
            val fullscreenRequest = remember(activeImage.url) {
                ImageRequest.Builder(context)
                    .data(activeImage.url)
                    .size(Size.ORIGINAL)
                    .diskCacheKey(activeImage.url)
                    .memoryCacheKey(activeImage.url)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .crossfade(true)
                    .build()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(activeImage.url) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
                    .pointerInput(activeImage.url) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale > 1.02f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = fullscreenRequest,
                    contentDescription = activeImage.contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 64.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BrokenImage,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Unable to display image",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                )
            }

            // Top bar with optional counter + accessible close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (images.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "${activeIndex + 1} / ${images.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .testTag("fullscreen_image_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = Color.White
                    )
                }
            }

            if (images.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (activeIndex > 0) activeIndex-- },
                        enabled = activeIndex > 0,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (activeIndex > 0) 0.18f else 0.06f))
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Previous image",
                            tint = Color.White.copy(alpha = if (activeIndex > 0) 1f else 0.35f)
                        )
                    }

                    IconButton(
                        onClick = { if (activeIndex < images.lastIndex) activeIndex++ },
                        enabled = activeIndex < images.lastIndex,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (activeIndex < images.lastIndex) 0.18f else 0.06f))
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Next image",
                            tint = Color.White.copy(alpha = if (activeIndex < images.lastIndex) 1f else 0.35f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateDialogShell(
    onDismissRequest: () -> Unit,
    content: @Composable (maxDialogHeight: androidx.compose.ui.unit.Dp) -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { visible = true }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxDialogHeight = (maxHeight * 0.88f).coerceAtLeast(240.dp).coerceAtMost(620.dp)

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(220)) + scaleIn(
                    initialScale = 0.94f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 8.dp,
                    shadowElevation = 18.dp,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 440.dp)
                ) {
                    content(maxDialogHeight)
                }
            }
        }
    }
}

@Composable
private fun UpdateBadgeIcon(
    icon: ImageVector,
    tint: Color,
    containerColor: Color = tint.copy(alpha = 0.16f)
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        containerColor,
                        containerColor.copy(alpha = (containerColor.alpha * 0.6f).coerceAtLeast(0.08f))
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun MarkdownReleaseBlockItem(
    block: ReleaseNoteBlock,
    onLinkClick: (String) -> Unit
) {
    val normalColor = MaterialTheme.colorScheme.onSurfaceVariant
    val strongColor = MaterialTheme.colorScheme.onSurface
    val accentColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    when (block) {
        is ReleaseNoteBlock.Heading -> {
            val styled = remember(block.runs, normalColor, strongColor, accentColor) {
                ReleaseNotesFormatter.toAnnotatedString(
                    runs = block.runs,
                    normalColor = strongColor,
                    strongColor = strongColor,
                    accentColor = accentColor,
                    codeBackgroundColor = codeBg,
                    onLinkClick = onLinkClick
                )
            }
            Text(
                text = styled,
                style = when {
                    block.level <= 2 -> MaterialTheme.typography.titleSmall
                    else -> MaterialTheme.typography.labelLarge
                },
                fontWeight = FontWeight.SemiBold,
                color = strongColor,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        is ReleaseNoteBlock.BulletItem -> {
            val styled = remember(block.runs, normalColor, strongColor, accentColor) {
                ReleaseNotesFormatter.toAnnotatedString(
                    runs = block.runs,
                    normalColor = normalColor,
                    strongColor = strongColor,
                    accentColor = accentColor,
                    codeBackgroundColor = codeBg,
                    onLinkClick = onLinkClick
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Text(
                    text = styled,
                    style = MaterialTheme.typography.bodyMedium,
                    color = normalColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is ReleaseNoteBlock.NumberedItem -> {
            val styled = remember(block.runs, normalColor, strongColor, accentColor) {
                ReleaseNotesFormatter.toAnnotatedString(
                    runs = block.runs,
                    normalColor = normalColor,
                    strongColor = strongColor,
                    accentColor = accentColor,
                    codeBackgroundColor = codeBg,
                    onLinkClick = onLinkClick
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${block.number}.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor
                )
                Text(
                    text = styled,
                    style = MaterialTheme.typography.bodyMedium,
                    color = normalColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is ReleaseNoteBlock.Quote -> {
            val styled = remember(block.runs, normalColor, strongColor, accentColor) {
                ReleaseNotesFormatter.toAnnotatedString(
                    runs = block.runs,
                    normalColor = normalColor,
                    strongColor = strongColor,
                    accentColor = accentColor,
                    codeBackgroundColor = codeBg,
                    onLinkClick = onLinkClick
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor.copy(alpha = 0.7f))
                )
                Text(
                    text = styled,
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = normalColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        is ReleaseNoteBlock.Paragraph -> {
            val styled = remember(block.runs, normalColor, strongColor, accentColor) {
                ReleaseNotesFormatter.toAnnotatedString(
                    runs = block.runs,
                    normalColor = normalColor,
                    strongColor = strongColor,
                    accentColor = accentColor,
                    codeBackgroundColor = codeBg,
                    onLinkClick = onLinkClick
                )
            }
            Text(
                text = styled,
                style = MaterialTheme.typography.bodyMedium,
                color = normalColor
            )
        }
    }
}

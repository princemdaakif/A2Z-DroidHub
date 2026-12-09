package com.example.feature.store

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.core.ui.CleanCard
import com.example.core.ui.DesignTokens
import com.example.core.ui.SubtleStatusChip

/**
 * Curated YouTube (Morphe) Settings JSON preset & post-install instructions:
 * Settings -> Morphe Settings -> Miscellaneous -> Import and Export.
 */
object MorpheSettingsPreset {

    const val MORPHE_YOUTUBE_APP_ID = "morphe-youtube"
    const val MORPHE_YOUTUBE_PACKAGE = "app.morphe.android.youtube"

    val SETTINGS_JSON: String = """
{
  "auto_captions_style": "both_enabled",
  "auto_translate_additional_languages": true,
  "bypass_image_region_restrictions": true,
  "captions_in_pip": true,
  "change_form_factor": "large",
  "custom_branding_icon": "original",
  "custom_branding_notification_icon": "original",
  "custom_seekbar_thumb_scale_type": "original",
  "disable_hdr_video": true,
  "disable_precise_seeking_gesture": true,
  "disable_shorts_resuming_on_startup": true,
  "download_force_4k": true,
  "external_downloader_overlay_button": true,
  "feed_download_flyout_button": false,
  "force_original_audio": false,
  "header_logo": "premium",
  "hide_autoplay_button": true,
  "hide_cast_button": true,
  "hide_clip_button": true,
  "hide_comments_button": true,
  "hide_horizontal_shelves": true,
  "hide_player_flyout_watch_in_vr": true,
  "hide_remix_button": true,
  "hide_shorts_ai_button": true,
  "hide_shorts_auto_dubbed_label": true,
  "hide_shorts_effect_button": false,
  "hide_shorts_hashtag_button": false,
  "hide_shorts_history": true,
  "hide_shorts_home": true,
  "hide_shorts_info_panel": false,
  "hide_shorts_notifications": true,
  "hide_shorts_preview_comment": false,
  "hide_shorts_remix_button": true,
  "hide_shorts_search": true,
  "hide_shorts_search_suggestions": false,
  "hide_shorts_tagged_products": false,
  "hide_shorts_upcoming_button": false,
  "hide_toolbar_cast_button": true,
  "playlist_hide_removal_snackbar": true,
  "queue_type": "morphe",
  "ryd_dislike_percentage": true,
  "sb_local_time_saved_milliseconds": 37242305,
  "sb_local_time_saved_number_segments": 2139,
  "sb_music_offtopic": "skip",
  "sb_video_length_without_segments": true,
  "shorts_autoplay_background": false,
  "shorts_disable_background_playback": true,
  "splash_screen_style": "morphe_color",
  "spoof_app_version": true,
  "spoof_video_streams_client_type": "android_vr_experimental",
  "swap_create_with_notifications_button": true,
  "swipe_overlay_progress_brightness_color": "#FFFFFFFF",
  "swipe_overlay_progress_volume_color": "#FFFFFFFF",
  "swipe_text_overlay_size": 22,
  "theme_color_dark": "classic_youtube",
  "video_codec": "avc",
  "video_quality_default_wifi": 1080
}
    """.trimIndent()

    fun copyToClipboard(context: Context): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText("Morphe YouTube Settings JSON", SETTINGS_JSON))
        Toast.makeText(
            context,
            "Settings JSON copied to clipboard",
            Toast.LENGTH_SHORT
        ).show()
        return true
    }

    fun launchMorpheYouTube(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(MORPHE_YOUTUBE_PACKAGE)
            ?: return false
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }
}

/**
 * Shown automatically after successful installation of Morphe YouTube (and accessible
 * from Morphe YouTube details/menu once installed). Never shown for other apps and
 * never modifies app settings automatically.
 */
@Composable
fun MorphePostInstallDialog(
    onDismiss: () -> Unit,
    isInstalled: Boolean = true
) {
    val context = LocalContext.current
    var copyCount by remember { mutableIntStateOf(0) }
    val copied = copyCount > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("morphe_post_install_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SubtleStatusChip("Morphe YouTube installed")
                Text(
                    text = "Import Recommended Morphe Settings",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MorpheImportInstructionsBox()

                AnimatedVisibility(visible = copied) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("morphe_copy_confirmation_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (copyCount > 1) {
                                    "Settings JSON copied again to clipboard."
                                } else {
                                    "Settings JSON copied! Paste it inside Morphe YouTube → Import and Export."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = DesignTokens.WeightStrong,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        if (MorpheSettingsPreset.copyToClipboard(context)) {
                            copyCount += 1
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("morphe_dialog_copy_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (copied) "Copy Again" else "Copy Settings")
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Settings JSON (selectable)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = MorpheSettingsPreset.SETTINGS_JSON,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("morphe_dialog_json_code")
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isInstalled) {
                    OutlinedButton(
                        onClick = { MorpheSettingsPreset.launchMorpheYouTube(context) },
                        shape = CircleShape,
                        modifier = Modifier.testTag("morphe_dialog_open_app_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open App")
                    }
                }
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier.testTag("morphe_dialog_done_btn")
                ) {
                    Text("Done")
                }
            }
        }
    )
}

@Composable
fun MorpheYouTubeSettingsPresetCard(
    isInstalled: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var copyCount by remember { mutableIntStateOf(0) }
    val copied = copyCount > 0
    var showJsonPreview by remember { mutableStateOf(false) }

    CleanCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.testTag("morphe_settings_preset_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Import Recommended Morphe Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Manual JSON import preset (57 options)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            SubtleStatusChip("JSON")
        }

        Spacer(Modifier.height(10.dp))

        MorpheImportInstructionsBox()

        AnimatedVisibility(visible = copied) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .testTag("morphe_card_copy_confirmation")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (copyCount > 1) {
                            "Settings JSON copied again to clipboard."
                        } else {
                            "Settings JSON copied to clipboard."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = DesignTokens.WeightStrong,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    if (MorpheSettingsPreset.copyToClipboard(context)) {
                        copyCount += 1
                    }
                },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("morphe_copy_settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Copy Again" else "Copy Settings")
            }

            if (isInstalled) {
                FilledTonalButton(
                    onClick = { MorpheSettingsPreset.launchMorpheYouTube(context) },
                    shape = CircleShape,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("morphe_open_app_for_import_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open App")
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        OutlinedButton(
            onClick = { showJsonPreview = !showJsonPreview },
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("morphe_toggle_json_preview_btn")
        ) {
            Icon(
                imageVector = if (showJsonPreview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(if (showJsonPreview) "Hide Settings JSON" else "View Settings JSON")
        }

        AnimatedVisibility(visible = showJsonPreview) {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = MorpheSettingsPreset.SETTINGS_JSON,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MorpheImportInstructionsBox() {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Follow these steps in Morphe YouTube:",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "1. Open Morphe YouTube.\n" +
                    "2. Go to Settings → Morphe Settings → Miscellaneous → Import and Export.\n" +
                    "3. Tap Import and paste the copied settings JSON.\n" +
                    "4. Save and apply the settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Note: A2Z DroidHub does not modify app settings automatically — import manually inside Morphe YouTube.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

package com.example.feature.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType

private data class WhatsNewHighlight(
    val icon: ImageVector,
    val title: String,
    val summary: String,
    val tag: String? = null
)

@Composable
fun WhatsNewV2Screen(
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onContinue() }

    val highlights = listOf(
        WhatsNewHighlight(
            icon = Icons.Rounded.Dashboard,
            title = "Category-Wise Home & Sub-Categories",
            summary = "Top bar, My Phone card, up to 6 Favorites, and a tonal 2-column grid across all 11 categories with sub-category filter chips inside each group."
        ),
        WhatsNewHighlight(
            icon = Icons.Rounded.Palette,
            title = "Material Symbols Rounded & Tonal Cards",
            summary = "Soft 24.dp borderless tonal boxes with unique theme-derived colors, crisp outlined/filled symbols, monochrome themed launcher icon, and JankStats smooth scrolling."
        ),
        WhatsNewHighlight(
            icon = Icons.Rounded.Tune,
            title = "App Store (Open Source) & Non-Blocking Setup",
            summary = "Clear App Store (Open Source) naming with optional first-run permissions you can skip per step or all at once."
        ),
        WhatsNewHighlight(
            icon = Icons.Rounded.Security,
            title = "Privacy First & Shizuku Pro Suite",
            summary = "Recent history and search history stay OFF by default until you turn them on in Settings, alongside verified Shizuku Debloater, Freezer, Firewall & Component Blocker.",
            tag = "Pro"
        ),
        WhatsNewHighlight(
            icon = Icons.Rounded.Speed,
            title = "Lossless Upgrade",
            summary = "Room migrations preserve your saved apps, clipboard history, QR scans, automation rules, and settings across updates."
        )
    )

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("whats_new_v2_screen"),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(DesignTokens.Spacing),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing)
            ) {
                item(key = "whats_new_header") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = DesignTokens.BoxShape,
                        color = DesignTokens.tonalAccentContainer()
                    ) {
                        Column(
                            modifier = Modifier.padding(DesignTokens.SpaceLg),
                            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = DesignTokens.onTonalAccentContainer(),
                                    modifier = Modifier.size(DesignTokens.LargeIconSize)
                                )
                                Text(
                                    text = "What's new in DroidHub ${BuildConfig.VERSION_NAME}",
                                    style = DsType.display,
                                    color = DesignTokens.onTonalAccentContainer()
                                )
                            }
                            Text(
                                text = "A faster, calmer category-wise UI with Material Symbols Rounded icons, optional permissions, and privacy-first defaults.",
                                style = DsType.body,
                                color = DesignTokens.onTonalAccentContainer()
                            )
                        }
                    }
                }

                items(highlights, key = { it.title }) { item ->
                    DsSurfaceCard(containerColor = DesignTokens.tonalSurface()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(DesignTokens.IconTileContainerSize)
                                    .clip(DesignTokens.IconContainerShape)
                                    .background(DesignTokens.tonalAccentContainer().copy(alpha = 0.8f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = DesignTokens.accent(),
                                    modifier = Modifier.size(DesignTokens.LargeIconSize)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                                ) {
                                    Text(
                                        text = item.title,
                                        style = DsType.sectionTitle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!item.tag.isNullOrBlank()) {
                                        Surface(
                                            shape = DesignTokens.ChipShape,
                                            color = DesignTokens.tonalAccentContainer()
                                        ) {
                                            Text(
                                                text = item.tag,
                                                style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                                                color = DesignTokens.onTonalAccentContainer(),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = item.summary,
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DesignTokens.Spacing, vertical = DesignTokens.Spacing)
            ) {
                Button(
                    onClick = onContinue,
                    shape = DesignTokens.BoxShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("whats_new_done_btn")
                ) {
                    Text(
                        text = "Get started",
                        style = DsType.sectionTitle
                    )
                }
            }
        }
    }
}

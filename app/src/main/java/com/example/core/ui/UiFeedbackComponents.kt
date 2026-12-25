package com.example.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AdaptiveWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED
}

data class AdaptiveLayoutSpec(
    val widthClass: AdaptiveWidthClass,
    val gridColumns: Int,
    val contentMaxWidth: Dp
)

@Composable
fun RememberAdaptiveLayoutSpec(
    content: @Composable (AdaptiveLayoutSpec) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val spec = when {
            maxWidth >= 840.dp -> AdaptiveLayoutSpec(
                widthClass = AdaptiveWidthClass.EXPANDED,
                gridColumns = 4,
                contentMaxWidth = 980.dp
            )
            maxWidth >= 600.dp -> AdaptiveLayoutSpec(
                widthClass = AdaptiveWidthClass.MEDIUM,
                gridColumns = 3,
                contentMaxWidth = 760.dp
            )
            else -> AdaptiveLayoutSpec(
                widthClass = AdaptiveWidthClass.COMPACT,
                gridColumns = 2,
                contentMaxWidth = 600.dp
            )
        }
        content(spec)
    }
}

/**
 * Fixed-height skeleton card to prevent layout jumps while content is loading.
 */
@Composable
fun DsSkeletonCard(
    modifier: Modifier = Modifier,
    height: Dp = 76.dp
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        shape = DesignTokens.BoxShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SubtleShimmerBox(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SubtleShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(14.dp)
                        .clip(CircleShape)
                )
                SubtleShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(11.dp)
                        .clip(CircleShape)
                )
            }
            SubtleShimmerBox(
                modifier = Modifier
                    .width(72.dp)
                    .height(32.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
fun DsSkeletonList(
    count: Int = 5,
    cardHeight: Dp = 76.dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .testTag("ds_skeleton_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(count) {
            DsSkeletonCard(height = cardHeight)
        }
    }
}

/**
 * Consistent empty state card: icon + 1 concise sentence + primary action button.
 */
@Composable
fun DsEmptyState(
    icon: ImageVector,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    DsSurfaceCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("ds_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.size(52.dp)
            ) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = message,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Text(
                text = message,
                style = DsType.bodySecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp)
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onAction,
                    shape = CircleShape,
                    modifier = Modifier.testTag("ds_empty_action_btn")
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

package com.tanos.inami.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.theme.badgeShape

/**
 * A sheet with a title and room for what it offers. It opens at the height of its content.
 * Turn [scrollable] off when the content brings its own lazy list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InamiSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    scrollable: Boolean = true,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier, sheetState = sheetState) {
        InamiSheetContent(title, subtitle = subtitle, scrollable = scrollable, content = content)
    }
}

/** What [InamiSheet] shows, without the sheet around it. */
@Composable
fun InamiSheetContent(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        InamiSheetTitle(title, subtitle = subtitle)
        content()
    }
}

/** The one style for the title of a sheet. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InamiSheetTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One answer in a list where a single one is picked. */
@Composable
fun InamiChoiceRow(
    index: Int,
    count: Int,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {
        if (selected) Icon(Icons.Rounded.Check, contentDescription = null)
    },
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics {
            role = Role.RadioButton
            this.selected = selected
        },
        onClick = onClick,
        enabled = enabled,
        containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
    ) {
        InamiRowText(
            title = title,
            detail = detail,
            color = if (selected) colors.onSecondaryContainer else colors.onSurface,
            detailColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        )
        trailing()
    }
}

/** Title with an optional second line, taking the room its row has left. */
@Composable
fun RowScope.InamiRowText(
    title: String,
    detail: String?,
    color: Color = MaterialTheme.colorScheme.onSurface,
    detailColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrBlank()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = detailColor, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The round icon at the start of a row. */
@Composable
fun InamiRowIcon(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(Modifier.size(40.dp), shape = badgeShape, color = containerColor, contentColor = contentColor) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) }
    }
}

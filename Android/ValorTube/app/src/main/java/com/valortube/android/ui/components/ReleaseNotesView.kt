package com.valortube.android.ui.components

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valortube.android.data.update.ReleaseNoteBlock
import com.valortube.android.data.update.ReleaseNoteKind
import com.valortube.android.data.update.ReleaseNotes
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlinx.coroutines.launch

private val INLINE_MARKDOWN = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\*(.+?)\*|\[([^\]]+)]\([^)]*\)""")

/**
 * Compact preview inside the update dialog. The full notes for only this
 * release open in [ReleaseNotesDialog] so long release histories never bloat
 * the update prompt.
 */
@Composable
internal fun ReleaseNotesPreview(
    version: String,
    notes: String,
    isTv: Boolean,
    isCar: Boolean,
    onViewNotes: () -> Unit,
) {
    val preview = remember(version, notes) { ReleaseNotes.preview(notes, version) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp),
    ) {
        Text(
            "What's new",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            preview,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        UpdateDialogButton(
            text = "View release notes",
            isTv = isTv,
            isCar = isCar,
            onClick = onViewNotes,
        )
    }
}

/** Scrollable, formatted release notes for the release being offered. */
@Composable
fun ReleaseNotesDialog(
    version: String,
    notes: String,
    onDismiss: () -> Unit,
) {
    val formFactor = LocalFormFactor.current
    val isTv = formFactor == FormFactor.Tv
    val isCar = formFactor == FormFactor.CarBox
    val blocks = remember(notes) { ReleaseNotes.blocks(notes) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val bodyFocus = remember { FocusRequester() }
    var bodyFocused by remember { mutableStateOf(false) }

    LaunchedEffect(isTv) {
        if (isTv) runCatching { bodyFocus.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What's new in $version") },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(
                        max = when {
                            isCar -> 140.dp
                            isTv -> 460.dp
                            else -> 380.dp
                        },
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .then(
                        if (isTv) {
                            Modifier
                                .border(
                                    width = 1.dp,
                                    color = if (bodyFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .focusRequester(bodyFocus)
                                .onFocusChanged { bodyFocused = it.isFocused || it.hasFocus }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (event.key) {
                                        Key.DirectionDown -> if (scrollState.canScrollForward) {
                                            scope.launch {
                                                scrollState.animateScrollBy(120f, tween(120))
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                        Key.DirectionUp -> if (scrollState.canScrollBackward) {
                                            scope.launch {
                                                scrollState.animateScrollBy(-120f, tween(120))
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                        else -> false
                                    }
                                }
                                .focusable()
                        } else {
                            Modifier
                        },
                    )
                    .verticalScroll(scrollState)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (blocks.isEmpty()) {
                    Text(
                        ReleaseNotes.plainText(notes).ifBlank { "No release notes were provided for this update." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ReleaseNotesContent(blocks)
                }
            }
        },
        confirmButton = {
            UpdateDialogButton(
                text = "Close",
                isTv = isTv,
                isCar = isCar,
                onClick = onDismiss,
            )
        },
    )
}

@Composable
private fun ReleaseNotesContent(blocks: List<ReleaseNoteBlock>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (block in blocks) {
            when (block.kind) {
                ReleaseNoteKind.Heading -> Text(
                    text = noteInlineText(block.text),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                ReleaseNoteKind.Bullet -> NoteRow(block.text, detail = false)
                ReleaseNoteKind.Detail -> NoteRow(block.text, detail = true)
                ReleaseNoteKind.Paragraph -> Text(
                    text = noteInlineText(block.text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun NoteRow(text: String, detail: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (detail) 18.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(if (detail) 6.dp else 8.dp),
    ) {
        Box(
            Modifier
                .padding(top = if (detail) 7.dp else 6.dp)
                .size(if (detail) 4.dp else 6.dp)
                .clip(CircleShape)
                .background(
                    if (detail) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    else StreamTubeTheme.extra.brand,
                ),
        )
        Text(
            text = noteInlineText(text),
            style = if (detail) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = if (detail) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            lineHeight = if (detail) 18.sp else 21.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun noteInlineText(raw: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    for (match in INLINE_MARKDOWN.findAll(raw)) {
        if (match.range.first > index) append(raw.substring(index, match.range.first))
        val groups = match.groupValues
        when {
            groups[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(groups[1]) }
            groups[2].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(groups[2]) }
            groups[3].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(groups[3]) }
            groups[4].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(groups[4]) }
        }
        index = match.range.last + 1
    }
    if (index < raw.length) append(raw.substring(index))
}

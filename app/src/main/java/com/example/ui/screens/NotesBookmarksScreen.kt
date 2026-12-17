package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BookmarkItem
import com.example.data.SavedNoteItem
import com.example.ui.components.MarkdownText
import com.example.ui.theme.Amber500
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo500
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose500
import com.example.utils.ExportAndShareUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesBookmarksScreen(
    notes: List<SavedNoteItem>,
    bookmarks: List<BookmarkItem>,
    onSearchNotes: (String) -> Unit,
    onCreateNote: (title: String, contentMarkdown: String, tags: List<String>) -> Unit,
    onDeleteNote: (String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var showCreateForm by remember { mutableStateOf(false) }

    var newTitle by remember { mutableStateOf("") }
    var newTags by remember { mutableStateOf("") }
    var newBody by remember { mutableStateOf("") }

    val filteredBookmarks = remember(bookmarks, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) bookmarks else bookmarks.filter {
            it.sessionTitle.lowercase().contains(q) || it.contentMarkdown.lowercase().contains(q)
        }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Bookmarks & Notes",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    "Offline admissions dossier • Copy, share Markdown & export A4 PDF",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { showCreateForm = !showCreateForm },
                colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("toggle_create_note_button"),
            ) {
                Icon(
                    imageVector = if (showCreateForm) Icons.Rounded.Close else Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(if (showCreateForm) "Cancel" else "New Note", style = MaterialTheme.typography.labelLarge)
            }
        }

        // Tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = Indigo500,
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.testTag("notes_tab"),
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.EditNote, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Saved Notes (${notes.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.testTag("bookmarks_tab"),
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.BookmarkBorder, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bookmarks (${bookmarks.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Search box
            item {
                OutlinedTextField(
                    value = search,
                    onValueChange = {
                        search = it
                        if (selectedTab == 0) onSearchNotes(it)
                    },
                    placeholder = {
                        Text(if (selectedTab == 0) "Search notes by title, content, or tag…" else "Search bookmarked replies…")
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notes_search_input"),
                )
            }

            // Inline Create Note Form
            if (showCreateForm) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Indigo500.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "Create Custom Study Note",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Indigo400,
                            )
                            OutlinedTextField(
                                value = newTitle,
                                onValueChange = { newTitle = it },
                                label = { Text("Note Title") },
                                placeholder = { Text("e.g., TUM & RWTH WiSe 2027/28 Checklist") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("new_note_title_input"),
                            )
                            OutlinedTextField(
                                value = newTags,
                                onValueChange = { newTags = it },
                                label = { Text("Tags (comma separated)") },
                                placeholder = { Text("TU9, Visa, Direct Portal") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = newBody,
                                onValueChange = { newBody = it },
                                label = { Text("Markdown Content") },
                                placeholder = { Text("- Check IBCC/HEC attestation\n- Verify IELTS 6.5 deadline…") },
                                minLines = 4,
                                maxLines = 10,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("new_note_body_input"),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                OutlinedButton(
                                    onClick = { showCreateForm = false },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Text("Cancel")
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        val cleanTitle = newTitle.trim()
                                        val cleanBody = newBody.trim()
                                        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) {
                                            onToast("Please enter both a note title and content.")
                                            return@Button
                                        }
                                        val tags = newTags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                        onCreateNote(cleanTitle, cleanBody, tags)
                                        newTitle = ""
                                        newTags = ""
                                        newBody = ""
                                        showCreateForm = false
                                        selectedTab = 0
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("save_new_note_button"),
                                ) {
                                    Text("Save Note")
                                }
                            }
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                if (notes.isEmpty()) {
                    item {
                        EmptyDossierCard(
                            title = "No saved notes yet",
                            body = "Tap \"Save as Note\" on any chat answer, or tap \"New Note\" above to build your offline admissions checklist.",
                        )
                    }
                } else {
                    items(notes, key = { it.noteId }) { note ->
                        NoteCard(
                            note = note,
                            formattedDate = dateFormatter.format(Date(note.updatedAt)),
                            onCopyPlain = {
                                ExportAndShareUtils.copyToClipboard(
                                    context,
                                    note.title,
                                    "${note.title}\n\n${ExportAndShareUtils.markdownToPlainText(note.contentMarkdown)}",
                                )
                                onToast("Copied plain text")
                            },
                            onCopyMd = {
                                ExportAndShareUtils.copyToClipboard(
                                    context,
                                    note.title,
                                    "# ${note.title}\n\n${note.contentMarkdown}",
                                )
                                onToast("Copied Markdown")
                            },
                            onShareMd = {
                                ExportAndShareUtils.shareText(
                                    context,
                                    note.title,
                                    "# ${note.title}\n\n${note.contentMarkdown}",
                                )
                            },
                            onExportPdf = {
                                ExportAndShareUtils.exportAsPdf(
                                    context = context,
                                    title = note.title,
                                    subtitle = "Saved Note • ${dateFormatter.format(Date(note.updatedAt))}${note.sourceModelLabel?.let { " • $it" } ?: ""}",
                                    markdownContent = note.contentMarkdown,
                                )
                            },
                            onOpenChat = note.sourceSessionId?.let { sid -> { onOpenSession(sid) } },
                            onDelete = { onDeleteNote(note.noteId) },
                        )
                    }
                }
            } else {
                if (filteredBookmarks.isEmpty()) {
                    item {
                        EmptyDossierCard(
                            title = "No bookmarked answers yet",
                            body = "Tap the Bookmark icon beneath any advisor response in Chat to pin it here for quick offline comparison and PDF export.",
                        )
                    }
                } else {
                    items(filteredBookmarks, key = { it.messageId }) { bm ->
                        BookmarkCard(
                            bookmark = bm,
                            formattedDate = dateFormatter.format(Date(bm.createdAt)),
                            onCopyPlain = {
                                ExportAndShareUtils.copyToClipboard(
                                    context,
                                    bm.sessionTitle,
                                    ExportAndShareUtils.markdownToPlainText(bm.contentMarkdown),
                                )
                                onToast("Copied plain text")
                            },
                            onCopyMd = {
                                ExportAndShareUtils.copyToClipboard(
                                    context,
                                    bm.sessionTitle,
                                    bm.contentMarkdown,
                                )
                                onToast("Copied Markdown")
                            },
                            onShareMd = {
                                ExportAndShareUtils.shareText(context, bm.sessionTitle, bm.contentMarkdown)
                            },
                            onExportPdf = {
                                ExportAndShareUtils.exportAsPdf(
                                    context = context,
                                    title = bm.sessionTitle,
                                    subtitle = "Bookmarked Answer • ${bm.providerId?.uppercase() ?: "OFFLINE"} • ${bm.modelId ?: "Verified Digest"}",
                                    markdownContent = bm.contentMarkdown,
                                    citations = bm.citations,
                                )
                            },
                            onOpenChat = { onOpenSession(bm.sessionId) },
                            onRemove = { onRemoveBookmark(bm.messageId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDossierCard(title: String, body: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteCard(
    note: SavedNoteItem,
    formattedDate: String,
    onCopyPlain: () -> Unit,
    onCopyMd: () -> Unit,
    onShareMd: () -> Unit,
    onExportPdf: () -> Unit,
    onOpenChat: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        note.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        buildString {
                            append(formattedDate)
                            note.sourceModelLabel?.let { append(" • ").append(it) }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_note_button")) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete note",
                        tint = Rose500,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (note.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    note.tags.forEach { tag ->
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = Indigo400,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(Indigo500.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MarkdownText(markdown = note.contentMarkdown)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ActionIconStrip(
                onCopyPlain = onCopyPlain,
                onCopyMd = onCopyMd,
                onShareMd = onShareMd,
                onExportPdf = onExportPdf,
                onOpenChat = onOpenChat,
            )
        }
    }
}

@Composable
private fun BookmarkCard(
    bookmark: BookmarkItem,
    formattedDate: String,
    onCopyPlain: () -> Unit,
    onCopyMd: () -> Unit,
    onShareMd: () -> Unit,
    onExportPdf: () -> Unit,
    onOpenChat: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Amber500.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        bookmark.sessionTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${bookmark.providerId?.uppercase() ?: "OFFLINE"} • ${bookmark.modelId ?: "Verified Digest"} • Run ${bookmark.runNumber} • $formattedDate",
                        style = MaterialTheme.typography.labelSmall,
                        color = Amber500,
                    )
                }
                IconButton(onClick = onRemove, modifier = Modifier.testTag("remove_bookmark_button")) {
                    Icon(
                        Icons.Outlined.BookmarkRemove,
                        contentDescription = "Remove bookmark",
                        tint = Amber500,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MarkdownText(markdown = bookmark.contentMarkdown)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ActionIconStrip(
                onCopyPlain = onCopyPlain,
                onCopyMd = onCopyMd,
                onShareMd = onShareMd,
                onExportPdf = onExportPdf,
                onOpenChat = onOpenChat,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionIconStrip(
    onCopyPlain: () -> Unit,
    onCopyMd: () -> Unit,
    onShareMd: () -> Unit,
    onExportPdf: () -> Unit,
    onOpenChat: (() -> Unit)?,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onCopyPlain) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy plain text", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onCopyMd) {
            Icon(
                Icons.Outlined.Description,
                contentDescription = "Copy Markdown",
                tint = Indigo400,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onShareMd) {
            Icon(Icons.Outlined.Share, contentDescription = "Share Markdown", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onExportPdf) {
            Icon(
                Icons.Outlined.PictureAsPdf,
                contentDescription = "Export A4 PDF",
                tint = Rose500,
                modifier = Modifier.size(18.dp),
            )
        }
        if (onOpenChat != null) {
            IconButton(onClick = onOpenChat) {
                Icon(
                    Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = "Open source chat",
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

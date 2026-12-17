package com.example.ui.screens

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChatMsg
import com.example.data.GuardrailNotice
import com.example.ui.components.MarkdownText
import com.example.ui.theme.Amber500
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo500
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose500
import com.example.ui.theme.Sky500
import com.example.ui.theme.Violet600
import com.example.utils.ExportAndShareUtils
import java.util.Locale

private data class StarterCard(val title: String, val prompt: String)

private val STARTER_CARDS = listOf(
    StarterCard(
        "Tuition-Free Direct Options",
        "I did BS CS from FAST Lahore with 3.2 CGPA and IELTS 6.5. Which €0-tuition German public universities allow direct application without Uni-Assist for Winter 2027, and how much PKR do I need?",
    ),
    StarterCard(
        "All CS & AI Master's Table (Sorted)",
        "Provide all masters programs in Computer Science and AI related domains, in tabular form. Sort earliest deadline on top with Deadline as the first column.",
    ),
    StarterCard(
        "Expatrio vs. Uni-Assist Fees",
        "Can I apply to TU Munich through Expatrio? Explain TUM Winter 2027 tuition and how Uni-Assist fees work if I apply to 4 programs.",
    ),
    StarterCard(
        "Pakistan FSc, APS & Apostille",
        "I just finished FSc Pre-Engineering in Rawalpindi with 82%. Do I need APS, HEC GAT, or MOFA Apostille for Winter 2027, and when must I apply given the Islamabad embassy visa wait?",
    ),
)

private data class DisplayTurn(
    val key: String,
    val isUser: Boolean,
    val userMsg: ChatMsg? = null,
    val versions: List<ChatMsg> = emptyList(),
    val promptText: String = "",
)

private fun groupIntoTurns(messages: List<ChatMsg>): List<DisplayTurn> {
    val turns = mutableListOf<DisplayTurn>()
    val groupMap = mutableMapOf<String, MutableList<ChatMsg>>()
    var lastPrompt = ""
    for (m in messages) {
        if (m.role == "user") {
            lastPrompt = m.content
            turns += DisplayTurn(key = m.id, isUser = true, userMsg = m, promptText = m.content)
        } else {
            val gid = m.runGroupId ?: m.id
            val enriched = m.copy(pairedPrompt = m.pairedPrompt.ifBlank { lastPrompt })
            val existing = groupMap[gid]
            if (existing != null) {
                existing += enriched
            } else {
                val arr = mutableListOf(enriched)
                groupMap[gid] = arr
                turns += DisplayTurn(key = "grp-$gid", isUser = false, versions = arr, promptText = enriched.pairedPrompt)
            }
        }
    }
    return turns
}

@Composable
fun ChatWorkspaceScreen(
    messages: List<ChatMsg>,
    isStreaming: Boolean,
    activeProvider: String,
    activeModel: String,
    providerConfigured: Boolean,
    onSend: (String) -> Unit,
    onRerun: (promptText: String, runGroupId: String?) -> Unit,
    onToggleBookmark: (messageId: String, nextValue: Boolean) -> Unit,
    onFeedback: (messageId: String, nextValue: Int) -> Unit,
    onSaveNote: (title: String, content: String, tags: List<String>, messageId: String?, modelLabel: String?) -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var editingPromptId by remember { mutableStateOf<String?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var speakingMsgId by remember { mutableStateOf<String?>(null) }
    val expandedCitations = remember { mutableStateMapOf<String, Boolean>() }
    val versionIndices = remember { mutableStateMapOf<String, Int>() }

    var noteDraft by remember { mutableStateOf<Triple<String, String, Pair<String?, String?>>?>(null) }
    var noteTitle by remember { mutableStateOf("") }
    var noteTags by remember { mutableStateOf("WiSe2027, Germany") }

    // Android native TextToSpeech (UI state mutations posted safely onto main thread)
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    DisposableEffect(context) {
        var instance: TextToSpeech? = null
        try {
            instance = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        val langResult = instance?.setLanguage(Locale.US)
                        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                            instance?.language = Locale.getDefault()
                        }
                        instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) {
                                mainHandler.post { speakingMsgId = null }
                            }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post { speakingMsgId = null }
                            }
                            override fun onError(utteranceId: String?, errorCode: Int) {
                                mainHandler.post { speakingMsgId = null }
                            }
                        })
                        mainHandler.post { tts = instance }
                    } catch (_: Exception) {
                        mainHandler.post { tts = null }
                    }
                }
            }
        } catch (_: Exception) {
            instance = null
        }
        onDispose {
            try {
                instance?.stop()
                instance?.shutdown()
            } catch (_: Exception) {
                // Best-effort cleanup when TTS service is already detached
            }
            tts = null
        }
    }

    val turns = remember(messages) { groupIntoTurns(messages) }
    val listState = rememberLazyListState()
    LaunchedEffect(turns.size, messages.lastOrNull()?.content?.length) {
        if (turns.isNotEmpty()) {
            listState.animateScrollToItem(turns.lastIndex)
        }
    }

    // Save-as-Note Modal
    noteDraft?.let { (_, body, meta) ->
        AlertDialog(
            onDismissRequest = { noteDraft = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.EditNote, null, tint = Indigo500)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Answer as Research Note", style = MaterialTheme.typography.titleMedium)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        label = { Text("Note Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = noteTags,
                        onValueChange = { noteTags = it },
                        label = { Text("Tags (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "${body.length} chars of Markdown will be saved locally.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (noteTitle.isNotBlank()) {
                            onSaveNote(
                                noteTitle.trim(),
                                body,
                                noteTags.split(",").map { it.trim() }.filter { it.isNotBlank() },
                                meta.first,
                                meta.second,
                            )
                            noteDraft = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                ) { Text("Save Note") }
            },
            dismissButton = {
                TextButton(onClick = { noteDraft = null }) { Text("Cancel") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        // Scrollable Feed
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (turns.isEmpty()) {
                item {
                    WelcomeHero(
                        activeProvider = activeProvider,
                        activeModel = activeModel,
                        providerConfigured = providerConfigured,
                        onOpenSettings = onOpenSettings,
                        onStarterClick = onSend,
                    )
                }
            } else {
                items(turns, key = { it.key }) { turn ->
                    if (turn.isUser && turn.userMsg != null) {
                        val u = turn.userMsg
                        val isEditing = editingPromptId == u.id
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isEditing) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth(0.92f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(1.dp, Indigo500, RoundedCornerShape(16.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = editDraft,
                                        onValueChange = { editDraft = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 5,
                                    )
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { editingPromptId = null }) { Text("Cancel") }
                                        Button(
                                            onClick = {
                                                val t = editDraft.trim()
                                                editingPromptId = null
                                                if (t.isNotEmpty()) onSend(t)
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                                        ) { Text("Send Edited") }
                                    }
                                }
                            } else {
                                Surface(
                                    color = Indigo600,
                                    shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
                                    modifier = Modifier.widthIn(max = 310.dp),
                                ) {
                                    Text(
                                        text = u.content,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    MiniActionIcon(Icons.Outlined.ContentCopy, "Copy prompt") {
                                        ExportAndShareUtils.copyToClipboard(context, "Prompt", u.content)
                                        onToast("Copied prompt")
                                    }
                                    MiniActionIcon(Icons.Outlined.Edit, "Edit and re-send") {
                                        editingPromptId = u.id
                                        editDraft = u.content
                                    }
                                }
                            }
                        }
                    } else {
                        val versions = turn.versions
                        val rawIdx = versionIndices[turn.key] ?: versions.lastIndex
                        val safeIdx = rawIdx.coerceIn(0, versions.lastIndex)
                        val msg = versions[safeIdx]
                        val isLatestStreaming = isStreaming && turn.key == turns.lastOrNull()?.key && safeIdx == versions.lastIndex

                        AssistantTurnCard(
                            msg = msg,
                            versionIndex = safeIdx,
                            versionCount = versions.size,
                            onPrevVersion = { versionIndices[turn.key] = (safeIdx - 1).coerceAtLeast(0) },
                            onNextVersion = { versionIndices[turn.key] = (safeIdx + 1).coerceAtMost(versions.lastIndex) },
                            isStreaming = isLatestStreaming,
                            citationsOpen = expandedCitations[msg.id] ?: false,
                            onToggleCitations = { expandedCitations[msg.id] = !(expandedCitations[msg.id] ?: false) },
                            isSpeaking = speakingMsgId == msg.id,
                            onToggleSpeak = {
                                val engine = tts
                                if (engine == null) {
                                    onToast("Text-to-Speech is unavailable on this device.")
                                } else if (speakingMsgId == msg.id) {
                                    try {
                                        engine.stop()
                                    } catch (_: Exception) {
                                        // Ignore engine stop errors
                                    }
                                    speakingMsgId = null
                                } else {
                                    val plain = ExportAndShareUtils.markdownToPlainText(msg.content)
                                    try {
                                        speakingMsgId = msg.id
                                        val rc = engine.speak(plain, TextToSpeech.QUEUE_FLUSH, null, msg.id)
                                        if (rc != TextToSpeech.SUCCESS) {
                                            speakingMsgId = null
                                            onToast("Unable to start Text-to-Speech playback.")
                                        }
                                    } catch (_: Exception) {
                                        speakingMsgId = null
                                        onToast("Unable to start Text-to-Speech playback.")
                                    }
                                }
                            },
                            onCopyPlain = {
                                ExportAndShareUtils.copyToClipboard(context, "Advisor Reply", ExportAndShareUtils.markdownToPlainText(msg.content))
                                onToast("Copied Plain Text")
                            },
                            onCopyMd = {
                                ExportAndShareUtils.copyToClipboard(context, "Advisor Markdown", msg.content)
                                onToast("Copied Markdown")
                            },
                            onRerun = {
                                if (turn.promptText.isNotBlank()) onRerun(turn.promptText, msg.runGroupId)
                            },
                            onShareMd = {
                                ExportAndShareUtils.shareText(context, "German Uni Advisor — WiSe 2027/28", msg.content)
                            },
                            onExportPdf = {
                                ExportAndShareUtils.exportAsPdf(
                                    context = context,
                                    title = turn.promptText.take(60).ifBlank { "German Uni Advisor Dossier" },
                                    subtitle = "${msg.providerId ?: activeProvider} • ${msg.modelId ?: activeModel} • Run #${msg.runNumber}",
                                    markdownContent = msg.content,
                                    citations = msg.citations,
                                )
                            },
                            onToggleBookmark = { onToggleBookmark(msg.id, !msg.isBookmarked) },
                            onOpenSaveNote = {
                                noteTitle = turn.promptText.take(48).ifBlank { "WiSe 2027/28 Research Note" }
                                noteTags = "WiSe2027, Germany"
                                noteDraft = Triple(noteTitle, msg.content, msg.id to "${msg.providerId ?: activeProvider}/${msg.modelId ?: activeModel}")
                            },
                            onFeedback = { v -> onFeedback(msg.id, if (msg.feedback == v) 0 else v) },
                            onPromptClick = onSend,
                            onOpenSettings = onOpenSettings,
                        )
                    }
                }
            }
        }

        // Bottom Sticky Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = {
                            Text(
                                "Ask about German universities, Anabin, fees, visas…",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Indigo500,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.background,
                            unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input"),
                    )
                    Spacer(Modifier.width(8.dp))
                    if (isStreaming) {
                        IconButton(
                            onClick = onStop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Rose500)
                                .testTag("stop_button"),
                        ) {
                            Icon(Icons.Rounded.Stop, stringResource(R.string.cd_stop_streaming), tint = Color.White)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val t = input.trim()
                                if (t.isNotEmpty()) {
                                    input = ""
                                    onSend(t)
                                }
                            },
                            enabled = input.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (input.isNotBlank()) Indigo600 else MaterialTheme.colorScheme.surfaceVariant)
                                .testTag("send_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                stringResource(R.string.cd_send_message),
                                tint = if (input.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeHero(
    activeProvider: String,
    activeModel: String,
    providerConfigured: Boolean,
    onOpenSettings: () -> Unit,
    onStarterClick: (String) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(Indigo500, Violet600))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.School, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "German Public University Advisor",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Layman-friendly, citation-verified guidance for Winter Semester 2027/28 — tailored for Pakistan (PK). Ask about Direct vs. Uni-Assist/VPD channels, Anabin H+ status, EUR/PKR costs, or Islamabad/Karachi visa queues.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(99.dp),
            color = if (providerConfigured) Emerald500.copy(alpha = 0.14f) else Amber500.copy(alpha = 0.14f),
            modifier = Modifier
                .border(
                    1.dp,
                    if (providerConfigured) Emerald500.copy(alpha = 0.45f) else Amber500.copy(alpha = 0.45f),
                    RoundedCornerShape(99.dp),
                )
                .clickable(onClick = onOpenSettings),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (providerConfigured) Emerald500 else Amber500)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (providerConfigured) "Active: ${activeProvider.uppercase()} • $activeModel"
                    else "${activeProvider.uppercase()} • $activeModel (Offline Digest — Tap to Add Key)",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (providerConfigured) Emerald500 else Amber500,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            STARTER_CARDS.forEachIndexed { idx, card ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { onStarterClick(card.prompt) }
                        .testTag("starter_card_$idx"),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(card.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            card.prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantTurnCard(
    msg: ChatMsg,
    versionIndex: Int,
    versionCount: Int,
    onPrevVersion: () -> Unit,
    onNextVersion: () -> Unit,
    isStreaming: Boolean,
    citationsOpen: Boolean,
    onToggleCitations: () -> Unit,
    isSpeaking: Boolean,
    onToggleSpeak: () -> Unit,
    onCopyPlain: () -> Unit,
    onCopyMd: () -> Unit,
    onRerun: () -> Unit,
    onShareMd: () -> Unit,
    onExportPdf: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenSaveNote: () -> Unit,
    onFeedback: (Int) -> Unit,
    onPromptClick: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Model badge + Run switcher
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Indigo500, Violet600))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${msg.providerId ?: "advisor"} • ${msg.modelId ?: "rag"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isStreaming) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(strokeWidth = 2.dp, color = Indigo400, modifier = Modifier.size(12.dp))
                }
            }
            if (versionCount > 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrevVersion, enabled = versionIndex > 0) {
                        Icon(Icons.Rounded.ChevronLeft, "Previous run", modifier = Modifier.size(18.dp))
                    }
                    Text(
                        "Run ${versionIndex + 1}/$versionCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Indigo400,
                    )
                    IconButton(onClick = onNextVersion, enabled = versionIndex < versionCount - 1) {
                        Icon(Icons.Rounded.ChevronRight, "Next run", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Guardrail / Advisory Notice Cards
        msg.notices.forEach { notice ->
            NoticeCard(notice, onPromptClick, onOpenSettings)
        }

        // Application Channel Badges
        if (msg.channelBadges.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                msg.channelBadges.forEach { b ->
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = Indigo500.copy(alpha = 0.12f),
                        modifier = Modifier.border(1.dp, Indigo500.copy(alpha = 0.35f), RoundedCornerShape(99.dp)),
                    ) {
                        Text(
                            text = "${b.title.take(24)} • ${b.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Indigo400,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // Main Assistant Markdown Card
        if (msg.content.isNotBlank() || isStreaming) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    if (msg.content.isBlank() && isStreaming) {
                        Text("Searching verified WiSe 2027/28 sources…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        MarkdownText(msg.content)
                    }
                }
            }
        }

        // Expandable Citations Chip Row
        if (msg.citations.isNotEmpty()) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleCitations)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    Text(
                        "${msg.citations.size} Verified Source(s)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Emerald500,
                    )
                    Icon(
                        if (citationsOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        null,
                        tint = Emerald500,
                        modifier = Modifier.size(16.dp),
                    )
                }
                AnimatedVisibility(visible = citationsOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        msg.citations.forEach { c ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                    .clickable { ExportAndShareUtils.openSafeUrl(context, c.url) },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text("[${c.id}]", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Indigo400)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(c.title, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(c.trustTier, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Icon(Icons.Outlined.OpenInNew, stringResource(R.string.cd_open_external_url), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Big-Tech Productivity Action Bar
        if (msg.content.isNotBlank() && !isStreaming) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniActionIcon(Icons.Outlined.Description, "Copy Plain Text", onClick = onCopyPlain)
                MiniActionIcon(Icons.Outlined.Code, "Copy Markdown", onClick = onCopyMd)
                MiniActionIcon(Icons.Outlined.Refresh, "Re-run", onClick = onRerun)
                MiniActionIcon(
                    if (msg.isBookmarked) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                    "Bookmark",
                    tint = if (msg.isBookmarked) Amber500 else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onToggleBookmark,
                )
                MiniActionIcon(Icons.Outlined.EditNote, "Save as Note", onClick = onOpenSaveNote)
                MiniActionIcon(Icons.Outlined.PictureAsPdf, "Export PDF", onClick = onExportPdf)
                MiniActionIcon(Icons.Outlined.Share, "Share Markdown", onClick = onShareMd)
                MiniActionIcon(
                    if (isSpeaking) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                    if (isSpeaking) "Stop Audio" else "Read Aloud",
                    tint = if (isSpeaking) Indigo400 else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onToggleSpeak,
                )
                MiniActionIcon(
                    if (msg.feedback == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                    "Helpful",
                    tint = if (msg.feedback == 1) Emerald500 else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { onFeedback(1) },
                )
                MiniActionIcon(
                    if (msg.feedback == -1) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                    "Not helpful",
                    tint = if (msg.feedback == -1) Rose500 else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { onFeedback(-1) },
                )
            }
        }
    }
}

@Composable
private fun MiniActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoticeCard(
    notice: GuardrailNotice,
    onPromptClick: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val accent = when (notice.severity) {
        "HIGH" -> Rose500
        "AMBER" -> Amber500
        "INDIGO" -> Indigo400
        else -> Sky500
    }
    val icon = when (notice.severity) {
        "HIGH" -> Icons.Outlined.Shield
        "AMBER" -> Icons.Outlined.WarningAmber
        "INDIGO" -> Icons.Rounded.AutoAwesome
        else -> Icons.Outlined.Info
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.11f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(14.dp)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text(notice.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = accent)
            }
            MarkdownText(notice.message)
            if (notice.category.contains("KEY_MISSING") ||
                notice.category.contains("AUTH_ERROR") ||
                notice.category.contains("CAP_REACHED") ||
                notice.category.contains("NOT_FOUND")
            ) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.height(48.dp),
                ) { Text("Open API Keys & RAG Tuning") }
            }
            if (notice.suggestedPrompts.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    notice.suggestedPrompts.forEach { sp ->
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(99.dp))
                                .clickable { onPromptClick(sp) },
                        ) {
                            Text(
                                text = sp,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

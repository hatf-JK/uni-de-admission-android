package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ProgramItem
import com.example.ui.theme.Amber500
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Rose500
import com.example.ui.theme.Violet500
import com.example.utils.ExportAndShareUtils
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramExplorerScreen(programs: List<ProgramItem>) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("ALL") }
    var lang by remember { mutableStateOf("ALL") }
    var channel by remember { mutableStateOf("ALL") }
    var freeOnly by remember { mutableStateOf(false) }

    val filtered = remember(programs, query, level, lang, channel, freeOnly) {
        val q = query.trim().lowercase()
        programs.filter { p ->
            (level == "ALL" || p.degreeLevel == level) &&
                (lang == "ALL" || p.teachingLanguage == lang) &&
                (channel == "ALL" || p.applicationChannel == channel) &&
                (!freeOnly || p.tuitionFeeEur == 0.0) &&
                (q.isEmpty() ||
                    p.titleEn.lowercase().contains(q) ||
                    p.university.lowercase().contains(q) ||
                    p.universityShort.lowercase().contains(q) ||
                    p.city.lowercase().contains(q) ||
                    p.subjectCluster.lowercase().contains(q))
        }.sortedWith(compareBy({ it.appFinalDeadline == null }, { it.appFinalDeadline ?: "9999" }, { it.universityShort }))
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Program Explorer (WiSe 2027/28)", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Golden Seed Cohort across all 9 TU9 + major public universities & HAWs. Explicitly separates Direct, Uni-Assist Full, VPD, DoSV & Dual Parallel channels.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search university, city, AI, CS, Data…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("program_search_input"),
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        listOf("ALL" to "All Levels", "MASTER" to "Master's", "BACHELOR" to "Bachelor's", "STUDIENKOLLEG" to "Studienkolleg")
                            .forEach { (id, lbl) ->
                                FilterChip(selected = level == id, onClick = { level = id }, label = { Text(lbl) })
                            }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        listOf("ALL" to "All Langs", "EN" to "English", "DE" to "German", "BILINGUAL" to "Bilingual")
                            .forEach { (id, lbl) ->
                                FilterChip(selected = lang == id, onClick = { lang = id }, label = { Text(lbl) })
                            }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        listOf(
                            "ALL" to "All Channels",
                            "DIRECT_UNI_PORTAL" to "Direct (€0)",
                            "UNI_ASSIST_FULL" to "Uni-Assist Full",
                            "HYBRID_VPD_PLUS_DIRECT" to "Hybrid VPD",
                            "HYBRID_DOSV_HOCHSCHULSTART" to "DoSV",
                            "DUAL_PARALLEL" to "Dual Parallel",
                        ).forEach { (id, lbl) ->
                            FilterChip(selected = channel == id, onClick = { channel = id }, label = { Text(lbl) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(checked = freeOnly, onCheckedChange = { freeOnly = it })
                        Text("€0 general tuition only", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text("${filtered.size} program(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { p ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.universityShort, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Indigo400)
                                if (p.isTu9) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = Violet500.copy(alpha = 0.16f)) {
                                        Text("TU9", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Violet500, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                                Text("${p.stateCode} • ${p.degreeLevel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(p.titleEn, style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = { ExportAndShareUtils.openSafeUrl(context, p.programUrl) }) {
                            Icon(Icons.Outlined.OpenInNew, stringResource(R.string.cd_open_external_url), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(p.channelLabel, Indigo400)
                        Pill(
                            if (p.tuitionFeeEur == 0.0) "€0 Tuition" else "€${String.format(Locale.US, "%,.0f", p.tuitionFeeEur)}/sem",
                            if (p.tuitionFeeEur == 0.0) Emerald500 else Amber500,
                        )
                        Pill("Lang: ${p.teachingLanguage}", MaterialTheme.colorScheme.onSurfaceVariant)
                        p.minIeltsOverall?.let { Pill("IELTS $it+", MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (p.requiresGre) Pill("GRE Req", Rose500)
                    }

                    if (p.channelDetails.isNotBlank()) {
                        Text(p.channelDetails, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Deadline: ${p.appFinalDeadline ?: "TBD"} (${p.confirmationStatus.replace("_", " ").lowercase()})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        )
                        Text(
                            "~€${String.format(Locale.US, "%.0f", p.semesterFeeEur)}/sem",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = color,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

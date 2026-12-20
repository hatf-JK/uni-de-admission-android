package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.engines.AnabinCheckResult
import com.example.engines.BavarianGradeResult
import com.example.ui.theme.Amber500
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo500
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose500

private val QUALIFICATIONS = listOf(
    "PK_BS_BE_16YR" to "16-Year 4-Yr BS / BE / BSc (Hons) / 14+2 MSc",
    "PK_ADP_BA_BSC_14YR" to "14-Year ADP / 2-Year BA/BSc",
    "PK_GCE_ALEVELS" to "Cambridge / GCE A-Levels (in Pakistan)",
    "PK_HSSC_12YR" to "12-Year FSc / HSSC / ICS (Intermediate)",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AnabinGradeScreen(
    anabinResult: AnabinCheckResult?,
    gradeResult: BavarianGradeResult?,
    onCheckAnabin: (query: String, qualificationId: String) -> Unit,
    onComputeGrade: (obtained: Double, maxGrade: Double, minPass: Double) -> Unit,
) {
    var uniQuery by remember { mutableStateOf("FAST Lahore") }
    var qualId by remember { mutableStateOf("PK_BS_BE_16YR") }
    var qualMenuOpen by remember { mutableStateOf(false) }

    var obtained by remember { mutableStateOf("3.2") }
    var maxGrade by remember { mutableStateOf("4.0") }
    var minPass by remember { mutableStateOf("2.0") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Explore, null, tint = Indigo500)
                    Spacer(Modifier.width(8.dp))
                    Text("Anabin & Bavarian CGPA", style = MaterialTheme.typography.headlineSmall)
                }
                Text(
                    "Verify Pakistani university H+ / H+/- / H- status, 12-yr FSc vs. A-Level vs. 14-yr ADP vs. 16-yr BS pathways, and convert CGPA using the exact KMK truncation rule.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Panel 1: Anabin University & Pathway Resolver
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("1. Anabin University & Pathway Resolver", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(
                        value = uniQuery,
                        onValueChange = { uniQuery = it },
                        label = { Text("University Name or Alias") },
                        placeholder = { Text("e.g., NUST, FAST Lahore, LUMS, Virtual University…") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("anabin_query_input"),
                    )

                    ExposedDropdownMenuBox(expanded = qualMenuOpen, onExpandedChange = { qualMenuOpen = it }) {
                        OutlinedTextField(
                            value = QUALIFICATIONS.firstOrNull { it.first == qualId }?.second ?: qualId,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Qualification Completed") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(qualMenuOpen) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(expanded = qualMenuOpen, onDismissRequest = { qualMenuOpen = false }) {
                            QUALIFICATIONS.forEach { (id, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, style = MaterialTheme.typography.bodySmall) },
                                    onClick = {
                                        qualId = id
                                        qualMenuOpen = false
                                    },
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { if (uniQuery.isNotBlank()) onCheckAnabin(uniQuery.trim(), qualId) },
                        colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_anabin_button"),
                    ) { Text("Check Anabin Status & Route") }

                    anabinResult?.let { res ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (res.bestMatch != null) {
                                    val bm = res.bestMatch
                                    val badgeColor = when (bm.anabinStatus) {
                                        "H+" -> Emerald500
                                        "H+/-" -> Amber500
                                        else -> Rose500
                                    }
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(bm.nameOfficial, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                            Text(
                                                "${bm.city} • ${bm.sector} • HEC: ${if (bm.hecRecognized) "Yes" else "No"} (${bm.score}% match)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Surface(shape = RoundedCornerShape(99.dp), color = badgeColor.copy(alpha = 0.2f)) {
                                            Text(
                                                bm.anabinStatus,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                    if (bm.notes.isNotBlank()) {
                                        Text(bm.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    Text(
                                        "No high-confidence match in local seed — verify on anabin.kmk.org directly.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Amber500,
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text("Route: ${res.germanRoute}", style = MaterialTheme.typography.titleSmall, color = Indigo400)
                                Text(res.routeSummary, style = MaterialTheme.typography.bodySmall)

                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusTag(
                                        label = "APS Required: ${if (res.apsRequired) "YES" else "NO"}",
                                        color = if (res.apsRequired) Amber500 else Emerald500,
                                        isPositive = !res.apsRequired,
                                    )
                                    StatusTag(
                                        label = "MOFA Apostille: ${if (res.hagueApostilleValid) "VALID" else "NO (Art. 12 Objection)"}",
                                        color = if (res.hagueApostilleValid) Emerald500 else Rose500,
                                        isPositive = res.hagueApostilleValid,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Panel 2: Modified Bavarian Formula Calculator
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("2. Modified Bavarian Formula (Truncated)", style = MaterialTheme.typography.titleMedium)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = obtained,
                            onValueChange = { obtained = it },
                            label = { Text("Your CGPA") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = maxGrade,
                            onValueChange = { maxGrade = it },
                            label = { Text("N_max") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = minPass,
                            onValueChange = { minPass = it },
                            label = { Text("N_min") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Button(
                        onClick = {
                            val o = obtained.toDoubleOrNull()
                            val mx = maxGrade.toDoubleOrNull()
                            val mn = minPass.toDoubleOrNull()
                            if (o != null && mx != null && mn != null) onComputeGrade(o, mx, mn)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("compute_grade_button"),
                    ) { Text("Convert to German Grade") }

                    gradeResult?.let { gr ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = gr.germanGrade.toString(),
                                        style = MaterialTheme.typography.displayLarge,
                                        color = Indigo400,
                                    )
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(gr.descriptor, style = MaterialTheme.typography.titleSmall, color = Emerald500)
                                        Text("Exact: ${gr.exactUntruncated}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(gr.competitivenessSummary, style = MaterialTheme.typography.bodySmall)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Amber500.copy(alpha = 0.12f),
                                    modifier = Modifier.border(1.dp, Amber500.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                                ) {
                                    Text(
                                        gr.uniAssistWarning,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Amber500,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusTag(label: String, color: androidx.compose.ui.graphics.Color, isPositive: Boolean) {
    Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.14f)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Icon(
                if (isPositive) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                null,
                tint = color,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = color)
        }
    }
}

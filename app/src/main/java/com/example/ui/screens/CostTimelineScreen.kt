package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import com.example.engines.CostEstimateResponse
import com.example.engines.TimelineResponse
import com.example.ui.theme.Amber500
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo500
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose500
import java.util.Locale

private val FEE_RULES = listOf(
    "NW" to "NRW / Berlin / Hesse (€0 Tuition)",
    "BW" to "Baden-Württemberg (€1,500/sem)",
    "tum" to "TUM WiSe 2027/28 Hike (BayHIG)",
    "thi-ingolstadt" to "THI Ingolstadt (BayHIG)",
    "th-nuernberg" to "TH Nürnberg (BayHIG)",
    "hm-muenchen" to "HM Munich (BayHIG)",
    "oth-regensburg" to "OTH Regensburg (€500/sem)",
)

private val REGIONS = listOf(
    "Punjab" to "Punjab / ICT (Islamabad Embassy)",
    "Khyber Pakhtunkhwa" to "KPK / GB / AJK (Islamabad Embassy)",
    "Sindh" to "Sindh (Karachi Consulate)",
    "Balochistan" to "Balochistan (Karachi Consulate)",
)

private val LEVELS = listOf("MASTER" to "Master's", "BACHELOR" to "Bachelor's", "STUDIENKOLLEG" to "Studienkolleg")
private val BAYHIG_KEYS = setOf("tum", "th-nuernberg", "hm-muenchen", "thi-ingolstadt", "oth-regensburg")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CostTimelineScreen(
    costResult: CostEstimateResponse?,
    timelineResult: TimelineResponse?,
    onCalculate: (
        uaCount: Int,
        directCount: Int,
        degreeLevel: String,
        stateCode: String,
        uniKey: String?,
        includeGre: Boolean,
        region: String,
    ) -> Unit,
) {
    var uaText by remember { mutableStateOf("3") }
    var directText by remember { mutableStateOf("2") }
    var level by remember { mutableStateOf("MASTER") }
    var feeRule by remember { mutableStateOf("NW") }
    var region by remember { mutableStateOf("Punjab") }
    var includeGre by remember { mutableStateOf(false) }

    var levelOpen by remember { mutableStateOf(false) }
    var feeOpen by remember { mutableStateOf(false) }
    var regionOpen by remember { mutableStateOf(false) }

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
                    Icon(Icons.Outlined.Calculate, null, tint = Indigo500)
                    Spacer(Modifier.width(8.dp))
                    Text("Cost & Visa Timeline", style = MaterialTheme.typography.headlineSmall)
                }
                Text(
                    "Exact Uni-Assist tiered pricing (€75 + €30×(n−1)), TUM/BW tuition, Blocked Account (€11,904 + €175 SWIFT), IBCC/HEC/MOFA fees, and Islamabad vs. Karachi visa queues.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Inputs Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = uaText,
                            onValueChange = { uaText = it },
                            label = { Text("Uni-Assist Courses") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = directText,
                            onValueChange = { directText = it },
                            label = { Text("Direct Portals") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    SimpleDropdown(
                        label = "Target Degree Level",
                        selectedLabel = LEVELS.first { it.first == level }.second,
                        options = LEVELS,
                        expanded = levelOpen,
                        onExpandChange = { levelOpen = it },
                        onSelect = { level = it },
                    )
                    SimpleDropdown(
                        label = "State / Tuition Fee Rule",
                        selectedLabel = FEE_RULES.first { it.first == feeRule }.second,
                        options = FEE_RULES,
                        expanded = feeOpen,
                        onExpandChange = { feeOpen = it },
                        onSelect = { feeRule = it },
                    )
                    SimpleDropdown(
                        label = "Pakistan Province / Mission",
                        selectedLabel = REGIONS.first { it.first == region }.second,
                        options = REGIONS,
                        expanded = regionOpen,
                        onExpandChange = { regionOpen = it },
                        onSelect = { region = it },
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(checked = includeGre, onCheckedChange = { includeGre = it })
                        Text("Include GRE General Test (€205)", style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        onClick = {
                            val ua = uaText.toIntOrNull()?.coerceIn(0, 30) ?: 0
                            val dir = directText.toIntOrNull()?.coerceIn(0, 30) ?: 0
                            val isBay = feeRule in BAYHIG_KEYS
                            onCalculate(ua, dir, level, if (isBay) "BY" else feeRule, if (isBay) feeRule else null, includeGre, region)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("calculate_cost_timeline_button"),
                    ) { Text("Calculate Plan") }
                }
            }
        }

        // Cost Breakdown Card
        costResult?.let { c ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Itemized Budget (1 EUR = ${c.eurToLocalRate} ${c.currencyCode})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            SummaryBox(
                                label = "Pre-Departure",
                                eur = "€${fmt(c.upfrontPreDepartureEur)}",
                                local = "${c.currencyCode} ${fmt(c.upfrontPreDepartureLocal)}",
                                highlight = false,
                                modifier = Modifier.weight(1f),
                            )
                            SummaryBox(
                                label = "Year-1 Grand Total",
                                eur = "€${fmt(c.grandTotalYear1Eur)}",
                                local = "${c.currencyCode} ${fmt(c.grandTotalYear1Local)}",
                                highlight = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        c.items.forEach { it ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(it.label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                    Text(it.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("€${fmt(it.eur)}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                    Text(fmt(it.localAmount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }

        // Reverse Visa Timeline Card
        timelineResult?.let { tl ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.CalendarMonth, null, tint = Indigo400)
                                Spacer(Modifier.width(6.dp))
                                Text("${tl.missionName}", style = MaterialTheme.typography.titleMedium)
                            }
                            Surface(shape = RoundedCornerShape(99.dp), color = Amber500.copy(alpha = 0.16f)) {
                                Text(
                                    "Queue: ${tl.estimatedPortalWaitMonths}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Amber500,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Amber500.copy(alpha = 0.12f),
                            modifier = Modifier.border(1.dp, Amber500.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.WarningAmber, null, tint = Amber500, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tl.onTrackStatus, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = Amber500)
                                }
                                tl.remonstrationWarning?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        tl.milestones.forEach { m ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(m.phase, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Indigo400)
                                        Text("${m.targetDate} • ${m.windowLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(m.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                    Text(m.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        tl.securityAlerts.forEach { alert ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Rose500.copy(alpha = 0.12f),
                                modifier = Modifier.border(1.dp, Rose500.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                            ) {
                                Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Outlined.Shield, null, tint = Rose500, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(alert.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Rose500)
                                        Text(alert.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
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
private fun SummaryBox(label: String, eur: String, local: String, highlight: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlight) Indigo500.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(eur, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = if (highlight) Indigo400 else MaterialTheme.colorScheme.onSurface)
            Text(local, style = MaterialTheme.typography.labelSmall, color = Indigo400)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleDropdown(
    label: String,
    selectedLabel: String,
    options: List<Pair<String, String>>,
    expanded: Boolean,
    onExpandChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
) {
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandChange) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandChange(false) }) {
            options.forEach { (id, lbl) ->
                DropdownMenuItem(text = { Text(lbl, style = MaterialTheme.typography.bodySmall) }, onClick = {
                    onSelect(id)
                    onExpandChange(false)
                })
            }
        }
    }
}

private fun fmt(v: Double): String = String.format(Locale.US, "%,.0f", v)

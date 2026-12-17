package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DiscoveredModelInfo
import com.example.data.ProviderRow
import com.example.data.TuningConfig
import com.example.llm.LlmGateway
import com.example.ui.theme.Amber500
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo500
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose500
import com.example.utils.ExportAndShareUtils
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProvidersTuningScreen(
    providers: List<ProviderRow>,
    tuning: TuningConfig,
    selectedProviderId: String,
    modelOptions: List<DiscoveredModelInfo>,
    modelSource: String,
    discoveringModels: Boolean,
    providerFeedback: Pair<Boolean, String>?,
    dailyTokensUsed: Int,
    onSelectProviderTab: (String) -> Unit,
    onRefreshModels: (providerId: String, keyOverride: String?, baseUrlOverride: String?) -> Unit,
    onSaveProviderKey: (
        providerId: String,
        apiKey: String,
        keyType: String,
        storageMode: String,
        baseUrl: String?,
        modelId: String,
    ) -> Unit,
    onActivateProviderModel: (providerId: String, modelId: String) -> Unit,
    onWipeProviderKey: (String) -> Unit,
    onSaveTuning: (TuningConfig) -> Unit,
) {
    val context = LocalContext.current
    val selectedRow = providers.find { it.spec.providerId == selectedProviderId }
        ?: providers.firstOrNull()
    val spec = selectedRow?.spec ?: LlmGateway.specFor(selectedProviderId)

    var apiKeyInput by remember(selectedProviderId) { mutableStateOf("") }
    var showKey by remember(selectedProviderId) { mutableStateOf(false) }
    var keyType by remember(selectedProviderId, selectedRow?.keyType) {
        mutableStateOf(selectedRow?.keyType ?: spec.allowedKeyTypes.first())
    }
    var storageMode by remember(selectedProviderId, selectedRow?.storageMode) {
        mutableStateOf(selectedRow?.storageMode ?: "encrypted_disk")
    }
    var baseUrl by remember(selectedProviderId, selectedRow?.baseUrl) {
        mutableStateOf(selectedRow?.baseUrl ?: spec.defaultBaseUrl.orEmpty())
    }
    var selectedModel by remember(selectedProviderId, selectedRow?.defaultModel, tuning.activeModel) {
        mutableStateOf(
            if (tuning.activeProvider == selectedProviderId && tuning.activeModel.isNotBlank()) {
                tuning.activeModel
            } else {
                selectedRow?.defaultModel ?: spec.recommendedModels.first()
            }
        )
    }
    var customModelMode by remember(selectedProviderId) { mutableStateOf(false) }
    var customModelInput by remember(selectedProviderId) { mutableStateOf(selectedModel) }

    // Keep dropdown selection valid when live model discovery updates options
    LaunchedEffect(modelOptions, selectedProviderId) {
        if (!customModelMode && modelOptions.isNotEmpty() && modelOptions.none { it.id == selectedModel }) {
            selectedModel = modelOptions.firstOrNull { it.isRecommended && !it.isDeprecated }?.id
                ?: modelOptions.first().id
        }
    }

    var keyTypeOpen by remember { mutableStateOf(false) }
    var storageOpen by remember { mutableStateOf(false) }
    var modelOpen by remember { mutableStateOf(false) }

    // Tuning local state synced with persisted TuningConfig
    var temperature by remember(tuning) { mutableDoubleStateOf(tuning.temperature) }
    var topP by remember(tuning) { mutableDoubleStateOf(tuning.topP) }
    var maxOutputTokens by remember(tuning) { mutableIntStateOf(tuning.maxOutputTokens) }
    var topK by remember(tuning) { mutableIntStateOf(tuning.topK) }
    var rerankTopN by remember(tuning) { mutableIntStateOf(tuning.rerankTopN) }
    var hybridAlpha by remember(tuning) { mutableDoubleStateOf(tuning.hybridAlpha) }
    var abstentionFloor by remember(tuning) { mutableDoubleStateOf(tuning.abstentionFloor) }
    var eurToPkrText by remember(tuning) { mutableStateOf(tuning.eurToLocalRate.toInt().toString()) }
    var sessionCapText by remember(tuning) { mutableStateOf(tuning.sessionTokenCap.toString()) }
    var dailyCapText by remember(tuning) { mutableStateOf(tuning.dailyTokenCap.toString()) }

    val effectiveModel = if (customModelMode) customModelInput.trim() else selectedModel
    val deprecationWarning = remember(effectiveModel) { LlmGateway.checkDeprecation(effectiveModel) }
    val tokenPct = (dailyTokensUsed.toFloat() / tuning.dailyTokenCap.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 840.dp)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        item {
            Column {
                Text(
                    "API Keys & RAG Tuning",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    "Hardware Keystore AES-256-GCM vault • Live per-key model discovery • Zero telemetry",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Active Backend Banner
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Indigo500.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "ACTIVE CHAT BACKEND",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Indigo400,
                            )
                            Text(
                                "${tuning.activeProvider.uppercase()} • ${tuning.activeModel}",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (providers.any { it.spec.providerId == tuning.activeProvider && it.isConfigured }) "LIVE" else "OFFLINE DIGEST",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (providers.any { it.spec.providerId == tuning.activeProvider && it.isConfigured }) Emerald500 else Amber500,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    (if (providers.any { it.spec.providerId == tuning.activeProvider && it.isConfigured }) Emerald500 else Amber500)
                                        .copy(alpha = 0.14f)
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Daily Tokens Used",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${String.format(Locale.US, "%,d", dailyTokensUsed)} / ${String.format(Locale.US, "%,d", tuning.dailyTokenCap)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                    LinearProgressIndicator(
                        progress = { tokenPct },
                        color = if (tokenPct > 0.85f) Amber500 else Indigo500,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp)),
                    )
                }
            }
        }

        // Provider Selector Grid (Local Ollama intentionally omitted on Android per platform_profile.yaml)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "1. Select Cloud / HTTPS Provider",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    providers.forEach { row ->
                        val isSelected = row.spec.providerId == selectedProviderId
                        val isActive = row.spec.providerId == tuning.activeProvider
                        Surface(
                            color = if (isSelected) Indigo500.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) Indigo500 else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectProviderTab(row.spec.providerId) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("provider_tab_${row.spec.providerId}"),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (row.isConfigured) Emerald500 else MaterialTheme.colorScheme.outline)
                                )
                                Text(
                                    text = row.spec.shortName + if (isActive) " ★" else "",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) Indigo400 else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                Text(
                    "Note: Local Ollama desktop daemon is disabled on Android mobile builds per platform security policy.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Provider Credential & Model Form
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Key, null, tint = Indigo400, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    spec.displayName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                            Text(
                                "${spec.badgeNote} • Dialect: ${spec.dialectFamily}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (spec.keyUrl.startsWith("https://")) {
                            IconButton(
                                onClick = { ExportAndShareUtils.openSafeUrl(context, spec.keyUrl) },
                                modifier = Modifier.testTag("open_provider_key_url_button"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = "Get API key",
                                    tint = Indigo400,
                                )
                            }
                        }
                    }

                    if (selectedRow != null && selectedRow.isConfigured) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Emerald500.copy(alpha = 0.12f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Stored Key: ${selectedRow.maskedKey} (${selectedRow.storageMode})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = Emerald500,
                            )
                            Text(
                                "Circuit: ${selectedRow.circuitState}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Key Type & Storage Mode
                    ExposedDropdownMenuBox(expanded = keyTypeOpen, onExpandedChange = { keyTypeOpen = it }) {
                        OutlinedTextField(
                            value = keyType,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Key Tier / Type") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = keyTypeOpen) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(expanded = keyTypeOpen, onDismissRequest = { keyTypeOpen = false }) {
                            spec.allowedKeyTypes.forEach { kt ->
                                DropdownMenuItem(
                                    text = { Text(kt) },
                                    onClick = { keyType = kt; keyTypeOpen = false },
                                )
                            }
                        }
                    }

                    ExposedDropdownMenuBox(expanded = storageOpen, onExpandedChange = { storageOpen = it }) {
                        val storageLabel = if (storageMode == "ram_only") {
                            "RAM Only (Wiped on App Close)"
                        } else {
                            "Hardware Keystore AES-256-GCM (No Cloud Backup)"
                        }
                        OutlinedTextField(
                            value = storageLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Vault Storage Mode") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = storageOpen) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(expanded = storageOpen, onDismissRequest = { storageOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Hardware Keystore AES-256-GCM (No Cloud Backup)") },
                                onClick = { storageMode = "encrypted_disk"; storageOpen = false },
                            )
                            DropdownMenuItem(
                                text = { Text("RAM Only (Wiped on App Close)") },
                                onClick = { storageMode = "ram_only"; storageOpen = false },
                            )
                        }
                    }

                    // API Key Input
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("${spec.shortName} API Key") },
                        placeholder = {
                            Text(
                                if (selectedRow?.isConfigured == true) "Enter new key to replace stored key"
                                else "Paste ${spec.expectedPrefixes.firstOrNull() ?: "your"}… key"
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showKey) "Hide API key" else "Show API key",
                                )
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_api_key_input"),
                    )

                    // Optional Base URL for Custom OpenAI-Compatible HTTPS
                    if (spec.providerId == "openai_compatible") {
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("HTTPS Base URL (e.g., https://api.example.com/v1)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("provider_base_url_input"),
                        )
                    }

                    // Exact Model Dropdown + Refresh Discovery
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Exact Model ID (${modelOptions.size} available • $modelSource)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Custom", style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.width(4.dp))
                            Switch(checked = customModelMode, onCheckedChange = {
                                customModelMode = it
                                if (it) customModelInput = selectedModel
                            })
                        }
                    }

                    if (customModelMode) {
                        OutlinedTextField(
                            value = customModelInput,
                            onValueChange = { customModelInput = it },
                            label = { Text("Custom Exact Model ID") },
                            placeholder = { Text("e.g., gemini-helium") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_model_input"),
                        )
                    } else {
                        ExposedDropdownMenuBox(expanded = modelOpen, onExpandedChange = { modelOpen = it }) {
                            val currentInfo = modelOptions.find { it.id == selectedModel }
                            OutlinedTextField(
                                value = buildString {
                                    append(selectedModel)
                                    if (currentInfo?.isRecommended == true) append(" (Recommended)")
                                    if (currentInfo?.isDeprecated == true) append(" (Deprecated)")
                                },
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Select Model") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelOpen) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .testTag("model_dropdown"),
                            )
                            ExposedDropdownMenu(expanded = modelOpen, onDismissRequest = { modelOpen = false }) {
                                modelOptions.forEach { info ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    info.id + when {
                                                        info.isDeprecated -> " ⚠"
                                                        info.isRecommended -> " ★"
                                                        else -> ""
                                                    },
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontWeight = if (info.isRecommended) FontWeight.Bold else FontWeight.Normal,
                                                        fontFamily = FontFamily.Monospace,
                                                    ),
                                                )
                                                if (info.note.isNotBlank() || info.contextWindow != null) {
                                                    Text(
                                                        listOfNotNull(
                                                            info.contextWindow?.let { "Ctx: ${it / 1000}k" },
                                                            info.note.takeIf { it.isNotBlank() },
                                                        ).joinToString(" • "),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (info.isDeprecated) Amber500 else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            selectedModel = info.id
                                            modelOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (deprecationWarning != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Amber500.copy(alpha = 0.14f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = Amber500, modifier = Modifier.size(18.dp))
                            Text(
                                "Deprecated model: ${deprecationWarning.second} Recommended: ${deprecationWarning.first}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Amber500,
                            )
                        }
                    }

                    // Action Buttons
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = {
                                val trimmedKey = apiKeyInput.trim()
                                if (trimmedKey.isNotEmpty()) {
                                    onSaveProviderKey(
                                        spec.providerId,
                                        trimmedKey,
                                        keyType,
                                        storageMode,
                                        baseUrl.ifBlank { null },
                                        effectiveModel,
                                    )
                                    apiKeyInput = ""
                                } else {
                                    onActivateProviderModel(spec.providerId, effectiveModel)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("save_key_button"),
                        ) {
                            Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (apiKeyInput.isNotBlank()) "Save & Verify Key" else "Activate Model")
                        }

                        OutlinedButton(
                            onClick = {
                                onRefreshModels(
                                    spec.providerId,
                                    apiKeyInput.trim().ifEmpty { null },
                                    baseUrl.trim().ifEmpty { null },
                                )
                            },
                            enabled = !discoveringModels,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("refresh_models_button"),
                        ) {
                            if (discoveringModels) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Discover Models")
                        }

                        if (selectedRow?.isConfigured == true) {
                            OutlinedButton(
                                onClick = { onActivateProviderModel(spec.providerId, effectiveModel) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("use_active_model_button"),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = Emerald500, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Set Active")
                            }

                            OutlinedButton(
                                onClick = { onWipeProviderKey(spec.providerId) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("wipe_key_button"),
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, null, tint = Rose500, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Wipe Key", color = Rose500)
                            }
                        }
                    }

                    if (providerFeedback != null) {
                        val (ok, msg) = providerFeedback
                        val tint = if (ok) Emerald500 else Amber500
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = tint,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(tint.copy(alpha = 0.12f))
                                .padding(10.dp),
                        )
                    }
                }
            }
        }

        // Generation & RAG Fine-Tuning Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Tune, null, tint = Indigo400, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "2. Generation & Hybrid RAG Fine-Tuning",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    SliderRow(
                        label = "Temperature",
                        valueText = String.format(Locale.US, "%.2f", temperature),
                        value = temperature.toFloat(),
                        range = 0f..1.2f,
                        onValueChange = { temperature = it.toDouble() },
                    )
                    SliderRow(
                        label = "Top-P Sampling",
                        valueText = String.format(Locale.US, "%.2f", topP),
                        value = topP.toFloat(),
                        range = 0.1f..1f,
                        onValueChange = { topP = it.toDouble() },
                    )
                    SliderRow(
                        label = "Max Output Tokens",
                        valueText = maxOutputTokens.toString(),
                        value = maxOutputTokens.toFloat(),
                        range = 1024f..8192f,
                        onValueChange = { maxOutputTokens = (it / 256).toInt() * 256 },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SliderRow(
                        label = "RAG Retrieval Top-K",
                        valueText = topK.toString(),
                        value = topK.toFloat(),
                        range = 8f..48f,
                        onValueChange = { topK = it.toInt() },
                    )
                    SliderRow(
                        label = "Rerank Context Top-N",
                        valueText = rerankTopN.toString(),
                        value = rerankTopN.toFloat(),
                        range = 4f..16f,
                        onValueChange = { rerankTopN = it.toInt() },
                    )
                    SliderRow(
                        label = "Hybrid Alpha (Dense vs BM25)",
                        valueText = String.format(Locale.US, "%.2f", hybridAlpha),
                        value = hybridAlpha.toFloat(),
                        range = 0.1f..0.9f,
                        onValueChange = { hybridAlpha = it.toDouble() },
                    )
                    SliderRow(
                        label = "Abstention Confidence Floor",
                        valueText = String.format(Locale.US, "%.2f", abstentionFloor),
                        value = abstentionFloor.toFloat(),
                        range = 0.05f..0.60f,
                        onValueChange = { abstentionFloor = it.toDouble() },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = eurToPkrText,
                            onValueChange = { eurToPkrText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("EUR → PKR Rate") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = dailyCapText,
                            onValueChange = { dailyCapText = it.filter(Char::isDigit) },
                            label = { Text("Daily Token Cap") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = sessionCapText,
                        onValueChange = { sessionCapText = it.filter(Char::isDigit) },
                        label = { Text("Per-Session Token Cap") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            onSaveTuning(
                                tuning.copy(
                                    temperature = (temperature * 100).toInt() / 100.0,
                                    topP = (topP * 100).toInt() / 100.0,
                                    maxOutputTokens = maxOutputTokens.coerceIn(1024, 8192),
                                    topK = topK.coerceIn(8, 48),
                                    rerankTopN = rerankTopN.coerceIn(4, 16),
                                    hybridAlpha = (hybridAlpha * 100).toInt() / 100.0,
                                    abstentionFloor = (abstentionFloor * 100).toInt() / 100.0,
                                    eurToLocalRate = eurToPkrText.toDoubleOrNull()?.coerceIn(100.0, 2000.0) ?: tuning.eurToLocalRate,
                                    dailyTokenCap = dailyCapText.toIntOrNull()?.coerceIn(10000, 5000000) ?: tuning.dailyTokenCap,
                                    sessionTokenCap = sessionCapText.toIntOrNull()?.coerceIn(5000, 1000000) ?: tuning.sessionTokenCap,
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_tuning_button"),
                    ) {
                        Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Tuning Parameters")
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
                color = Indigo400,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Indigo500, activeTrackColor = Indigo500),
        )
    }
}

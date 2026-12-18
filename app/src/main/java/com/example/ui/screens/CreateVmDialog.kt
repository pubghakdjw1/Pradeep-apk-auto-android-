package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.DeviceBrandCatalog
import com.example.model.IdentityCountry
import com.example.model.VirtualAndroidVersion
import com.example.model.VmPresetTemplate
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateVmDialog(
    onDismiss: () -> Unit,
    onCreate: (
        template: VmPresetTemplate,
        name: String,
        storageGb: Int,
        ramGb: Int,
        androidApi: Int,
        brand: String,
        model: String,
        modelCode: String,
        osSkin: String,
        soc: String,
        gpuVendor: String,
        gpuRenderer: String,
        country: IdentityCountry
    ) -> Unit
) {
    var selectedTemplate by remember { mutableStateOf(VmPresetTemplate.BALANCED_DAILY) }
    var customName by remember { mutableStateOf("Samsung Virtual OS") }
    var selectedBrand by remember { mutableStateOf("Samsung") }
    var selectedModel by remember { mutableStateOf("Galaxy S25 Ultra") }
    var selectedModelCode by remember { mutableStateOf("SM-S938B") }
    var selectedOsSkin by remember { mutableStateOf("One UI 7") }
    var selectedSoc by remember { mutableStateOf("Snapdragon 8 Elite") }
    var selectedGpuVendor by remember { mutableStateOf("Qualcomm") }
    var selectedGpuRenderer by remember { mutableStateOf("Adreno (TM) 830") }
    var storageGb by remember { mutableIntStateOf(selectedTemplate.storageGb) }
    var ramGb by remember { mutableIntStateOf(selectedTemplate.ramGb) }
    var androidApi by remember { mutableIntStateOf(selectedTemplate.androidApi) }
    var selectedCountry by remember { mutableStateOf(IdentityCountry.INDIA) }

    fun randomizeFields() {
        val brand = DeviceBrandCatalog.brands.random()
        val (modelName, modelCode) = brand.models.random()
        val ver = VirtualAndroidVersion.entries.random()
        selectedBrand = brand.brand
        selectedModel = modelName
        selectedModelCode = modelCode
        selectedOsSkin = brand.osSkin
        selectedSoc = brand.socChipset
        selectedGpuVendor = brand.gpuVendor
        selectedGpuRenderer = brand.gpuRenderer
        androidApi = ver.apiLevel
        storageGb = listOf(16, 32, 64, 128, 256).random()
        ramGb = listOf(2, 4, 6, 8, 12, 16).random()
        selectedCountry = IdentityCountry.entries.random()
        customName = "$modelName (${ver.label})"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Create Virtual OS", style = MaterialTheme.typography.headlineSmall)
                FilledTonalButton(
                    onClick = { randomizeFields() },
                    modifier = Modifier.testTag("dialog_randomize_vm_btn")
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Randomize specs", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Random", style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text("Space Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_vm_name_input")
                )

                Text("Select Brand Company", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DeviceBrandCatalog.brands.forEach { preset ->
                        FilterChip(
                            selected = selectedBrand == preset.brand,
                            onClick = {
                                selectedBrand = preset.brand
                                val firstModel = preset.models.first()
                                selectedModel = firstModel.first
                                selectedModelCode = firstModel.second
                                selectedOsSkin = preset.osSkin
                                selectedSoc = preset.socChipset
                                selectedGpuVendor = preset.gpuVendor
                                selectedGpuRenderer = preset.gpuRenderer
                                customName = "${preset.brand} Space"
                            },
                            label = { Text(preset.brand, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = selectedBrand,
                        onValueChange = { selectedBrand = it },
                        label = { Text("Brand") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = selectedModel,
                        onValueChange = { selectedModel = it; selectedModelCode = it },
                        label = { Text("Device Model") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                }

                val matchedBrand = DeviceBrandCatalog.brands.find { it.brand == selectedBrand }
                if (matchedBrand != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        matchedBrand.models.forEach { (display, code) ->
                            FilterChip(
                                selected = selectedModelCode == code,
                                onClick = {
                                    selectedModel = display
                                    selectedModelCode = code
                                },
                                label = { Text(display, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Text("Android Version (5 to 16)", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VirtualAndroidVersion.entries.forEach { ver ->
                        FilterChip(
                            selected = androidApi == ver.apiLevel,
                            onClick = { androidApi = ver.apiLevel },
                            label = { Text(ver.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Virtual Storage", style = MaterialTheme.typography.titleMedium)
                        Text("$storageGb GB", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = storageGb.toFloat(),
                        onValueChange = { storageGb = (it / 4f).roundToInt() * 4 },
                        valueRange = 4f..256f,
                        modifier = Modifier.testTag("create_vm_storage_slider")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Virtual RAM: $ramGb GB", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(1, 2, 4, 6, 8, 12, 16).forEach { ram ->
                            FilterChip(
                                selected = ramGb == ram,
                                onClick = { ramGb = ram },
                                label = { Text("${ram}GB", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Country, Timezone & VPN Region (${selectedCountry.code} · ${selectedCountry.defaultTimeZoneId})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IdentityCountry.entries.forEach { country ->
                            FilterChip(
                                selected = selectedCountry == country,
                                onClick = { selectedCountry = country },
                                label = { Text("${country.code} · ${country.displayName}", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("create_vm_country_${country.code.lowercase()}")
                            )
                        }
                    }
                }

                Text("Quick Base Profile", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VmPresetTemplate.entries.forEach { template ->
                        val selected = template == selectedTemplate
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedTemplate = template
                                    storageGb = template.storageGb
                                    ramGb = template.ramGb
                                    androidApi = template.androidApi
                                    selectedBrand = template.brand
                                    selectedModel = template.model
                                    selectedModelCode = template.modelCode
                                    selectedOsSkin = template.osSkin
                                    selectedSoc = template.socChipset
                                    selectedGpuVendor = template.gpuVendor
                                    selectedGpuRenderer = template.gpuRenderer
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(template.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    template.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        selectedTemplate,
                        customName.trim().ifEmpty { "$selectedBrand $selectedModel" },
                        storageGb.coerceAtLeast(4),
                        ramGb,
                        androidApi,
                        selectedBrand.trim().ifEmpty { "Custom" },
                        selectedModel.trim().ifEmpty { "Virtual Phone" },
                        selectedModelCode.trim().ifEmpty { selectedModel },
                        selectedOsSkin,
                        selectedSoc,
                        selectedGpuVendor,
                        selectedGpuRenderer,
                        selectedCountry
                    )
                },
                modifier = Modifier.testTag("confirm_create_vm_button")
            ) {
                Text("Create & Customize")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ElectricMeter
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.CalculationMethod
import com.example.util.DeviationCalculationResult
import com.example.util.DeviationCalculationState
import com.example.util.DeviationVerdict
import com.example.util.KwhComparisonInput
import com.example.util.KwhMeterDeviationCalculator
import com.example.util.MeterAccuracyClass
import com.example.util.MeterPhaseMode
import com.example.util.PulseDeviationInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KwhDeviationCalculatorScreen(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var methodName by rememberSaveable { mutableStateOf(CalculationMethod.PULSE_OR_DISK.name) }
    val selectedMethod = CalculationMethod.valueOf(methodName)

    var phaseModeName by rememberSaveable { mutableStateOf(MeterPhaseMode.SINGLE_PHASE.name) }
    val selectedPhaseMode = MeterPhaseMode.valueOf(phaseModeName)

    var accuracyClassName by rememberSaveable { mutableStateOf(MeterAccuracyClass.CLASS_1_0.name) }
    val selectedAccuracyClass = MeterAccuracyClass.valueOf(accuracyClassName)

    // 1-Phase inputs
    var voltage1Text by rememberSaveable { mutableStateOf("220") }
    var current1Text by rememberSaveable { mutableStateOf("") }

    // 3-Phase R-S-T inputs
    var voltageRText by rememberSaveable { mutableStateOf("220") }
    var currentRText by rememberSaveable { mutableStateOf("") }
    var voltageSText by rememberSaveable { mutableStateOf("220") }
    var currentSText by rememberSaveable { mutableStateOf("") }
    var voltageTText by rememberSaveable { mutableStateOf("220") }
    var currentTText by rememberSaveable { mutableStateOf("") }

    // 3-Phase balanced inputs
    var voltageLlText by rememberSaveable { mutableStateOf("380") }
    var currentBalText by rememberSaveable { mutableStateOf("") }

    // Shared pulse inputs
    var cosPhiText by rememberSaveable { mutableStateOf("0.85") }
    var constantText by rememberSaveable { mutableStateOf("1600") }
    var pulseCountText by rememberSaveable { mutableStateOf("10") }
    var elapsedSecText by rememberSaveable { mutableStateOf("") }

    // CT/PT options
    var useCtPtRatio by rememberSaveable { mutableStateOf(false) }
    var clampOnPrimarySide by rememberSaveable { mutableStateOf(true) }
    var ctPrimaryText by rememberSaveable { mutableStateOf("100") }
    var ctSecondaryText by rememberSaveable { mutableStateOf("5") }
    var ptPrimaryText by rememberSaveable { mutableStateOf("1") }
    var ptSecondaryText by rememberSaveable { mutableStateOf("1") }

    // kWh Comparison inputs
    var kwhMeterText by rememberSaveable { mutableStateOf("") }
    var kwhReferenceText by rememberSaveable { mutableStateOf("") }

    // Built-in field stopwatch + pulse counter state
    var isStopwatchRunning by rememberSaveable { mutableStateOf(false) }
    var stopwatchBaseElapsedMs by rememberSaveable { mutableLongStateOf(0L) }
    var stopwatchStartWallMs by rememberSaveable { mutableLongStateOf(0L) }
    var stopwatchDisplayMs by rememberSaveable { mutableLongStateOf(0L) }
    var stopwatchTapPulses by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(isStopwatchRunning, stopwatchStartWallMs, stopwatchBaseElapsedMs) {
        if (isStopwatchRunning) {
            while (true) {
                stopwatchDisplayMs = stopwatchBaseElapsedMs + (System.currentTimeMillis() - stopwatchStartWallMs).coerceAtLeast(0L)
                delay(40L)
            }
        }
    }

    fun applyStopwatchToForm(overridePulses: Boolean) {
        val seconds = stopwatchDisplayMs / 1000.0
        if (seconds > 0.0) {
            elapsedSecText = String.format(Locale.US, "%.2f", seconds)
        }
        if (overridePulses && stopwatchTapPulses > 0) {
            pulseCountText = stopwatchTapPulses.toString()
        }
    }

    fun resetAllInputs() {
        isStopwatchRunning = false
        stopwatchBaseElapsedMs = 0L
        stopwatchStartWallMs = 0L
        stopwatchDisplayMs = 0L
        stopwatchTapPulses = 0
        voltage1Text = "220"
        current1Text = ""
        voltageRText = "220"
        currentRText = ""
        voltageSText = "220"
        currentSText = ""
        voltageTText = "220"
        currentTText = ""
        voltageLlText = "380"
        currentBalText = ""
        cosPhiText = "0.85"
        constantText = "1600"
        pulseCountText = "10"
        elapsedSecText = ""
        useCtPtRatio = false
        clampOnPrimarySide = true
        ctPrimaryText = "100"
        ctSecondaryText = "5"
        ptPrimaryText = "1"
        ptSecondaryText = "1"
        kwhMeterText = ""
        kwhReferenceText = ""
        onShowMessage("Semua input kalkulator telah direset.")
    }

    val calculationState by remember {
        derivedStateOf {
            val activeMethod = CalculationMethod.valueOf(methodName)
            val activePhaseMode = MeterPhaseMode.valueOf(phaseModeName)
            val activeAccuracyClass = MeterAccuracyClass.valueOf(accuracyClassName)
            when (activeMethod) {
                CalculationMethod.PULSE_OR_DISK -> {
                    KwhMeterDeviationCalculator.evaluatePulseMethod(
                        PulseDeviationInput(
                            phaseMode = activePhaseMode,
                            voltage1 = KwhMeterDeviationCalculator.parseLocaleDouble(voltage1Text),
                            current1 = KwhMeterDeviationCalculator.parseLocaleDouble(current1Text),
                            voltageR = KwhMeterDeviationCalculator.parseLocaleDouble(voltageRText),
                            currentR = KwhMeterDeviationCalculator.parseLocaleDouble(currentRText),
                            voltageS = KwhMeterDeviationCalculator.parseLocaleDouble(voltageSText),
                            currentS = KwhMeterDeviationCalculator.parseLocaleDouble(currentSText),
                            voltageT = KwhMeterDeviationCalculator.parseLocaleDouble(voltageTText),
                            currentT = KwhMeterDeviationCalculator.parseLocaleDouble(currentTText),
                            voltageLineToLine = KwhMeterDeviationCalculator.parseLocaleDouble(voltageLlText),
                            currentBalanced = KwhMeterDeviationCalculator.parseLocaleDouble(currentBalText),
                            cosPhi = KwhMeterDeviationCalculator.parseLocaleDouble(cosPhiText),
                            meterConstant = KwhMeterDeviationCalculator.parseLocaleDouble(constantText),
                            pulseCount = KwhMeterDeviationCalculator.parseLocaleDouble(pulseCountText),
                            elapsedSeconds = KwhMeterDeviationCalculator.parseLocaleDouble(elapsedSecText),
                            useCtPtRatio = useCtPtRatio,
                            clampOnPrimarySide = clampOnPrimarySide,
                            ctPrimary = KwhMeterDeviationCalculator.parseLocaleDouble(ctPrimaryText),
                            ctSecondary = KwhMeterDeviationCalculator.parseLocaleDouble(ctSecondaryText),
                            ptPrimary = KwhMeterDeviationCalculator.parseLocaleDouble(ptPrimaryText),
                            ptSecondary = KwhMeterDeviationCalculator.parseLocaleDouble(ptSecondaryText),
                            accuracyClass = activeAccuracyClass
                        )
                    )
                }

                CalculationMethod.KWH_COMPARISON -> {
                    KwhMeterDeviationCalculator.evaluateKwhComparison(
                        KwhComparisonInput(
                            kwhMeter = KwhMeterDeviationCalculator.parseLocaleDouble(kwhMeterText),
                            kwhReference = KwhMeterDeviationCalculator.parseLocaleDouble(kwhReferenceText),
                            accuracyClass = activeAccuracyClass
                        )
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ElectricMeter,
                                    contentDescription = stringResource(R.string.kwh_calc_title),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.kwh_calc_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.kwh_calc_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = ::resetAllInputs,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("kwh_calc_reset_button")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset semua input", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            }

            // Method Switcher
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("kwh_method_segmented_row")
            ) {
                CalculationMethod.entries.forEachIndexed { index, method ->
                    SegmentedButton(
                        selected = selectedMethod == method,
                        onClick = { methodName = method.name },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = CalculationMethod.entries.size
                        ),
                        icon = {
                            Icon(
                                imageVector = if (method == CalculationMethod.PULSE_OR_DISK) {
                                    Icons.Rounded.Speed
                                } else {
                                    Icons.AutoMirrored.Rounded.CompareArrows
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("kwh_method_${method.name.lowercase(Locale.US)}")
                    ) {
                        Text(method.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Accuracy Class Card
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Batas Toleransi Kelas Meter",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MeterAccuracyClass.entries.forEach { accClass ->
                            FilterChip(
                                selected = selectedAccuracyClass == accClass,
                                onClick = { accuracyClassName = accClass.name },
                                label = { Text(accClass.label) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("kwh_class_${accClass.name.lowercase(Locale.US)}")
                            )
                        }
                    }
                }
            }

            if (selectedMethod == CalculationMethod.PULSE_OR_DISK) {
                // Stopwatch & Tap Counter Card
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isStopwatchRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.testTag("kwh_stopwatch_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = "Stopwatch Pengukuran",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Stopwatch & Hitung Pulsa Lapangan",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (stopwatchDisplayMs > 0L || stopwatchTapPulses > 0) {
                                TextButton(
                                    onClick = {
                                        isStopwatchRunning = false
                                        stopwatchBaseElapsedMs = 0L
                                        stopwatchStartWallMs = 0L
                                        stopwatchDisplayMs = 0L
                                        stopwatchTapPulses = 0
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Reset Timer")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Waktu Ukur (t)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.2f dtk", stopwatchDisplayMs / 1000.0),
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.testTag("kwh_stopwatch_display")
                                    )
                                }
                            }

                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.weight(0.75f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Hitungan (n)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$stopwatchTapPulses pulsa",
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("kwh_stopwatch_pulses")
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isStopwatchRunning) {
                                        val finalMs = stopwatchBaseElapsedMs + (System.currentTimeMillis() - stopwatchStartWallMs).coerceAtLeast(0L)
                                        stopwatchBaseElapsedMs = finalMs
                                        stopwatchDisplayMs = finalMs
                                        isStopwatchRunning = false
                                        applyStopwatchToForm(overridePulses = stopwatchTapPulses > 0)
                                    } else {
                                        stopwatchStartWallMs = System.currentTimeMillis()
                                        isStopwatchRunning = true
                                    }
                                },
                                colors = if (isStopwatchRunning) {
                                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                } else {
                                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("kwh_stopwatch_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (isStopwatchRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isStopwatchRunning) "Stop stopwatch" else "Mulai stopwatch",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isStopwatchRunning) "Stop & Pakai" else "Mulai")
                            }

                            FilledTonalButton(
                                onClick = {
                                    stopwatchTapPulses += 1
                                    pulseCountText = stopwatchTapPulses.toString()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("kwh_stopwatch_tap_pulse_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Tambah 1 kedipan atau putaran",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("+1 Kedipan")
                            }
                        }

                        Text(
                            text = "Tip: Tekan Mulai tepat saat kedipan/tanda ke-0, ketuk +1 Kedipan tiap kedipan, lalu tekan Stop & Pakai tepat pada kedipan ke-n.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Parameter Beban (V, I, cos phi) Card
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "1. Data Pengukuran Beban (Tang Ampere / Multimeter)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MeterPhaseMode.entries.forEach { phaseMode ->
                                FilterChip(
                                    selected = selectedPhaseMode == phaseMode,
                                    onClick = { phaseModeName = phaseMode.name },
                                    label = { Text(phaseMode.label) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("kwh_phase_${phaseMode.name.lowercase(Locale.US)}")
                                )
                            }
                        }

                        when (selectedPhaseMode) {
                            MeterPhaseMode.SINGLE_PHASE -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = voltage1Text,
                                        onValueChange = { voltage1Text = it },
                                        label = "Tegangan V (Volt)",
                                        placeholder = "220",
                                        testTag = "kwh_input_v1",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = current1Text,
                                        onValueChange = { current1Text = it },
                                        label = "Arus I (Ampere)",
                                        placeholder = "Contoh: 5.4",
                                        testTag = "kwh_input_i1",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            MeterPhaseMode.THREE_PHASE_PER_PHASE -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Input Tegangan Fasa-Netral & Arus R, S, T",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(
                                        onClick = {
                                            voltageRText = "220"
                                            voltageSText = "220"
                                            voltageTText = "220"
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Set V = 220V")
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = voltageRText,
                                        onValueChange = { voltageRText = it },
                                        label = "V_R (Volt)",
                                        placeholder = "220",
                                        testTag = "kwh_input_vr",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = currentRText,
                                        onValueChange = { currentRText = it },
                                        label = "I_R (Ampere)",
                                        placeholder = "0.0",
                                        testTag = "kwh_input_ir",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = voltageSText,
                                        onValueChange = { voltageSText = it },
                                        label = "V_S (Volt)",
                                        placeholder = "220",
                                        testTag = "kwh_input_vs",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = currentSText,
                                        onValueChange = { currentSText = it },
                                        label = "I_S (Ampere)",
                                        placeholder = "0.0",
                                        testTag = "kwh_input_is",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = voltageTText,
                                        onValueChange = { voltageTText = it },
                                        label = "V_T (Volt)",
                                        placeholder = "220",
                                        testTag = "kwh_input_vt",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = currentTText,
                                        onValueChange = { currentTText = it },
                                        label = "I_T (Ampere)",
                                        placeholder = "0.0",
                                        testTag = "kwh_input_it",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            MeterPhaseMode.THREE_PHASE_BALANCED -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = voltageLlText,
                                        onValueChange = { voltageLlText = it },
                                        label = "Tegangan L-L (Volt)",
                                        placeholder = "380",
                                        testTag = "kwh_input_vll",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = currentBalText,
                                        onValueChange = { currentBalText = it },
                                        label = "Arus Rata-rata (A)",
                                        placeholder = "Contoh: 12.5",
                                        testTag = "kwh_input_ibal",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DecimalInputField(
                                value = cosPhiText,
                                onValueChange = { cosPhiText = it },
                                label = "Faktor Daya (cos φ)",
                                placeholder = "0.85",
                                testTag = "kwh_input_cosphi",
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                listOf("1.0", "0.85", "0.80").forEach { preset ->
                                    FilterChip(
                                        selected = cosPhiText.trim() == preset,
                                        onClick = { cosPhiText = preset },
                                        label = { Text(preset) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    )
                                }
                            }
                        }
                    }
                }

                // Parameter Meter & Pulsa Card
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Calculate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "2. Parameter Nameplate & Pulsa kWh Meter",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        DecimalInputField(
                            value = constantText,
                            onValueChange = { constantText = it },
                            label = "Konstanta Meter C (imp/kWh atau put/kWh)",
                            placeholder = "1600",
                            testTag = "kwh_input_constant",
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            KwhMeterDeviationCalculator.COMMON_CONSTANTS.forEach { preset ->
                                val presetStr = preset.toString()
                                FilterChip(
                                    selected = constantText.trim() == presetStr,
                                    onClick = { constantText = presetStr },
                                    label = { Text(presetStr) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DecimalInputField(
                                value = pulseCountText,
                                onValueChange = { pulseCountText = it },
                                label = "Jumlah Kedipan / Putaran (n)",
                                placeholder = "10",
                                testTag = "kwh_input_pulses",
                                modifier = Modifier.weight(1f)
                            )
                            DecimalInputField(
                                value = elapsedSecText,
                                onValueChange = { elapsedSecText = it },
                                label = "Waktu t (detik)",
                                placeholder = "Contoh: 18.4",
                                testTag = "kwh_input_seconds",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pengukuran CT / PT (Tak Langsung)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Aktifkan untuk pelanggan daya besar dengan trafo arus/tegangan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = useCtPtRatio,
                                onCheckedChange = { useCtPtRatio = it },
                                modifier = Modifier.testTag("kwh_ct_switch")
                            )
                        }

                        AnimatedVisibility(visible = useCtPtRatio) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Tang ampere mengukur di sisi Primer CT",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = clampOnPrimarySide,
                                        onCheckedChange = { clampOnPrimarySide = it },
                                        modifier = Modifier.testTag("kwh_ct_primary_switch")
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = ctPrimaryText,
                                        onValueChange = { ctPrimaryText = it },
                                        label = "CT Primer (A)",
                                        placeholder = "100",
                                        testTag = "kwh_input_ct_p",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = ctSecondaryText,
                                        onValueChange = { ctSecondaryText = it },
                                        label = "CT Sekunder (A)",
                                        placeholder = "5",
                                        testTag = "kwh_input_ct_s",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DecimalInputField(
                                        value = ptPrimaryText,
                                        onValueChange = { ptPrimaryText = it },
                                        label = "PT Primer (V)",
                                        placeholder = "1",
                                        testTag = "kwh_input_pt_p",
                                        modifier = Modifier.weight(1f)
                                    )
                                    DecimalInputField(
                                        value = ptSecondaryText,
                                        onValueChange = { ptSecondaryText = it },
                                        label = "PT Sekunder (V)",
                                        placeholder = "1",
                                        testTag = "kwh_input_pt_s",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Mode 2: Pembanding kWh
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Data Perbandingan Energi (kWh Meter vs Alat Uji)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        DecimalInputField(
                            value = kwhMeterText,
                            onValueChange = { kwhMeterText = it },
                            label = "kWh Terbaca pada Meter Target",
                            placeholder = "Contoh: 1.85",
                            testTag = "kwh_input_meter_kwh",
                            modifier = Modifier.fillMaxWidth()
                        )
                        DecimalInputField(
                            value = kwhReferenceText,
                            onValueChange = { kwhReferenceText = it },
                            label = "kWh Alat Uji / Meter Pembanding Standar",
                            placeholder = "Contoh: 2.00",
                            testTag = "kwh_input_ref_kwh",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Rumus: Deviasi (%) = ((kWh Meter - kWh Standar) / kWh Standar) × 100%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    when (calculationState) {
                        is DeviationCalculationState.Incomplete -> {
                            onShowMessage(
                                if (selectedMethod == CalculationMethod.KWH_COMPARISON) {
                                    "Isi nilai kWh meter target dan kWh alat uji pembanding terlebih dahulu."
                                } else {
                                    "Lengkapi arus beban (I) dan waktu ukur (t) terlebih dahulu."
                                }
                            )
                        }
                        is DeviationCalculationState.Invalid -> {
                            val msg = (calculationState as DeviationCalculationState.Invalid).message
                            onShowMessage(msg)
                        }
                        is DeviationCalculationState.Success -> Unit
                    }
                    coroutineScope.launch {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("kwh_calculate_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Calculate,
                    contentDescription = "Hitung Deviasi Error kWh",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Hitung Deviasi Error kWh")
            }

            // Result Card directly below the inputs & Calculate button
            DeviationResultCard(
                state = calculationState,
                accuracyClass = selectedAccuracyClass,
                method = selectedMethod,
                onCopySummary = { summary ->
                    clipboardManager.setText(AnnotatedString(summary))
                    onShowMessage("Hasil deviasi error kWh disalin ke clipboard.")
                }
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DecimalInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.testTag(testTag)
    )
}

@Composable
private fun DeviationResultCard(
    state: DeviationCalculationState,
    accuracyClass: MeterAccuracyClass,
    method: CalculationMethod,
    onCopySummary: (String) -> Unit
) {
    when (state) {
        is DeviationCalculationState.Incomplete -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("kwh_result_incomplete_card")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Menunggu Data Pengukuran Lengkap",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val formulaHint = if (method == CalculationMethod.PULSE_OR_DISK) {
                            "Isi arus beban (I) & waktu (t) atau jalankan stopwatch untuk melihat % error real-time."
                        } else {
                            "Masukkan nilai kWh meter target & kWh alat uji pembanding untuk menghitung % deviasi."
                        }
                        Text(
                            text = formulaHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is DeviationCalculationState.Invalid -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("kwh_result_invalid_card")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        is DeviationCalculationState.Success -> {
            val result: DeviationCalculationResult = state.result
            val containerColor = when (result.verdict) {
                DeviationVerdict.NORMAL -> MaterialTheme.colorScheme.primaryContainer
                DeviationVerdict.METER_FASTER -> MaterialTheme.colorScheme.secondaryContainer
                DeviationVerdict.METER_SLOWER -> MaterialTheme.colorScheme.errorContainer
            }
            val contentColor = when (result.verdict) {
                DeviationVerdict.NORMAL -> MaterialTheme.colorScheme.onPrimaryContainer
                DeviationVerdict.METER_FASTER -> MaterialTheme.colorScheme.onSecondaryContainer
                DeviationVerdict.METER_SLOWER -> MaterialTheme.colorScheme.onErrorContainer
            }
            val accentColor = when (result.verdict) {
                DeviationVerdict.NORMAL -> MaterialTheme.colorScheme.primary
                DeviationVerdict.METER_FASTER -> MaterialTheme.colorScheme.secondary
                DeviationVerdict.METER_SLOWER -> MaterialTheme.colorScheme.error
            }
            val statusIcon = when (result.verdict) {
                DeviationVerdict.NORMAL -> Icons.Rounded.CheckCircle
                DeviationVerdict.METER_FASTER -> Icons.Rounded.WarningAmber
                DeviationVerdict.METER_SLOWER -> Icons.Rounded.ErrorOutline
            }

            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = containerColor),
                border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("kwh_result_success_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DEVIASI ERROR METER (${accuracyClass.shortLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = contentColor.copy(alpha = 0.8f)
                            )
                            Text(
                                text = KwhMeterDeviationCalculator.formatSignedPercent(result.deviationPercent),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = contentColor,
                                modifier = Modifier.testTag("kwh_result_percent_text")
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = statusIcon,
                                    contentDescription = result.verdict.title,
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when (result.verdict) {
                                        DeviationVerdict.NORMAL -> "TOLERANSI"
                                        DeviationVerdict.METER_FASTER -> "CEPAT (+)"
                                        DeviationVerdict.METER_SLOWER -> "LAMBAT (-)"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                            }
                        }
                    }

                    Text(
                        text = result.verdict.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    Text(
                        text = result.verdict.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.9f)
                    )

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (result.meterPowerKw != null && result.referencePowerKw != null) {
                                MetricCell(
                                    label = "Daya Meter (P_meter)",
                                    value = "${KwhMeterDeviationCalculator.formatDecimal(result.meterPowerKw)} kW",
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCell(
                                    label = "Daya Ukur (P_ukur)",
                                    value = "${KwhMeterDeviationCalculator.formatDecimal(result.referencePowerKw)} kW",
                                    modifier = Modifier.weight(1f)
                                )
                            } else if (result.kwhMeterValue != null && result.kwhReferenceValue != null) {
                                MetricCell(
                                    label = "kWh Meter Target",
                                    value = "${KwhMeterDeviationCalculator.formatDecimal(result.kwhMeterValue)} kWh",
                                    modifier = Modifier.weight(1f)
                                )
                                MetricCell(
                                    label = "kWh Standar Uji",
                                    value = "${KwhMeterDeviationCalculator.formatDecimal(result.kwhReferenceValue)} kWh",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            result.correctionFactor?.let { factor ->
                                MetricCell(
                                    label = "Faktor Koreksi",
                                    value = "${KwhMeterDeviationCalculator.formatDecimal(factor, 4)}x",
                                    modifier = Modifier.weight(0.9f)
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onCopySummary(KwhMeterDeviationCalculator.formatReportSummary(result))
                        },
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("kwh_copy_result_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Salin ringkasan hasil",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Salin Hasil ke Catatan Pemeriksaan / Chat")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

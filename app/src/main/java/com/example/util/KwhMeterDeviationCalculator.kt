package com.example.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

enum class CalculationMethod(val label: String, val subtitle: String) {
    PULSE_OR_DISK(
        label = "Pulsa / Piringan",
        subtitle = "Hitung deviasi dari kedipan LED / putaran piringan vs V, I, cos φ"
    ),
    KWH_COMPARISON(
        label = "Pembanding kWh",
        subtitle = "Bandingkan kWh meter target dengan kWh alat uji / standar"
    )
}

enum class MeterPhaseMode(val label: String) {
    SINGLE_PHASE("1 Fasa"),
    THREE_PHASE_PER_PHASE("3 Fasa (R-S-T)"),
    THREE_PHASE_BALANCED("3 Fasa Seimbang")
}

enum class MeterAccuracyClass(val tolerancePercent: Double, val label: String, val shortLabel: String) {
    CLASS_0_5(0.5, "Kelas 0.5 (±0.5%)", "0.5%"),
    CLASS_1_0(1.0, "Kelas 1.0 (±1.0%)", "1.0%"),
    CLASS_2_0(2.0, "Kelas 2.0 (±2.0%)", "2.0%")
}

enum class DeviationVerdict(val title: String, val description: String) {
    NORMAL(
        title = "Normal (Dalam Toleransi)",
        description = "Error kWh meter masih berada dalam batas toleransi kelas meter."
    ),
    METER_FASTER(
        title = "Deviasi Positif — Meter Lebih Cepat (+)",
        description = "Meter mencatat energi lebih besar daripada beban ukur. Merugikan pelanggan."
    ),
    METER_SLOWER(
        title = "Deviasi Negatif — Meter Lebih Lambat (-)",
        description = "Meter mencatat energi lebih kecil daripada beban ukur (kurang ukur). Indikasi kelainan / P2TL."
    )
}

data class PulseDeviationInput(
    val phaseMode: MeterPhaseMode = MeterPhaseMode.SINGLE_PHASE,
    val voltage1: Double? = null,
    val current1: Double? = null,
    val voltageR: Double? = null,
    val currentR: Double? = null,
    val voltageS: Double? = null,
    val currentS: Double? = null,
    val voltageT: Double? = null,
    val currentT: Double? = null,
    val voltageLineToLine: Double? = null,
    val currentBalanced: Double? = null,
    val cosPhi: Double? = 0.85,
    val meterConstant: Double? = 1600.0,
    val pulseCount: Double? = 10.0,
    val elapsedSeconds: Double? = null,
    val useCtPtRatio: Boolean = false,
    val clampOnPrimarySide: Boolean = true,
    val ctPrimary: Double? = 100.0,
    val ctSecondary: Double? = 5.0,
    val ptPrimary: Double? = 1.0,
    val ptSecondary: Double? = 1.0,
    val accuracyClass: MeterAccuracyClass = MeterAccuracyClass.CLASS_1_0
)

data class KwhComparisonInput(
    val kwhMeter: Double? = null,
    val kwhReference: Double? = null,
    val accuracyClass: MeterAccuracyClass = MeterAccuracyClass.CLASS_1_0
)

data class DeviationCalculationResult(
    val method: CalculationMethod,
    val phaseMode: MeterPhaseMode?,
    val meterPowerKw: Double?,
    val referencePowerKw: Double?,
    val kwhMeterValue: Double?,
    val kwhReferenceValue: Double?,
    val ctPtMultiplier: Double,
    val deviationPercent: Double,
    val accuracyClass: MeterAccuracyClass,
    val verdict: DeviationVerdict,
    val correctionFactor: Double?
)

sealed interface DeviationCalculationState {
    data object Incomplete : DeviationCalculationState
    data class Invalid(val message: String) : DeviationCalculationState
    data class Success(val result: DeviationCalculationResult) : DeviationCalculationState
}

object KwhMeterDeviationCalculator {

    val COMMON_CONSTANTS = listOf(400, 800, 1000, 1600, 3200, 6400)

    fun parseLocaleDouble(raw: String): Double? {
        val cleaned = raw.trim().replace(" ", "")
        if (cleaned.isEmpty()) return null
        val normalized = if (cleaned.contains(',') && !cleaned.contains('.')) {
            cleaned.replace(',', '.')
        } else if (cleaned.contains(',') && cleaned.contains('.')) {
            // Treat comma as decimal separator if last separator is comma, else strip commas
            if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                cleaned.replace(".", "").replace(',', '.')
            } else {
                cleaned.replace(",", "")
            }
        } else {
            cleaned
        }
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun evaluatePulseMethod(input: PulseDeviationInput): DeviationCalculationState {
        val cosPhi = input.cosPhi ?: return DeviationCalculationState.Incomplete
        val meterConstant = input.meterConstant ?: return DeviationCalculationState.Incomplete
        val pulses = input.pulseCount ?: return DeviationCalculationState.Incomplete
        val seconds = input.elapsedSeconds ?: return DeviationCalculationState.Incomplete

        if (cosPhi <= 0.0 || cosPhi > 1.0) {
            return DeviationCalculationState.Invalid("Nilai cos φ harus di antara 0,01 hingga 1,00.")
        }
        if (meterConstant <= 0.0) {
            return DeviationCalculationState.Invalid("Konstanta meter (C) harus lebih besar dari 0.")
        }
        if (pulses <= 0.0) {
            return DeviationCalculationState.Invalid("Jumlah kedipan / putaran (n) harus lebih besar dari 0.")
        }
        if (seconds <= 0.0) {
            return DeviationCalculationState.Invalid("Waktu ukur (t) harus lebih besar dari 0 detik.")
        }

        val referencePowerKw: Double = when (input.phaseMode) {
            MeterPhaseMode.SINGLE_PHASE -> {
                val v = input.voltage1 ?: return DeviationCalculationState.Incomplete
                val i = input.current1 ?: return DeviationCalculationState.Incomplete
                if (v <= 0.0) return DeviationCalculationState.Invalid("Tegangan (V) harus lebih dari 0 Volt.")
                if (i <= 0.0) return DeviationCalculationState.Invalid("Arus beban (I) harus lebih dari 0 Ampere.")
                (v * i * cosPhi) / 1000.0
            }

            MeterPhaseMode.THREE_PHASE_PER_PHASE -> {
                val vr = input.voltageR ?: return DeviationCalculationState.Incomplete
                val ir = input.currentR ?: return DeviationCalculationState.Incomplete
                val vs = input.voltageS ?: return DeviationCalculationState.Incomplete
                val `is` = input.currentS ?: return DeviationCalculationState.Incomplete
                val vt = input.voltageT ?: return DeviationCalculationState.Incomplete
                val it = input.currentT ?: return DeviationCalculationState.Incomplete
                if (vr <= 0.0 || vs <= 0.0 || vt <= 0.0) {
                    return DeviationCalculationState.Invalid("Tegangan Fasa R, S, dan T harus lebih dari 0 Volt.")
                }
                if (ir < 0.0 || `is` < 0.0 || it < 0.0) {
                    return DeviationCalculationState.Invalid("Arus fasa tidak boleh bernilai negatif.")
                }
                val totalKw = ((vr * ir) + (vs * `is`) + (vt * it)) * cosPhi / 1000.0
                if (totalKw <= 0.0) {
                    return DeviationCalculationState.Invalid("Minimal satu fasa harus memiliki arus beban > 0 Ampere.")
                }
                totalKw
            }

            MeterPhaseMode.THREE_PHASE_BALANCED -> {
                val vll = input.voltageLineToLine ?: return DeviationCalculationState.Incomplete
                val iAvg = input.currentBalanced ?: return DeviationCalculationState.Incomplete
                if (vll <= 0.0) return DeviationCalculationState.Invalid("Tegangan L-L harus lebih dari 0 Volt.")
                if (iAvg <= 0.0) return DeviationCalculationState.Invalid("Arus beban rata-rata harus lebih dari 0 Ampere.")
                (sqrt(3.0) * vll * iAvg * cosPhi) / 1000.0
            }
        }

        val ctPtMultiplier = if (input.useCtPtRatio && input.clampOnPrimarySide) {
            val ctP = input.ctPrimary ?: return DeviationCalculationState.Incomplete
            val ctS = input.ctSecondary ?: return DeviationCalculationState.Incomplete
            val ptP = input.ptPrimary ?: 1.0
            val ptS = input.ptSecondary ?: 1.0
            if (ctP <= 0.0 || ctS <= 0.0 || ptP <= 0.0 || ptS <= 0.0) {
                return DeviationCalculationState.Invalid("Rasio CT dan PT harus lebih dari 0.")
            }
            (ctP / ctS) * (ptP / ptS)
        } else {
            1.0
        }

        val baseMeterPowerKw = (3600.0 * pulses) / (meterConstant * seconds)
        val meterPowerKw = baseMeterPowerKw * ctPtMultiplier
        val deviationPercent = ((meterPowerKw - referencePowerKw) / referencePowerKw) * 100.0
        val verdict = classifyDeviation(deviationPercent, input.accuracyClass)
        val correctionFactor = if (100.0 + deviationPercent > 1e-6) {
            100.0 / (100.0 + deviationPercent)
        } else {
            null
        }

        return DeviationCalculationState.Success(
            DeviationCalculationResult(
                method = CalculationMethod.PULSE_OR_DISK,
                phaseMode = input.phaseMode,
                meterPowerKw = meterPowerKw,
                referencePowerKw = referencePowerKw,
                kwhMeterValue = null,
                kwhReferenceValue = null,
                ctPtMultiplier = ctPtMultiplier,
                deviationPercent = deviationPercent,
                accuracyClass = input.accuracyClass,
                verdict = verdict,
                correctionFactor = correctionFactor
            )
        )
    }

    fun evaluateKwhComparison(input: KwhComparisonInput): DeviationCalculationState {
        val kwhMeter = input.kwhMeter ?: return DeviationCalculationState.Incomplete
        val kwhRef = input.kwhReference ?: return DeviationCalculationState.Incomplete

        if (kwhMeter < 0.0) {
            return DeviationCalculationState.Invalid("Nilai kWh meter target tidak boleh negatif.")
        }
        if (kwhRef <= 0.0) {
            return DeviationCalculationState.Invalid("Nilai kWh alat uji pembanding harus lebih dari 0.")
        }

        val deviationPercent = ((kwhMeter - kwhRef) / kwhRef) * 100.0
        val verdict = classifyDeviation(deviationPercent, input.accuracyClass)
        val correctionFactor = if (100.0 + deviationPercent > 1e-6) {
            100.0 / (100.0 + deviationPercent)
        } else {
            null
        }

        return DeviationCalculationState.Success(
            DeviationCalculationResult(
                method = CalculationMethod.KWH_COMPARISON,
                phaseMode = null,
                meterPowerKw = null,
                referencePowerKw = null,
                kwhMeterValue = kwhMeter,
                kwhReferenceValue = kwhRef,
                ctPtMultiplier = 1.0,
                deviationPercent = deviationPercent,
                accuracyClass = input.accuracyClass,
                verdict = verdict,
                correctionFactor = correctionFactor
            )
        )
    }

    fun classifyDeviation(deviationPercent: Double, accuracyClass: MeterAccuracyClass): DeviationVerdict {
        val absError = abs(deviationPercent)
        return when {
            absError <= accuracyClass.tolerancePercent -> DeviationVerdict.NORMAL
            deviationPercent > 0.0 -> DeviationVerdict.METER_FASTER
            else -> DeviationVerdict.METER_SLOWER
        }
    }

    fun formatSignedPercent(value: Double): String {
        val sign = if (value > 0.0001) "+" else ""
        return String.format(Locale.US, "%s%.2f%%", sign, value)
    }

    fun formatDecimal(value: Double, decimals: Int = 3): String {
        return String.format(Locale.US, "%.${decimals}f", value)
    }

    fun formatReportSummary(result: DeviationCalculationResult): String {
        val errText = formatSignedPercent(result.deviationPercent)
        return buildString {
            appendLine("Hasil Uji Deviasi Error kWh Meter")
            appendLine("Metode: ${result.method.label}${result.phaseMode?.let { " (${it.label})" }.orEmpty()}")
            if (result.meterPowerKw != null && result.referencePowerKw != null) {
                appendLine("Daya Meter (P_meter): ${formatDecimal(result.meterPowerKw)} kW")
                appendLine("Daya Ukur (P_ukur): ${formatDecimal(result.referencePowerKw)} kW")
                if (result.ctPtMultiplier != 1.0) {
                    appendLine("Faktor Kali CT/PT: ${formatDecimal(result.ctPtMultiplier, 2)}x")
                }
            } else if (result.kwhMeterValue != null && result.kwhReferenceValue != null) {
                appendLine("kWh Meter Target: ${formatDecimal(result.kwhMeterValue)} kWh")
                appendLine("kWh Alat Uji Standar: ${formatDecimal(result.kwhReferenceValue)} kWh")
            }
            appendLine("Deviasi Error: $errText (${result.accuracyClass.label})")
            append("Kesimpulan: ${result.verdict.title}")
            result.correctionFactor?.let { factor ->
                append("\nFaktor Koreksi Energi: ${formatDecimal(factor, 4)}")
            }
        }
    }
}

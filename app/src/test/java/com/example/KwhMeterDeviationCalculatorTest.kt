package com.example

import com.example.util.CalculationMethod
import com.example.util.DeviationCalculationState
import com.example.util.DeviationVerdict
import com.example.util.KwhComparisonInput
import com.example.util.KwhMeterDeviationCalculator
import com.example.util.MeterAccuracyClass
import com.example.util.MeterPhaseMode
import com.example.util.PulseDeviationInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class KwhMeterDeviationCalculatorTest {

    @Test
    fun parseLocaleDouble_supportsCommaAndDotDecimals() {
        assertEquals(18.45, KwhMeterDeviationCalculator.parseLocaleDouble("18,45")!!, 1e-6)
        assertEquals(18.45, KwhMeterDeviationCalculator.parseLocaleDouble(" 18.45 ")!!, 1e-6)
        assertEquals(1234.5, KwhMeterDeviationCalculator.parseLocaleDouble("1.234,5")!!, 1e-6)
        assertEquals(null, KwhMeterDeviationCalculator.parseLocaleDouble("   "))
        assertEquals(null, KwhMeterDeviationCalculator.parseLocaleDouble("abc"))
    }

    @Test
    fun singlePhasePulse_zeroError_withinTolerance() {
        // P_ukur = 220 * 10 * 1.0 / 1000 = 2.2 kW
        // P_meter = 3600 * 10 / (1600 * t) == 2.2 => t = 36000 / 3520 = 10.2272727 s
        val exactTime = 36000.0 / (1600.0 * 2.2)
        val state = KwhMeterDeviationCalculator.evaluatePulseMethod(
            PulseDeviationInput(
                phaseMode = MeterPhaseMode.SINGLE_PHASE,
                voltage1 = 220.0,
                current1 = 10.0,
                cosPhi = 1.0,
                meterConstant = 1600.0,
                pulseCount = 10.0,
                elapsedSeconds = exactTime,
                accuracyClass = MeterAccuracyClass.CLASS_1_0
            )
        )
        assertTrue(state is DeviationCalculationState.Success)
        val result = (state as DeviationCalculationState.Success).result
        assertEquals(2.2, result.referencePowerKw!!, 1e-4)
        assertEquals(2.2, result.meterPowerKw!!, 1e-4)
        assertEquals(0.0, result.deviationPercent, 1e-3)
        assertEquals(DeviationVerdict.NORMAL, result.verdict)
        assertEquals(1.0, result.correctionFactor!!, 1e-4)
    }

    @Test
    fun singlePhasePulse_slowerMeter_flagsNegativeDeviation() {
        // P_ukur = 220 * 10 * 0.85 / 1000 = 1.87 kW
        // P_meter = 3600 * 10 / (1600 * 20) = 1.125 kW
        // Error = (1.125 - 1.87) / 1.87 * 100 = -39.8396%
        val state = KwhMeterDeviationCalculator.evaluatePulseMethod(
            PulseDeviationInput(
                phaseMode = MeterPhaseMode.SINGLE_PHASE,
                voltage1 = 220.0,
                current1 = 10.0,
                cosPhi = 0.85,
                meterConstant = 1600.0,
                pulseCount = 10.0,
                elapsedSeconds = 20.0,
                accuracyClass = MeterAccuracyClass.CLASS_1_0
            )
        )
        assertTrue(state is DeviationCalculationState.Success)
        val result = (state as DeviationCalculationState.Success).result
        assertEquals(1.125, result.meterPowerKw!!, 1e-4)
        assertEquals(1.87, result.referencePowerKw!!, 1e-4)
        assertEquals(-39.83957, result.deviationPercent, 1e-2)
        assertEquals(DeviationVerdict.METER_SLOWER, result.verdict)
    }

    @Test
    fun threePhasePerPhaseAndCtPrimaryClamp_computesAccurately() {
        // Unbalanced 3-phase primary load: (220*20 + 220*20 + 220*20) * 1.0 / 1000 = 13.2 kW
        // With CT 100/5 (20x), secondary power = 13.2 / 20 = 0.66 kW
        // If meter LED gives base power 0.70 kW -> primary meter power = 14.0 kW
        // Error = (14.0 - 13.2) / 13.2 * 100 = +6.0606% (METER_FASTER)
        val tForZeroSevenKw = 3600.0 * 10.0 / (1600.0 * 0.70)
        val state = KwhMeterDeviationCalculator.evaluatePulseMethod(
            PulseDeviationInput(
                phaseMode = MeterPhaseMode.THREE_PHASE_PER_PHASE,
                voltageR = 220.0,
                currentR = 20.0,
                voltageS = 220.0,
                currentS = 20.0,
                voltageT = 220.0,
                currentT = 20.0,
                cosPhi = 1.0,
                meterConstant = 1600.0,
                pulseCount = 10.0,
                elapsedSeconds = tForZeroSevenKw,
                useCtPtRatio = true,
                clampOnPrimarySide = true,
                ctPrimary = 100.0,
                ctSecondary = 5.0,
                ptPrimary = 1.0,
                ptSecondary = 1.0,
                accuracyClass = MeterAccuracyClass.CLASS_0_5
            )
        )
        assertTrue(state is DeviationCalculationState.Success)
        val result = (state as DeviationCalculationState.Success).result
        assertEquals(20.0, result.ctPtMultiplier, 1e-4)
        assertEquals(13.2, result.referencePowerKw!!, 1e-4)
        assertEquals(14.0, result.meterPowerKw!!, 1e-3)
        assertEquals(6.0606, result.deviationPercent, 1e-2)
        assertEquals(DeviationVerdict.METER_FASTER, result.verdict)
    }

    @Test
    fun threePhaseBalanced_computesSqrt3Formula() {
        val expectedKw = (sqrt(3.0) * 380.0 * 10.0 * 0.85) / 1000.0
        val state = KwhMeterDeviationCalculator.evaluatePulseMethod(
            PulseDeviationInput(
                phaseMode = MeterPhaseMode.THREE_PHASE_BALANCED,
                voltageLineToLine = 380.0,
                currentBalanced = 10.0,
                cosPhi = 0.85,
                meterConstant = 1000.0,
                pulseCount = 10.0,
                elapsedSeconds = 6.45,
                accuracyClass = MeterAccuracyClass.CLASS_2_0
            )
        )
        assertTrue(state is DeviationCalculationState.Success)
        val result = (state as DeviationCalculationState.Success).result
        assertEquals(expectedKw, result.referencePowerKw!!, 1e-4)
    }

    @Test
    fun kwhComparison_computesDeviationAndReportSummary() {
        val state = KwhMeterDeviationCalculator.evaluateKwhComparison(
            KwhComparisonInput(
                kwhMeter = 1.96,
                kwhReference = 2.00,
                accuracyClass = MeterAccuracyClass.CLASS_1_0
            )
        )
        assertTrue(state is DeviationCalculationState.Success)
        val result = (state as DeviationCalculationState.Success).result
        assertEquals(CalculationMethod.KWH_COMPARISON, result.method)
        assertEquals(-2.0, result.deviationPercent, 1e-4)
        assertEquals(DeviationVerdict.METER_SLOWER, result.verdict)
        val summary = KwhMeterDeviationCalculator.formatReportSummary(result)
        assertTrue(summary.contains("-2.00%"))
        assertNotNull(result.correctionFactor)
    }

    @Test
    fun invalidInputs_returnValidationErrorState() {
        val zeroRef = KwhMeterDeviationCalculator.evaluateKwhComparison(
            KwhComparisonInput(kwhMeter = 1.0, kwhReference = 0.0)
        )
        assertTrue(zeroRef is DeviationCalculationState.Invalid)

        val badCosPhi = KwhMeterDeviationCalculator.evaluatePulseMethod(
            PulseDeviationInput(
                voltage1 = 220.0,
                current1 = 5.0,
                cosPhi = 1.25,
                meterConstant = 1600.0,
                pulseCount = 10.0,
                elapsedSeconds = 12.0
            )
        )
        assertTrue(badCosPhi is DeviationCalculationState.Invalid)
    }
}

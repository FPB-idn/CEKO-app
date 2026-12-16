export const METER_ACCURACY_CLASSES = {
  "0.5": { tolerance: 0.5, label: "Kelas 0.5 (±0.5%)" },
  "1.0": { tolerance: 1.0, label: "Kelas 1.0 (±1.0%)" },
  "2.0": { tolerance: 2.0, label: "Kelas 2.0 (±2.0%)" }
};

export function parseLocaleNumber(raw) {
  if (raw === null || raw === undefined) return null;
  const cleaned = String(raw).trim().replace(/\s+/g, "");
  if (!cleaned) return null;
  let normalized = cleaned;
  if (cleaned.includes(",") && !cleaned.includes(".")) {
    normalized = cleaned.replace(",", ".");
  } else if (cleaned.includes(",") && cleaned.includes(".")) {
    normalized =
      cleaned.lastIndexOf(",") > cleaned.lastIndexOf(".")
        ? cleaned.replace(/\./g, "").replace(",", ".")
        : cleaned.replace(/,/g, "");
  }
  const num = Number(normalized);
  return Number.isFinite(num) ? num : null;
}

export function classifyDeviation(deviationPercent, tolerance = 1.0) {
  const absErr = Math.abs(deviationPercent);
  if (absErr <= tolerance) {
    return {
      code: "NORMAL",
      badge: "DALAM TOLERANSI",
      pillClass: "pill-success",
      title: `Normal (Dalam Batas Toleransi ±${tolerance.toFixed(1)}%)`
    };
  }
  if (deviationPercent > 0) {
    return {
      code: "METER_FASTER",
      badge: "CEPAT (+)",
      pillClass: "pill-warn",
      title: "Deviasi Positif — Meter Lebih Cepat (+)"
    };
  }
  return {
    code: "METER_SLOWER",
    badge: "LAMBAT (-)",
    pillClass: "pill-danger",
    title: "Deviasi Negatif — Meter Lebih Lambat / Kurang Ukur (-)"
  };
}

export function calculatePulseDeviation({
  phaseMode = "1P",
  v1,
  i1,
  vr,
  ir,
  vs,
  is: iS,
  vt,
  it,
  vll,
  iBal,
  cosPhi = 0.85,
  meterConstant,
  pulses,
  seconds,
  useCtPt = false,
  clampOnPrimary = true,
  ctPrimary = 100,
  ctSecondary = 5,
  ptPrimary = 1,
  ptSecondary = 1,
  tolerance = 1.0
}) {
  if (!(cosPhi > 0 && cosPhi <= 1.0)) {
    return { status: "invalid", message: "Nilai cos φ harus antara 0,01 hingga 1,00." };
  }
  if (!(meterConstant > 0)) {
    return { status: "invalid", message: "Konstanta meter (C) harus lebih dari 0." };
  }
  if (!(pulses > 0)) {
    return { status: "invalid", message: "Jumlah kedipan / putaran (n) harus lebih dari 0." };
  }
  if (!(seconds > 0)) {
    return { status: "invalid", message: "Waktu ukur (t) harus lebih dari 0 detik." };
  }

  let referencePowerKw = 0;
  if (phaseMode === "1P") {
    if (!(v1 > 0) || !(i1 > 0)) {
      return { status: "invalid", message: "Tegangan (V) dan Arus (I) harus lebih dari 0." };
    }
    referencePowerKw = (v1 * i1 * cosPhi) / 1000.0;
  } else if (phaseMode === "3P_RST") {
    if (!(vr > 0 && vs > 0 && vt > 0)) {
      return { status: "invalid", message: "Tegangan Fasa R, S, dan T harus lebih dari 0 Volt." };
    }
    if (ir < 0 || iS < 0 || it < 0) {
      return { status: "invalid", message: "Arus fasa tidak boleh bernilai negatif." };
    }
    referencePowerKw = (vr * ir + vs * iS + vt * it) * cosPhi / 1000.0;
    if (!(referencePowerKw > 0)) {
      return { status: "invalid", message: "Minimal satu fasa harus memiliki arus > 0 Ampere." };
    }
  } else if (phaseMode === "3P_BAL") {
    if (!(vll > 0) || !(iBal > 0)) {
      return { status: "invalid", message: "Tegangan L-L dan Arus rata-rata harus lebih dari 0." };
    }
    referencePowerKw = (Math.sqrt(3) * vll * iBal * cosPhi) / 1000.0;
  } else {
    return { status: "invalid", message: "Mode fasa tidak dikenal." };
  }

  let ctPtMultiplier = 1.0;
  if (useCtPt && clampOnPrimary) {
    if (!(ctPrimary > 0 && ctSecondary > 0 && ptPrimary > 0 && ptSecondary > 0)) {
      return { status: "invalid", message: "Rasio CT dan PT harus lebih dari 0." };
    }
    ctPtMultiplier = (ctPrimary / ctSecondary) * (ptPrimary / ptSecondary);
  }

  const baseMeterPowerKw = (3600.0 * pulses) / (meterConstant * seconds);
  const meterPowerKw = baseMeterPowerKw * ctPtMultiplier;
  const deviationPercent = ((meterPowerKw - referencePowerKw) / referencePowerKw) * 100.0;
  const verdict = classifyDeviation(deviationPercent, tolerance);
  const correctionFactor = 100.0 + deviationPercent > 1e-6 ? 100.0 / (100.0 + deviationPercent) : null;

  return {
    status: "ok",
    method: "PULSE",
    meterPowerKw,
    referencePowerKw,
    ctPtMultiplier,
    deviationPercent,
    tolerance,
    verdict,
    correctionFactor
  };
}

export function calculateKwhComparison({ kwhMeter, kwhReference, tolerance = 1.0 }) {
  if (!(kwhMeter >= 0)) {
    return { status: "invalid", message: "Nilai kWh meter target tidak boleh negatif." };
  }
  if (!(kwhReference > 0)) {
    return { status: "invalid", message: "Nilai kWh alat uji standar harus lebih dari 0." };
  }
  const deviationPercent = ((kwhMeter - kwhReference) / kwhReference) * 100.0;
  const verdict = classifyDeviation(deviationPercent, tolerance);
  const correctionFactor = 100.0 + deviationPercent > 1e-6 ? 100.0 / (100.0 + deviationPercent) : null;
  return {
    status: "ok",
    method: "COMPARE",
    kwhMeter,
    kwhReference,
    deviationPercent,
    tolerance,
    verdict,
    correctionFactor
  };
}

export function formatDeviationSummary(res) {
  if (!res || res.status !== "ok") return "";
  const sign = res.deviationPercent > 0.0001 ? "+" : "";
  const errStr = `${sign}${res.deviationPercent.toFixed(2)}%`;
  const lines = ["Hasil Uji Deviasi Error kWh Meter"];
  if (res.method === "PULSE") {
    lines.push(`Metode: Pulsa / Piringan`);
    lines.push(`Daya Meter (P_meter): ${res.meterPowerKw.toFixed(3)} kW`);
    lines.push(`Daya Ukur (P_ukur): ${res.referencePowerKw.toFixed(3)} kW`);
    if (res.ctPtMultiplier !== 1) {
      lines.push(`Faktor Kali CT/PT: ${res.ctPtMultiplier.toFixed(2)}x`);
    }
  } else {
    lines.push(`Metode: Pembanding kWh`);
    lines.push(`kWh Meter Target: ${res.kwhMeter.toFixed(3)} kWh`);
    lines.push(`kWh Alat Uji Standar: ${res.kwhReference.toFixed(3)} kWh`);
  }
  lines.push(`Deviasi Error: ${errStr} (Toleransi ±${res.tolerance.toFixed(1)}%)`);
  lines.push(`Kesimpulan: ${res.verdict.title}`);
  if (res.correctionFactor !== null) {
    lines.push(`Faktor Koreksi Energi: ${res.correctionFactor.toFixed(4)}x`);
  }
  return lines.join("\n");
}

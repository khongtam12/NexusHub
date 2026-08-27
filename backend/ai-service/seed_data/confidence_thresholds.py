"""M2 demo content — initial ConfidenceThreshold rows (schema-v0.1.md §3.6).

v0.1 always uses source=DEFAULT_CONSERVATIVE — no calibration data exists
yet (design-criteria.md §6.7: "Ngày 0 chưa có dữ liệu ⇒ dùng ngưỡng mặc
định thận trọng"). Values below are deliberately high (accuracy is priority
#1, design-criteria.md header) — biased toward escalate-when-unsure over
answer-when-unsure. Replace with source=CALIBRATED once shadow mode (M4)
has 300-500 labeled turns (design-criteria.md §6.7).
"""

# signal_scope -> threshold_value
CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE: dict[str, float] = {
    "ROUTER": 0.75,
    "ANSWERABILITY": 0.35,
    "GROUNDING": 0.80,

}

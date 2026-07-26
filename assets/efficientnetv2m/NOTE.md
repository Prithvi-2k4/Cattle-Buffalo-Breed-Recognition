# About these EfficientNet-V2-M evaluation outputs

These figures/reports are from the **last training run whose full artifacts were
recoverable**: a **69-effective-class** iteration scoring **81.0% top-1**, in which
only `sahiwal_group` and `channel_islands` had been merged.

The **final** run added the remaining merges (Nili-Ravi/Mehsana/Nagpuri/Banni →
`murrah`, Kangayam → `pulikulam`, Krishna Valley → `ongole`), giving **63 classes**
and **85.15% top-1** as reported in the paper. That final model is what ships in the
app — verified as a 63-output TFLite (`model_float32.tflite`, output tensor `[1, 63]`).
Its `.pth` checkpoint and per-class evaluation report were not recoverable, so the
confusion matrix and classification report here reflect the 69-class iteration, not
the headline 63-class numbers.

- `training_curves.png` — Phase-1 loss/accuracy/LR (used as Fig. 7.1 in the report)
- `confusion_matrix.png`, `classification_report.txt` — 69-class run (81.0% top-1)
- `eda_distribution_v2m.png` — post-merge class distribution

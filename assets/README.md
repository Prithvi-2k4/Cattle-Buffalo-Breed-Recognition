# Evaluation assets

Figures and reports generated during training/evaluation.

## `baseline/` — EfficientNet-B2 + ResNet-50 (74 classes)
Matches the paper's baseline numbers (B2 top-1 70.72%, ResNet-50 63.9%).
- `efficientnet_b2_confusion_matrix.png`, `efficientnet_b2_training_curves.png`, `efficientnet_b2_classification_report.txt`
- `resnet50_confusion_matrix.png`, `resnet50_training_curves.png`, `resnet50_classification_report.txt`
- `model_comparison_chart.png`, `model_comparison.json`
- `eda_distribution.png`, `eda_samples.png`, `misclassified_samples.png`

## `efficientnetv2m/` — EfficientNet-V2-M
The recoverable V2-M run: a **69-class / 81.0% top-1** iteration. The final **63-class /
85.15%** model ships in the app but its per-class report wasn't recoverable. See
[`efficientnetv2m/NOTE.md`](efficientnetv2m/NOTE.md) for the full story.
- `training_curves.png` (Fig. 7.1), `confusion_matrix.png`, `classification_report.txt`, `eda_distribution_v2m.png`

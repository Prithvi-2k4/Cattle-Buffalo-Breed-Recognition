# Image-Based Breed Recognition for Indian Cattle and Buffalo

Offline Android app that identifies **74 indigenous Indian cattle and buffalo breeds** from a photo, powered by an EfficientNet-V2-M classifier that runs entirely on-device with no internet connection.

![Python](https://img.shields.io/badge/Python-3.12-blue)
![PyTorch](https://img.shields.io/badge/PyTorch-2.x-ee4c2c)
![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3ddc84)
![Inference](https://img.shields.io/badge/On--device-LiteRT-orange)
![License](https://img.shields.io/badge/License-MIT-green)

---

## What it does

Breed identification in the field currently depends on a trained vet, and that expertise sits in cities, not in the villages that manage most of India's livestock. This project puts breed identification on a phone that works without a signal.

- Point the camera at an animal (or pick a photo from the gallery) and get the **top-3 breeds with confidence scores**.
- A confidence gate suppresses uncertain predictions, so the app stays quiet on non-bovine inputs instead of guessing.
- Live predictions are **smoothed across 5 frames** so the label doesn't flicker.
- Each identified breed comes with **origin, traits, lifespan, weight, milk yield, temperament, and primary use**.
- For merged breed groups, an optional **region hint** narrows the group to the most likely local breed.
- Everything runs **offline** — no cloud calls at inference time.

## Key results

The final model is **EfficientNet-V2-M** (ImageNet-21k pretraining) trained in two phases — 100 epochs at 480×480, then a 15-epoch booster at 576×576 — with layer-wise LR decay, Mixup/CutMix, RandAugment, model EMA, stochastic depth, and SWA. Class imbalance is handled with power-law weighted sampling and label smoothing.

| Metric | EfficientNet-B2 baseline (74 cls) | EfficientNet-V2-M (63 cls) |
|---|---|---|
| Top-1 accuracy | 70.72% | **85.15%** |
| Top-5 accuracy | 92.62% | **97.16%** |
| Macro F1 | 0.769 | **0.890** |
| Weighted F1 | 0.707 | **0.850** |
| Input resolution | 224×224 | 480×480 |
| Backbone pretraining | ImageNet-1k | ImageNet-21k |
| Parameters | 8.46M | 53.15M |

The +14.4-point top-1 gain comes from four compounding changes: confusion-guided breed merging, ImageNet-21k pretraining, higher input resolution, and a stronger training recipe. Full analysis is in the [project report](docs/Project_Report_Final.pdf) and [paper](docs/Project_Research_Paper.pdf).

> See [Artifacts and provenance](#artifacts-and-provenance) for which numbers are verified against the committed files.

### Confusion-guided breed merging

Some breed groups are visually inseparable in photographs even for experienced vets (Sahiwal / Hariana / Red Sindhi / Tharparkar are all reddish-brown northern dairy breeds). Rather than force the model to split them, the confusion matrix from successive runs was used to merge 11 breeds into 5 dominant groups, taking the taxonomy from **74 → 63 effective classes** without discarding a single image.

| Merged class | Absorbs |
|---|---|
| `sahiwal_group` | Sahiwal, Hariana, Red Sindhi, Tharparkar |
| `channel_islands` | Jersey, Guernsey, Red Dane |
| `murrah` | Nili-Ravi, Mehsana, Nagpuri, Banni |
| `pulikulam` | Kangayam |
| `ongole` | Krishna Valley |

## Repository structure

```
.
├── docs/                     Project report + research paper (PDF)
├── data/                     How to obtain the dataset (not committed — see data/README.md)
├── models/                   63-class label map + where to download the weights
├── assets/
│   ├── baseline/             EfficientNet-B2 / ResNet-50 evaluation outputs (74 classes)
│   └── efficientnetv2m/      EfficientNet-V2-M evaluation outputs (see NOTE.md)
├── android/                  BovineScanner — full Kotlin/Compose Android app
└── src/                      Training + export code (see src/README.md)
```

## Android app (BovineScanner)

A complete Android Studio project lives in [`android/`](android/): Kotlin + Jetpack Compose, CameraX for capture, and **LiteRT** (`com.google.ai.edge.litert:1.4.1`) for inference. It supports live camera and gallery input, a confidence gate, 5-frame temporal smoothing, region hints for merged groups, and an on-device breed-facts database. Min SDK 24. The `.tflite` model is downloaded separately (see below), then the project builds and runs in Android Studio. Details in [`android/README.md`](android/README.md).

## Model weights

Trained weights are **not committed** (they exceed GitHub's file-size limit). Host them on **GitHub Releases** or **Hugging Face** and link them in [`models/README.md`](models/README.md).

| Artifact | Output | Size | Role |
|---|---|---|---|
| `model_float32.tflite` | 63 classes, `[1,480,480,3]` → `[1,63]` | ~211 MB | **Deployed** model the app loads |
| `model_float16.tflite` | 63 classes | ~106 MB | Smaller alternative |
| `..._best.pth` / `..._booster.pth` | 69 classes | ~213 MB each | Recoverable training checkpoint (intermediate) |

## Setup (training / export side)

```bash
git clone https://github.com/Prithvi-2k4/Cattle-Buffalo-Breed-Recognition.git
cd Cattle-Buffalo-Breed-Recognition
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
```

Training was done on Kaggle's free Tesla T4 (16 GB). A GPU with ≥16 GB VRAM is recommended to reproduce at 480×480; gradient accumulation keeps the effective batch at 32.

## Training pipeline

Code goes in [`src/`](src/). The flow:

1. **EDA + split** — three-tier breed-aware split guaranteeing ≥1 eval sample per breed (70/15/15 → 6,032 / 1,332 / 1,337).
2. **Phase 1 (main)** — 100 epochs at 480×480, AdamW + LLRD, cosine schedule with 3-epoch warmup, Mixup/CutMix + RandAugment, EMA (0.9998), stochastic depth 0.2.
3. **Phase 2 (booster)** — 15 epochs at 576×576, lower LRs, augmentation dialed back, SWA over the last 6 epochs.
4. **Export** — best checkpoint → ONNX (opset 18) → TFLite (float32 + float16) via `onnx2tf`, which handles the NCHW→NHWC transpose so the model accepts Android's native pixel layout directly (verified: input `[1,480,480,3]`).

## Documentation

- [Project Report](docs/Project_Report_Final.pdf) — full methodology, design, evaluation, and SLESS aspects.
- [Research Paper](docs/Project_Research_Paper.pdf) — condensed IEEE-style write-up.

## Artifacts and provenance

- **Baseline (74 classes)** in [`assets/baseline/`](assets/baseline/) matches the paper exactly (B2 top-1 70.72%, ResNet-50 63.9%).
- **Final model (63 classes)** is verified from the deployed TFLite: input `[1,480,480,3]`, output `[1,63]`, matching the paper's architecture. Its **85.15% top-1** is taken from the paper — the exact `.pth` and per-class report for this run were not recoverable.
- **Recoverable V2-M checkpoint** is a **69-class / 81.0% top-1** intermediate (only `sahiwal_group` + `channel_islands` merged); the reports in [`assets/efficientnetv2m/`](assets/efficientnetv2m/) come from that run — see its [NOTE.md](assets/efficientnetv2m/NOTE.md).

If you re-run the final 63-class training, drop its `classification_report.txt` / `confusion_matrix.png` into `assets/efficientnetv2m/` and its checkpoint into a Release to close the gap.

## Citation

If you use this work, please cite it — see [`CITATION.cff`](CITATION.cff).

## Acknowledgements

Built as a final-year B.Tech capstone at the Presidency School of Computer Science and Engineering, Presidency University, Bengaluru. Dataset via Kaggle; breed metadata compiled from publicly available NBAGR records.

## License

Released under the [MIT License](LICENSE). The dataset and any downloaded pretrained weights remain under their own respective licenses.

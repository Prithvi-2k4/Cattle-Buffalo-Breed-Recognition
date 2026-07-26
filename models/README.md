# Models

Trained weights are **not committed to git** — they are large binaries. This folder
holds only small label/class-map metadata. Host the actual weights on **GitHub
Releases** (up to 2 GB/file, free) or **Hugging Face Hub**, and link them below.

## Files here

| File | What it is |
|---|---|
| `labels.txt` | **Final 63-class** label list (index = line number). This is what the app ships as `labels_v6.txt`. |
| `class_mapping.json` | Final 63-class `breed → index` map, generated from `labels.txt`. |
| `labels_baseline_74class.txt` | Label list for the 74-class B2 / ResNet-50 baseline. |

## Weights to host (fill in the links)

| Artifact | Output shape | Size | Verified | Link |
|---|---|---|---|---|
| `model_float32.tflite` | `[1,480,480,3]` → `[1,63]` | ~211 MB | ✅ 63 classes | _add release URL_ |
| `model_float16.tflite` | → `[1,63]` | ~106 MB | ✅ 63 classes | _add release URL_ |
| `tf_efficientnetv2_m..._best.pth` | 69-class head | ~213 MB | intermediate | _add release URL_ |
| `tf_efficientnetv2_m..._booster.pth` | 69-class head | ~213 MB | intermediate | _add release URL_ |
| `efficientnet_b2_best.pth` | 74-class head | ~34 MB | baseline | _add release URL_ |
| `resnet50_best.pth` | 74-class head | ~98 MB | baseline | _add release URL_ |

```bash
# example: download the deployed model into the app assets
curl -L -o android/app/src/main/assets/model_float32.tflite \
  https://github.com/Prithvi-2k4/Cattle-Buffalo-Breed-Recognition/releases/download/v1.0/model_float32.tflite
```

> The `.pth` you have on hand is a **69-class intermediate** (head `(69, 1280)`); the
> final 63-class `.pth` was not recoverable. The **deployed 63-class model exists as the
> TFLite above** (output tensor confirmed `[1, 63]`), so deployment is unaffected.

## Export pipeline (PyTorch → ONNX → TFLite)

```
best .pth  →  torch.onnx.export (opset 18, dummy input 1×3×480×480)
           →  onnx2tf  →  SavedModel + TFLite (float32 + float16)
           →  labels.txt (63 breed names, alphabetical)
```

`onnx2tf` performs the NCHW→NHWC transpose internally, so the exported TFLite model
takes input as `[1, 480, 480, 3]` — matching Android's native pixel order, with no
manual channel reordering on-device. The export script goes in `../src/`.

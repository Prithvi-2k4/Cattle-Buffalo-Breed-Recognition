# Source code (training + export)

This is the one piece not yet in the repo. Add the **Kaggle training notebook**
(File → Download in Kaggle) and the **export script** here. Suggested layout:

```
src/
├── train.ipynb            # the Kaggle notebook (or split into the files below)
├── dataset.py             # BovineDataset, gather_data_info(), Config
├── model.py               # BreedClassifier (timm EfficientNet-V2-M + head)
├── train.py               # train loop: LLRD, EMA, Mixup/CutMix, SWA, checkpointing
├── evaluate.py            # classification report + confusion matrix + misclassified dump
├── export_tflite.py       # PyTorch -> ONNX -> TFLite (onnx2tf)
└── breed_merge.py         # confusion-guided merge map (74 -> 63)
```

Alternatively, link the public Kaggle notebook from the top-level README instead of
committing it.

## Still to add
- [ ] Training notebook / scripts
- [ ] `export_tflite.py` (the PyTorch → ONNX → TFLite step)
- [ ] `breed_merge.py` — the exact 74 → 63 merge map used for the **final** model
      (keep it in sync with `../models/labels.txt`)

The breed-facts data already lives in the app (`android/.../BreedDatabase.kt`); if you
want a language-agnostic copy, export it to `breed_facts.json` here too.

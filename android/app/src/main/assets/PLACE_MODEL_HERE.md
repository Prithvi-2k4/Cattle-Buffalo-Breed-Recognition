# Model asset goes here

`BovineClassifier.kt` loads **`model_float32.tflite`** from this folder at runtime.
It is not committed to git (too large). Download it from the repo Releases and drop
it here before building:

```
android/app/src/main/assets/
├── model_float32.tflite   <-- download from Releases (final 63-class model)
├── labels_v6.txt          (already committed, 63 classes)
└── (model_float16.tflite  optional, if you switch BovineClassifier to load it)
```

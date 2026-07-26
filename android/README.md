# BovineScanner — Android app

On-device breed recognition in Kotlin + Jetpack Compose. This is a complete Android
Studio project; open the `android/` folder directly in Android Studio.

## Stack (from `app/build.gradle.kts`)
- **UI:** Jetpack Compose (Material 3), `material-icons-extended`
- **Camera:** CameraX 1.6.0 (`ImageAnalysis` for live frames)
- **Inference:** LiteRT — `com.google.ai.edge.litert:1.4.1` (not the legacy `org.tensorflow:tensorflow-lite`; the `org.tensorflow.lite.Interpreter` import is LiteRT's compatibility API)
- **Permissions:** Accompanist permissions; `play-services-location` for region hints
- **SDK:** minSdk 24, target/compileSdk 36

## Before you build: add the model
The classifier loads **`model_float32.tflite`** from `app/src/main/assets/`. That file is
**not committed** (too large for git). Download it from the repo Releases and place it here:

```
app/src/main/assets/
├── model_float32.tflite   <-- download from Releases (63-class model, ~211 MB)
└── labels_v6.txt          (committed, 63 classes)
```

Then in Android Studio: **Sync Gradle → Run**. (To use the smaller float16 model instead,
download `model_float16.tflite` and change the filename in `BovineClassifier.kt`.)

## Code map
| File | Responsibility |
|---|---|
| `MainActivity.kt` | Compose UI, CameraX preview + `ImageAnalysis`, gallery picker, freeze-frame, region-hint overlay |
| `BovineClassifier.kt` | LiteRT interpreter, preprocessing, softmax, confidence gate, temporal smoothing |
| `BreedDatabase.kt` | Breed-facts knowledge base (origin, traits, lifespan, weight, milk yield, temperament, uses, group members, regional hints) as a Kotlin `object` |
| `LocationHelper.kt` | Coarse-location → state, for region hints on merged groups |
| `ui/theme/` | Compose theme (color, typography) |

## How inference actually works (matches `BovineClassifier.kt`)
1. Rotate to upright, **center-crop**, resize to **480×480**.
2. Write pixels into a direct `ByteBuffer` as NHWC, normalized with ImageNet
   mean/std after `/255` — no channel reordering (model is NHWC-native).
3. Run LiteRT → 63 logits → numerically-stable **softmax**.
4. **Confidence gate ("bouncer"):** reject the frame if top prob < **0.25** or
   top/second-prob margin < **2.0×**, and clear the smoothing history. Otherwise accept.
   *(The report describes this as a 60% threshold; the shipped code uses the
   floor + margin rule above — worth reconciling for the write-up/viva.)*
5. **Temporal smoothing:** average the last **5** accepted softmax vectors.
6. Return **top-3** `(label, confidence)` pairs.

Gallery mode runs the same path on a single image (smoothing history stays short).

## Notes
- Breed facts are implemented in `BreedDatabase.kt` (Kotlin), not a `breed_facts.json`
  asset. If you prefer a JSON asset (as the report describes), export the map to
  `assets/breed_facts.json` and load it at startup.
- Build artifacts (`build/`, `.gradle/`, `local.properties`, APKs) are gitignored.

# Dataset

The dataset is **not stored in this repository** (too large, and it has its own license).

## Source

**Indian Cattle and Buffalo Breeds** — Kaggle, contributor `algsoch`.
Search "Indian Cattle and Buffalo Breeds" on Kaggle, or use the Kaggle CLI:

```bash
# requires ~/.kaggle/kaggle.json (see kaggle.com/docs/api)
kaggle datasets download -d <owner>/<dataset-slug> -p data/ --unzip
```

> Fill in the exact `<owner>/<dataset-slug>` once you confirm it on the dataset page,
> then replace this line.

## Contents

- 8,706 images, 74 breed classes (57 cattle + 17 buffalo)
- Heavily imbalanced: 768 images for `gir` down to 5 for `limousin`
- Cattle : buffalo ≈ 81.4% : 18.6%

## Expected layout

The training code expects breed folders directly under `data/` (or a `cattle/` +
`buffalo/` split, depending on how you point the loader):

```
data/
├── alambadi/
│   ├── alambadi_00000.jpg
│   └── ...
├── amritmahal/
├── ...
└── vechur/
```

Corrupt files are handled at load time (replaced with a zero tensor), so a few
unreadable images will not crash training.

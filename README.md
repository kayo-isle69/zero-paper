# ZeroPaper

Native Android app (Kotlin + Jetpack Compose + Material 3) for turning images into compact, customizable PDFs — with full non-destructive editing anytime later.

## Features
- **Multiple Input Sources:** Multi-select photos from Gallery, capture pages directly with the Camera, or import existing PDFs to edit their pages.
- **Saved Editable Projects:** Reopen any past project anytime to reorder, crop, rotate, filter, add, or remove pages and re-export.
- **Drag-and-Drop Page Grid:** Long-press and drag pages in a 2-column grid to reorder visually, with quick rotate, edit, and delete actions.
- **Non-Destructive Page Editor:** Interactive crop box (Free, Original, A4, 1:1), 90° rotation, document filters (Original, Auto-Enhance, Grayscale, B&W), brightness & contrast sliders, and one-tap reset.
- **Smart PDF Export:** Custom filename, compression presets (High / Medium / Small) + custom quality slider (10–100%), page sizes (Fit Image, A4, US Letter), live estimated file size, direct `/DCTDecode` JPEG embedding for genuinely small PDFs, auto-save to `Downloads/ZeroPaper` (or custom folder via SAF), plus instant Open & Share.

## Build & CI
Every push to `main` runs unit tests, Android Lint, builds a signed Release APK via GitHub Actions, and attaches it to the latest GitHub Release.

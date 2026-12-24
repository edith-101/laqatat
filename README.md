# لقطات (Laqatat)

A camera app that runs entirely on your own phone. No internet permission, no account,
no analytics: the app cannot send anything anywhere.

## What it does

- Camera preview with real-time face filters drawn on the GPU.
- Face tracking with MediaPipe Face Landmarker: 478 landmarks + 52 blendshapes, on the GPU.
- Colour grades, skin smoothing, eye enlarge, face slim, background blur, comic/ink shaders,
  AR masks that follow your head, expression-reactive effects, text and stickers, self timer.
- Photos are saved to the app's private internal storage and shown in the built-in gallery.

## Build

The APK is built by GitHub Actions on every push to `main` and published to the
`apk-latest` release. Install it on the phone by opening the APK link.

To build locally you need JDK 17 and the Android SDK (compileSdk 34):

```
gradle assembleDebug
```

## Model files

`app/src/main/assets/face_landmarker.task` and `app/src/main/assets/selfie_segmenter.tflite`
come from Google's MediaPipe model storage and are bundled so the app never downloads anything.

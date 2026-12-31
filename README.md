# 3D Model Viewer

This is a small Android app for the screening task. It opens on one screen, lets you add the five bundled GLB models, and keeps them all visible at the same time. Each model sits in its own box. You can drag the box around, pinch to resize it, rotate or zoom the model, turn labels on, or close it.

The UI is Jetpack Compose. Min SDK is 24.

## Why Filament

I used Google Filament (1.68.2) instead of SceneView. SceneView would have been quicker to set up, but this task needs five separate cameras, two gesture modes that must not mix, and proper cleanup when a model is closed. Filament gave me direct control over that without much extra runtime cost.

All models share one Filament engine and one full-screen SurfaceView. Each loaded model gets its own scene, camera, and viewport that matches its box. I did not give every model its own SurfaceView, because each one is triple-buffered and that eats memory on cheaper phones.

## Performance

The assignment cares most about low-end devices, so I kept the renderer simple:

- one engine, one renderer, one swap chain
- no MSAA, shadows, SSAO, bloom, or post-processing
- a basic ambient light plus one directional light, no HDR environment
- GLB files are stored uncompressed in assets so they load without an extra inflate step
- models load one after another, not all at once
- closing a model destroys its asset, scene, view, camera, and light

I tested on the Pixel 6 emulator (API 33). With five models loaded the app stayed usable, and memory sat around 140 MB. I did not have a 2–3 GB physical phone here, so that is still the device I would want to profile on with Android Studio Profiler or Perfetto.

## Trade-offs

Each model is drawn into a rectangle on the same surface. If two boxes overlap, the one on top just covers the other. That is cheaper than compositing five transparent 3D views.

Labels are 2D text drawn on top of the 3D view. I read `extras.prop` from the GLB JSON, take the node position from Filament, and project it through the camera every frame so the label stays on the part while you rotate or zoom.

Lighting is plain on purpose. Glass and dark materials look flatter than they would with a studio HDR setup.

The solar system file is laid out wide, so the planets look small until you zoom in.

## What I would do with more time

- Reuse GPU data if the same model is added twice
- Stop drawing a container once it is fully off screen
- Add a small environment map on devices that can handle it
- Profile on a real low-end phone

## Known issues

- Pinch resize and pinch zoom need two fingers. I checked the gesture code, but most of my emulator testing was one-finger drag, rotate, labels, and close.
- `solarsystem.glb` has a node whose label text is `Bronchial tree`. I still show it, because the task says to display `extras.prop` as it is in the file.

## How to run

Open the project in Android Studio and run the app module. A signed release build uses the local `viewer-release.jks` keystore, which is not in this repo. Put the keystore path and passwords in `local.properties` as `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`.

Tap **Add model**, pick a file, then drag or pinch the box. **Interact** switches that model into rotate/zoom mode. **Labels** shows or hides the part names. **Close** removes the model and frees its resources.

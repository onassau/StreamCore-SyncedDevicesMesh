# Screens of the README

Photographs the real screens of this app without a device (Robolectric, native graphics), with throwaway keys and two invented devices:

```sh
gradle -I tools/render/own/own.init.gradle.kts -Drender.own="$PWD/tools/render/own" \
  :app:testDebugUnitTest --tests '*OwnRenderTest'
```

The pictures appear in `build/render/`. The screens of StreamCore come from `tools/render` in the [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop/tools/render). `node tools/showcase.mjs <folder with @fontsource/inter> <folder with all pictures>` makes the panels, `python3 tools/explain.py` the drawings. Nothing of this reaches an APK.

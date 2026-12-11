# StyleSense Android app

Native Android client source used to build `apk/stylesense.apk` for the StyleSense site.

## Build

Requires Android SDK build-tools 34.0.0 and platform 34. Set `ANDROID_SDK_ROOT` if the SDK is not at `/home/user/.cache/sdk`. Signing material is intentionally not stored in this repository. Set `KS_PATH` to the local signing keystore and `KS_PASS` in the environment, then run:

```bash
./build.sh
```

The build script defaults to the current release version. Never commit keystores, signing passwords, or generated files under `build/`.

# StyleSense 2.6.2

- Android package: `com.stylefinder.app`
- `versionCode`: **21**
- `versionName`: **2.6.2**
- Updated the 437-item catalog: ten puffers/parkas now have accurate outerwear categories and names; four reviewed blazers remain in «Верх».
- Separate headwear `H` is added when an all-season outfit actually contains a cold-season layer (`winter`/`demi`); warm all-season looks do not get a hat forced into them. Winter/demi-season and balletcore/coquette rules remain.
- The same headwear condition is aligned across the web, standalone JavaScript, Python, and native Android engines.

## Validation

- Native outfit-engine regression matrix: **1,680 combinations, 0 failures**; targeted cold-layer/warm-layer checks passed.
- APK package/version verified as `com.stylefinder.app`, versionCode 21 / versionName 2.6.2.
- APK signature verified with v1, v2, and v3 schemes.
- APK SHA-256: `19952487c916bc0b189f48b96fcf33b0f7686abc092af1c620836047179e1bdf`.

## Installation/signing note

This release uses the same direct-APK signing certificate as 2.6.1 and 2.6.0, so those versions can update in place. Builds signed with the older certificate (including 2.5.3 and earlier) may require uninstalling the older app before installing this release; uninstalling can erase local app data, so back up anything needed first.

Signing certificate SHA-256: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`

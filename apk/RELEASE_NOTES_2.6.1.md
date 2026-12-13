# StyleSense 2.6.1

- Android package: `com.stylefinder.app`
- `versionCode`: **20**
- `versionName`: **2.6.1**
- Outfit accessories are presented under one `Аксессуары` category; headwear `H` stays separate.
- Hosiery category `C` is removed from the catalog.
- Budget-aware outfits stay within the requested limit when feasible; budgets below the minimum are explicitly flagged. Accessory replacements respect the remaining budget.
- The 437-item catalog and regression suites were validated for web, Python, and native engines.

## Installation/signing note

This release uses the same direct-APK signing certificate as 2.6.0, so 2.6.0 installations can be updated in place. Builds signed with the older certificate (including 2.5.3 and earlier) may require uninstalling the older app before installing this release; uninstalling can erase local app data, so back up anything needed first.

Signing certificate SHA-256: `9e5ddef0f01be3677a75c4c649d3756b572bb5cfb9e05126614afbc4e9bf8b6d`

APK SHA-256: `2fcea0de1a4cc34da59c800870958a14663aa1c0f8c7dcabbb82de988c819389`.

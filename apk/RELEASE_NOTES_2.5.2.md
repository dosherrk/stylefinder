# StyleSense Android 2.5.2

**Version code:** 17  
**Release date:** 2026-12-10

## What's new

- Reworked catalog favorite controls: the heart now sits on a dark translucent circle with a light outline, keeping it legible over both white and dark product photos.
- Added a quick pop/bounce animation when a catalog item is added to or removed from favorites.
- Rounded the product image in the item-details card and moved dismissal to a familiar top-right × button over the image; removed the bottom “Close” button.
- Favorite state, item navigation, and the existing light/dark theme behavior are unchanged.

## Validation

- Native build completed for versionCode 17 / versionName 2.5.2; package `com.stylefinder.app`, min SDK 23, target SDK 34.
- APK signature verified with v1, v2, and v3 schemes; signing identity matches the production 2.5.1 APK.
- Outfit engine tests: 10/10.
- APK SHA-256: `01aa6b035bafaff103c4cb260f27e7786f8ccbc7519b181250b8d6e1a596b060`.
- No Android emulator/ADB was available for device-level visual testing.

## Upgrade note

This APK uses the same signing identity as StyleSense 2.5.1, so 2.5.1 users can update in place. Provider and API-key privacy behavior is unchanged; see the 2.5.0 release notes for details.

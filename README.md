# Media Player

A clean Android media player built with Kotlin, Jetpack Compose and AndroidX Media3.

## Current foundation
- Modern dark interface
- Local audio and video library discovery through MediaStore
- Search across the selected media category
- Audio playback and in-app video playback
- Android 6.0+ minimum target; Android 13+ granular media permissions
- GitHub Actions debug APK build

## Build
The GitHub Actions workflow builds `app/build/outputs/apk/debug/app-debug.apk`.

This is a development/debug APK, not a Play Store or third-party store release. A release build requires a private signing key and device testing.

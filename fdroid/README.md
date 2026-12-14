# F-Droid notes

The stable package is `com.yilai.stuff`. The beta package is
`com.yilai.stuff.beta` and is not submitted to F-Droid.

## Before submission

1. Finish the beta soak on `com.yilai.stuff.beta`.
2. Merge the tested beta work into `main`.
3. Tag `v1.6.0` on the commit F-Droid should build.
4. Build and install the `fdroid` flavor locally, then verify the label,
   update settings, and privacy page.
5. Check that the `v1.6.0` tag builds with the F-Droid build server recipe.
6. Open the fdroiddata merge request after the repository age gate.

## Build command

```sh
./gradlew :app:assembleFdroidRelease
```

Output:
`app/build/outputs/apk/fdroid/release/app-fdroid-release-unsigned.apk`

## Known review items

- `QUERY_ALL_PACKAGES` is used by the app store and package tools.
- The beta flavor keeps cleartext for LAN testing. The F-Droid flavor sets
  `usesCleartextTraffic=false` and blocks cleartext in its network config.
- The default cloud endpoint is DeepSeek. That is why `NonFreeNet` is listed.
- The beta OTA and usage report code is compiled in, but both paths return
  early when the package is not `com.yilai.stuff.beta`.
- `apps/shallowfind/third_party/llama.cpp` is a git submodule. The recipe
  needs `submodules: true`.
- The build needs NDK `29.0.13113456`. Confirm the F-Droid build server has it.

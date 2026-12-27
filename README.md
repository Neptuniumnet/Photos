# Photos

Photos is a free, open-source Android gallery by Neptunium. Its monochrome interface uses dotted display headings, pill filters and rounded cards while keeping photos front and center.

## Build

- Android Studio with Android SDK 35
- JDK 17

Open this project in Android Studio and run the `app` configuration, or build it with the included Gradle wrapper:

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Photos reads local images and videos through Android's media permissions. Android 14 and later can grant selected-media access. Custom albums use the system document picker and store their organization locally. Photos are not uploaded. The Trash uses Android's media trash flow on Android 11 and later.

## Project

- Application ID: `com.neptunium.photos`
- Version: `1.0.0`
- Publisher: Neptunium
- Source: https://github.com/neptuniumnet/photos

## License

This project is licensed under the GNU GPLv3. See [LICENSE](LICENSE).

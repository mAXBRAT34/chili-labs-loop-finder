# Loop Finder

Native Android GIF search prototype for the Chili Labs Android test task.

## Run

- Open this directory in Android Studio and sync Gradle. Use JDK 17+ and Android SDK 35. Minimum device API: 24.
- Run the app or build a debug APK with `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).
- Without an API key the app starts in **Offline demo**, with original bundled GIF animations. Tap **Try demo**, scroll through the grid, and tap an animation to open its details.
- To search GIPHY, create a development API key at [developers.giphy.com](https://developers.giphy.com/dashboard/) and enter it on the phone using **Connect GIPHY**. This key is in memory only. Alternatively put `GIPHY_API_KEY=...` in the ignored `local.properties` or set the eponymous build environment variable. Never commit a key or distribute a pre-keyed APK. Build-time values are extractable from an APK.
- A GIPHY key is required for end-to-end live search; the offline demo does not contact GIPHY and is not proof of live API behavior.

## Implementation

- Kotlin, Jetpack Compose and Material 3. Adaptive grid and scrollable details, with system light/dark theme and previews for both screens.
- MVVM and Koin. StateFlow holds the search state; Retrofit/Gson and coroutines handle requests. No database or backend is needed.
- The query is debounced for 400 ms. A newer query cancels the last search, and a revision guards against stale responses. Pagination uses GIPHY’s offset/count information and has a retry separate from the first page. GIF preview and detail renditions use Coil’s animated decoders.
- Media URLs stay as provided by GIPHY. No persistent media cache is used for GIPHY content. The attribution asset is from [GIPHY’s official marks](https://developers.giphy.com/docs/api/#attribution). Bundled samples are separate from live results.

## Verify

```sh
./gradlew testDebugUnitTest assembleDebug
```

Unit tests check debounce, cancellation, clearing, pagination, duplicate IDs, and retry. On device, also check:

1. Search for `demo` without a key, scroll, open a GIF, rotate, return to results.
2. Repeat in system dark mode; search for an unmatched term and clear it.
3. Enter a real key, search `cats`, scroll to page two, and open an animated result.
4. Disable internet during a new search and verify the error and retry after reconnection.
5. Rotate while results or details are open. Check that the selected GIF remains readable in landscape.

No submission has been made from this project. Review the code and test it with your key before sending a repository link.

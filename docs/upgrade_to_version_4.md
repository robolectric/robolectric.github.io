<!-- markdownlint-disable MD024 MD041 -->
## Migrating to 4.19

Most projects can upgrade by bumping the version. Read the sections below if your tests:

- use the legacy SQLite mode (`@SQLiteMode(LEGACY)`);
- use `RoboCursor`, `BaseCursor`, or `ShadowContentResolver.setCursor()`;
- override `RobolectricTestRunner.buildGlobalConfig()`, or extend Robolectric's shadows or test infrastructure;
- rely on the selection callbacks of a `Spinner`;
- depend on framework timestamps, security providers, or configuration changes.

### Breaking Changes

#### The legacy SQLite mode was removed

The legacy SQLite mode, backed by sqlite4java, was deprecated in 4.14. It has now been removed, along with the
sqlite4java dependency. Native SQLite, which has been the default for a long time, is the only implementation left.

A test that still asks for the legacy mode, with `@SQLiteMode(SQLiteMode.Mode.LEGACY)` or the
`robolectric.sqliteMode=LEGACY` system property, now fails with an explanatory message. Only the tests that request
it fail. To migrate, remove the annotation or the system property.

`ShadowSQLiteConnection.setUseInMemoryDatabase()` only worked in the legacy mode. It is now deprecated and always
throws an `UnsupportedOperationException`: remove the call.

#### Fake cursors and `ShadowContentResolver.setCursor()` were removed

`org.robolectric.fakes.BaseCursor`, `org.robolectric.fakes.RoboCursor`, and both
`ShadowContentResolver.setCursor()` overloads were removed.

- Replace `RoboCursor` and `BaseCursor` with the framework's `MatrixCursor` (or `AbstractCursor` for a custom
  cursor).
- Replace `setCursor()` with a content provider installed under the authority your code queries. The new
  `ContentProviderBuilder` builds one for you, without writing a `ContentProvider` subclass. It also records the
  queries made to it, and can serve file contents for `openInputStream()`.

/// tab | Before

```java
RoboCursor cursor = new RoboCursor();
cursor.setColumnNames(Arrays.asList("_id", "name"));
cursor.setResults(new Object[][] {{1, "Alice"}});
shadowOf(contentResolver).setCursor(
    Uri.parse("content://com.example.contacts/contacts"), cursor);
```

///

/// tab | After

```java
MatrixCursor cursor = new MatrixCursor(new String[] {"_id", "name"});
cursor.addRow(new Object[] {1, "Alice"});

ContentProviderBuilder.FakeContentProvider provider =
    ContentProviderBuilder.newBuilder()
        .addCursor("contacts", cursor) // A UriMatcher pattern, e.g. "contacts/#"
        .build();
ContentProviderController.of(provider).create("com.example.contacts");

// Optionally, inspect the queries made to the provider:
// provider.getQueries() or provider.getLastQuery()
```

///

Every query matching a path returns the same cursor, moved back before its first row. If the code under test closes
the cursor and queries again, use `addCursor(String, Supplier<Cursor>)` to return a new cursor for each query.

#### `RobolectricTestRunner.buildGlobalConfig()` was removed

`RobolectricTestRunner.buildGlobalConfig()` was deprecated in 4.2, and overriding it has had no effect since 4.16. It
has now been removed, so these overrides no longer compile. Move your global configuration to a
[`robolectric.properties` file](configuring.md), or register a `GlobalConfigProvider`.

#### Changes for custom shadows and test infrastructure

These changes only affect code that extends Robolectric's internals, or calls these shadows directly:

- `ShadowContextImpl` now shadows `ContextImpl#bindServiceCommon()` instead of the public `bindService()`,
  `bindIsolatedService()`, and `bindServiceAsUser()` overloads. Custom shadows that extend `ShadowContextImpl` and
  override one of these overloads need to be updated. As a result, every `bindService()` overload, including the
  ones taking an `Executor` or `Context.BindServiceFlags`, now binds through `ShadowApplication`'s stubbed
  services, and the framework's own argument checks now run.
- `RobolectricTestRunner.DeprecatedTestRunnerDefaultConfigProvider` was removed. `ConfigConfigurer` now takes all the
  registered `GlobalConfigProvider`s and uses the one with the highest priority, falling back to an empty `Config`.
- `ShadowCursorWindow` and the legacy SQLite shadows (`ShadowLegacyCursorWindow`, `ShadowLegacySQLiteConnection`,
  `SQLiteShadowPicker`, and `SQLiteLibraryLoader`) were removed. `ShadowNativeCursorWindow` is now the only
  `CursorWindow` shadow.
- `ShadowPosix`'s `stat()`, `lstat()`, and `fstat()` methods are now instance methods, as they are in `Posix`.
- `ShadowWallpaperManager`'s `getDescription()` and `getWallpaperDescription()` methods now return an `Object`. Cast
  the result if you need a `WallpaperDescription`.

### Behavior Changes

Robolectric 4.19 behaves more like a real device in several areas. Tests that relied on the previous behavior may
need to be updated.

#### `Spinner` selection

The `robolectric.useRealSpinnerSelection` system property, added in 4.10, is now enabled by default.
`setSelection(int)` no longer calls `OnItemSelectedListener.onItemSelected()` directly. As on a device, the listener is
called during layout, and only when the selection changes. If a test no longer receives this callback, make sure that
the `Spinner` is visible and attached to an activity, and idle the main looper after changing the selection.

To temporarily restore the previous behavior, set the `robolectric.useRealSpinnerSelection` system property to
`false`.

#### Security providers

- **Android Keystore**: `KeyStore.getInstance("AndroidKeyStore")` now works on SDK 31+. Robolectric provides a
  software keystore that generates and imports AES, HMAC, RSA, and EC keys, and enforces the key parameters, user
  authentication, and StrongBox availability. User authentication is driven by the existing lock screen, biometric,
  and `BiometricPrompt` shadows. If your tests mocked `KeyStore`, `KeyGenerator`, or `Cipher` to work around this,
  you can now remove these mocks. To keep the previous security providers, set the
  `robolectric.enableAndroidKeyStore` system property to `false`.
- **Bouncy Castle order**: Bouncy Castle is now installed right after Conscrypt, like on Android, instead of after
  the JDK's providers. Algorithms that Conscrypt doesn't implement now come from Bouncy Castle rather than from the
  JDK (for example, PBE ciphers accept salts longer than 8 bytes). With `@ConscryptMode(OFF)`, Bouncy Castle stays
  after the JDK's providers. The provider order no longer depends on the previous test.
- **BKS key stores**: Bouncy Castle can now read version 1 BKS key stores, as on Android. Robolectric sets the
  `org.bouncycastle.bks.enable_v1` system property to `true`, unless you already set it.
- **Custom providers**: if your test environment installs and orders its own security providers, set the
  `robolectric.installSecurityProviders` system property to `false`. Robolectric then leaves the Conscrypt, Bouncy
  Castle, and `AndroidKeyStore` providers alone, and doesn't replace the default HTTPS hostname verifier.

#### Activities, windows, and displays

- A global configuration change (for example, `setQualifiers()`) is now only reported to the activities whose
  configuration actually changes. Activities on another display, or ones that already received the change, are no
  longer notified.
- `ActivityController.configurationChange()` now follows Android more closely when it recreates an activity. If the
  activity was visible, the window of the new instance is attached. If the new instance finishes while it is being
  recreated, it is destroyed. A stopped activity stays stopped and, on SDK 26+, only receives the change once it is
  started or resumed again.
- To temporarily restore the previous behavior for the two changes above, set the
  `robolectric.useLegacyConfigurationChange` system property to `true`.
- Activities recreated by `recreate()` or a configuration change are now created through the app's
  `AppComponentFactory`, as `Robolectric.buildActivity()` already did.
- Changing a non-default display now updates the configuration of the activities and window contexts on it.
  Activities that don't handle the change are recreated. Removing a display moves its activities to the default
  display.
- `ActivityController.destroy()` now removes all the windows of the activity, not only its decor view. Dialogs and
  popups left showing are no longer attached after their activity is destroyed.

#### Settings, services, and system state

- `Settings.Secure.getString(contentResolver, ANDROID_ID)` now returns a fixed, 16-character hexadecimal value
  instead of `null`. To restore the previous behavior, call
  `Settings.Secure.putString(contentResolver, Settings.Secure.ANDROID_ID, null)`.
- Alarms scheduled with `AlarmManager` and jobs scheduled with `JobScheduler` are now shared across all contexts (and
  across `JobScheduler.forNamespace()` calls for the same namespace), like the system services on a device. An
  alarm set through an activity can now be seen and cancelled through the application's `AlarmManager`.
- Updating a `PendingIntent` with `FLAG_UPDATE_CURRENT` now replaces the extras of the saved `Intent`.
- `ResultReceiver.send()` on a copy read back from a `Parcel` now delivers the result to the original receiver.
- `PackageManager.getProperty()` now reads `<property>` elements from the manifest on SDK 31+, instead of always
  throwing a `NameNotFoundException`. You can also add properties with `ShadowPackageManager.addProperty()`.
- `ShadowConnectivityManager.getNetworkCallbacks()` now returns a read-only view. Register and unregister callbacks
  through `ConnectivityManager` instead of modifying the returned set.
- `ShadowDropBoxManager` now gives entries added in the same millisecond distinct timestamps, instead of throwing.

#### Clock

- `SystemClock.setCurrentTimeMillis()` never set the wall clock that app code reads. In paused looper mode, it
  advanced the uptime instead. Use `ShadowSystemClock.advanceBy()` to advance the clock in tests.

### Prepare for the Next Release: Real Wall Clock

Framework code currently reads the virtual uptime from `System.currentTimeMillis()`, a time shortly after 1970,
while app and test code read the real time. As a result, `DateUtils.isToday(System.currentTimeMillis())` returns
`false`, and notification post times and other framework timestamps are close to 1970.

Setting the `robolectric.useRealWallClock` system property to `true` makes framework code read the real wall clock.
**This will be the default in the next release.** We recommend turning it on now and fixing the tests that depend on
the old behavior:

/// tab | Groovy

```groovy
android {
  testOptions {
    unitTests.all {
      systemProperty 'robolectric.useRealWallClock', 'true'
    }
  }
}
```

///

/// tab | Kotlin

```kotlin
android {
  testOptions {
    unitTests.all {
      it.systemProperty("robolectric.useRealWallClock", "true")
    }
  }
}
```

///

With this property set, `SystemClock.setCurrentTimeMillis()` throws an `UnsupportedOperationException`. Use
`ShadowSystemClock.advanceBy()` instead.

### New: Running Tests with JUnit Jupiter (Experimental)

The new `org.robolectric:junit-platform` artifact runs JUnit Jupiter (JUnit 5 and 6) test classes in Robolectric. It
requires Java 17. Annotate your test class with `@ExtendWith(RobolectricExtension.class)`:

/// tab | Java

```java
@ExtendWith(RobolectricExtension.class)
@Config(sdk = {34, 36})
class MyTest {
  private final Context context = ApplicationProvider.getApplicationContext();

  @Test
  void works() {
    // ...
  }
}
```

///

/// tab | Kotlin

```kotlin
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34, 36])
class MyTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun works() {
    // ...
  }
}
```

///

JUnit 4 tests keep running on JUnit Vintage, and share their sandboxes with the Jupiter tests. You can migrate one
test class at a time. Keep in mind that:

- JUnit Jupiter doesn't run JUnit 4 rules. A Jupiter test whose class has `@Rule` or `@ClassRule` members fails, so
  keep such classes on JUnit 4 until you replace their rules.
- `@Config` on `@Nested` classes isn't supported yet.
- This module is experimental: its public API is annotated with `@Beta`, and may change in future releases.

### Deprecations

| Deprecated symbol                                 | Replacement                                         |
|---------------------------------------------------|-----------------------------------------------------|
| `AndroidManifest`                                 | N/A (use the manifest from the build system's APK)  |
| `Asset#EXCLUDED_ASSET`                            | `Asset#excludedAsset()`                             |
| `Config#DEFAULT_MANIFEST_NAME`                    | N/A (use the manifest from the build system's APK)  |
| `Config#NONE`                                     | N/A (use the manifest from the build system's APK)  |
| `Config.Builder#setManifest()`                    | N/A (use the manifest from the build system's APK)  |
| `RobolectricTestRunner#getManifestFactory()`      | N/A (use the manifest from the build system's APK)  |
| `ShadowLooper#shadowMainLooper()`                 | `shadowOf(Looper.getMainLooper())`                  |
| `ShadowSQLiteConnection#setUseInMemoryDatabase()` | N/A (only worked in the removed legacy SQLite mode) |
| `ShadowSystem#currentTimeMillis()`                | `System.currentTimeMillis()`                        |

### Removals

| Removed symbol                                                    | Replacement                                                   |
|-------------------------------------------------------------------|---------------------------------------------------------------|
| `BaseCursor`                                                      | `MatrixCursor` or `AbstractCursor`                            |
| `RoboCursor`                                                      | `MatrixCursor`                                                |
| `RobolectricTestRunner#buildGlobalConfig()`                       | `robolectric.properties` or a `GlobalConfigProvider`          |
| `RobolectricTestRunner.DeprecatedTestRunnerDefaultConfigProvider` | A `GlobalConfigProvider`                                      |
| `ShadowContentResolver#setCursor(BaseCursor)`                     | `ContentProviderBuilder` and `ContentProviderController`      |
| `ShadowContentResolver#setCursor(Uri, BaseCursor)`                | `ContentProviderBuilder` and `ContentProviderController`      |
| `ShadowCursorWindow`                                              | N/A (`ShadowNativeCursorWindow` is the `CursorWindow` shadow) |
| `ShadowLegacyCursorWindow`                                        | N/A (native SQLite is always used)                            |
| `ShadowLegacySQLiteConnection`                                    | N/A (native SQLite is always used)                            |
| `SQLiteLibraryLoader`                                             | N/A (native SQLite is always used)                            |
| `SQLiteShadowPicker`                                              | N/A (native SQLite is always used)                            |

## Migrating to 4.18

### Breaking Changes

- Drop support for API 23. Robolectric now supports API 24 (N) up to 37 (Cinnamon Bun), matching AndroidX's minimum
  SDK.
- `HttpResponseCache#install()` now also sets `ResponseCache.getDefault()`, as it does on a device.

### Potential Breaking Changes

- On SDK 33 and 34, the scalar and `int[]` `RuntimeShader` uniform setters now forward their values to native code.
  This can change how Material ripples are drawn in screenshot tests. You can temporarily restore the previous behavior
  by setting the `robolectric.runtimeShaderScalarUniform` system property to `false`. This property will be removed in a
  future release.
- `META-INF/services` resources are now cached by default. Set the `robolectric.cacheServiceLoaderResources` system
  property to `false` to restore the dynamic discovery of these files.
- The `org.apache.http` package is no longer instrumented.

### Deprecations

| Deprecated symbol                                  | Replacement                        |
|----------------------------------------------------|------------------------------------|
| `ShadowTotalCaptureResult`                         | `TotalCaptureResultBuilder`        |
| `ShadowTotalCaptureResult#newTotalCaptureResult()` | `TotalCaptureResultBuilder`        |
| `VersionCalculator#CINNAMON_BUN`                   | `Build.VERSION_CODES#CINNAMON_BUN` |

### Removals

| Removed symbol                       | Replacement                                                                   |
|--------------------------------------|-------------------------------------------------------------------------------|
| `org.robolectric:shadows-httpclient` | N/A                                                                           |
| `ShadowRemoteCallbackList`           | N/A (the real `RemoteCallbackList` works without it)                          |
| `ShadowTabWidget`                    | N/A                                                                           |
| `TextLayoutMode`                     | N/A (`TextLayoutMode.Mode.REALISTIC` was the default, and is now always used) |
| `TextLayoutModeConfigurer`           | N/A (`TextLayoutMode.Mode.REALISTIC` was the default, and is now always used) |

## Migrating to 4.17

### Potential Breaking Changes

- We started using [JSpecify nullness annotations](https://jspecify.dev/) inside Robolectric. You may see new warnings
  regarding non-nullable or potential null pointer exception.
- `ConscryptMode` is now `ON` on every platform (it was `OFF` on Mac arm64).

### Deprecations

| Deprecated symbol                    | Replacement                                                                           |
|--------------------------------------|---------------------------------------------------------------------------------------|
| `org.robolectric:shadows-httpclient` | N/A                                                                                   |
| `SQLiteMode`                         | `SQLiteMode.Mode.NATIVE` is now the default, and usages of these APIs can be removed- |
| `SQLiteModeConfigurer`               | `SQLiteMode.Mode.NATIVE` is now the default, and usages of these APIs can be removed- |

### Removals

| Removed symbol                             | Replacement                                         |
|--------------------------------------------|-----------------------------------------------------|
| `AndroidVersionInitTools`                  | N/A                                                 |
| `AndroidVersions`                          | `Build.VERSION_CODES.*` and `VersionCalculator`     |
| `Implements#callThroughByDefault(boolean)` | N/A                                                 |
| `Implements#looseSignatures(boolean)`      | `@ClassName` or `Implementation#methodName(String)` |

## Migrating to 4.16

### Breaking Changes

- Drop support for API 21 and 22. Robolectric now supports API 23 (M) up to 36 (Baklava).

### Deprecations

| Deprecated symbol          | Replacement                                                                              |
|----------------------------|------------------------------------------------------------------------------------------|
| `TextLayoutMode`           | `TextLayoutMode.Mode.REALISTIC` is the default, and usages of these APIs can be removed. |
| `TextLayoutModeConfigurer` | `TextLayoutMode.Mode.REALISTIC` is the default, and usages of these APIs can be removed. |

### Removals

| Removed symbol                                                        | Replacement                                                                                 |
|-----------------------------------------------------------------------|---------------------------------------------------------------------------------------------|
| `org.robolectric:shadows-playservices`                                | Use APIs provided by Google Play Services libraries                                         |
| `FakeHttp#addPendingHttpResponseWithContentType(int, String, Header)` | `FakeHttp.getFakeHttpLayer().addPendingHttpResponse(statusCode, responseBody, contentType)` |
| `ShadowDefaultRequestDirector#getSentHttpRequest(int)`                | `FakeHttp.getFakeHttpLayer().getSentHttpRequestInfo(index).getHttpRequest()`                |
| `ShadowDefaultRequestDirector#getSentHttpRequestInfo(int)`            | `FakeHttp.getFakeHttpLayer().getSentHttpRequestInfo(index)`                                 |

## Migrating to 4.15

### Deprecations

| Deprecated symbol                                                            | Replacement                                                                                                                       |
|------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------|
| `org.robolectric:shadows-playservices`                                       | Use APIs provided by Google Play Services libraries                                                                               |
| `ActivityController#configurationChange(Configuration, DisplayMetrics, int)` | `ActivityController#configurationChange(Configuration, DisplayMetrics)`                                                           |
| `AttributeSetBuilder`                                                        | `Xml#asAttributeSet()`                                                                                                            |
| `Config.Builder#setAssetDir()`                                               | See [build system integration][build-system-integration]                                                                          |
| `Config.Builder#setLibraries()`                                              | See [build system integration][build-system-integration]                                                                          |
| `Config.Builder#setPackageName()`                                            | See [build system integration][build-system-integration]                                                                          |
| `Config.Builder#setResourceDir()`                                            | See [build system integration][build-system-integration]                                                                          |
| `Robolectric#buildAttributeSet()`                                            | `Robolectric#getAttributeSetFromXml()`                                                                                            |
| `Robolectric#flushBackgroundThreadScheduler()`                               | `ShadowLooper#runToEndOfTasks()`                                                                                                  |
| `Robolectric#flushForegroundThreadScheduler()`                               | `ShadowLooper#runToEndOfTasks()`                                                                                                  |
| `Robolectric#getBackgroundThreadScheduler()`                                 | This is only needed in the `LEGACY` looper mode. We strongly encourage you to use the `PAUSED` looper mode (which is the default) |
| `Robolectric#getForegroundThreadScheduler()`                                 | This is only needed in the `LEGACY` looper mode. We strongly encourage you to use the `PAUSED` looper mode (which is the default) |
| `RuntimeEnvironment#getMasterScheduler()`                                    | This is only needed in the `LEGACY` looper mode. We strongly encourage you to use the `PAUSED` looper mode (which is the default) |
| `RuntimeEnvironment#setMasterScheduler()`                                    | This is only needed in the `LEGACY` looper mode. We strongly encourage you to use the `PAUSED` looper mode (which is the default) |
| `ShadowApplication#runBackgroundTasks()`                                     | This is only needed in the `LEGACY` looper mode. We strongly encourage you to use the `PAUSED` looper mode (which is the default) |
| `ShadowAssetInputStream#isNinePatch()`                                       | Only use this in `LEGACY` graphics mode                                                                                           |
| `ShadowRoleManager#addHeldRole()`                                            | `ShadowRoleManager#addRoleHolder()`                                                                                               |
| `ShadowRoleManager#addAvailableRole()`                                       | `ShadowRoleManager#addRoleHolder()`                                                                                               |
| `ShadowRoleManager#removeAvailableRole()`                                    | `ShadowRoleManager#removeRoleHolder()`                                                                                            |
| `ShadowRoleManager#removeHeldRole()`                                         | `ShadowRoleManager#removeRoleHolder()`                                                                                            |

### Removals

| Removed symbol                                     | Replacement                                                    |
|----------------------------------------------------|----------------------------------------------------------------|
| `org.robolectric:shadows-multidex`                 | No longer needed with min SDK being 21+                        |
| `AndroidManifest#supportsBinaryResourcesMode()`    | N/A (it always returned `true`)                                |
| `AndroidManifest#supportsLegacyResourcesMode()`    | N/A (it always returned `false`)                               |
| `ConfigMerger`                                     | `Provider<Config>`                                             |
| `DependencyResolver#getLocalArtifactUrls()`        | N/A (overriding `getLocalArtifactUrl()` is enough)             |
| `Fs#fileFromPath(path)`                            | `Fs.fromUrl(path)`                                             |
| `Fs#newFile(file)`                                 | `file.toPath()`                                                |
| `FsFile`                                           | `Path`                                                         |
| `FsFile#getPath()`                                 | `Fs.externalize(path)`                                         |
| `FsFile#join(name)`                                | `path.resolve(name)`                                           |
| `InvokeDynamicClassInstrumentor`                   | `ClassInstrumentor`                                            |
| `IShadow#directlyOn(T, Class<T>)`                  | Use a combination of `Reflector` and `Direct`                  |
| `MavenManifestFactory`                             | See [build system integration][build-system-integration]       |
| `PackageItemData#getClassName()`                   | `PackageItemData#getName()`                                    |
| `ProxyMaker`                                       | Use a combination of `Reflector` and `Direct`                  |
| `Qualifiers#addScreenWidth()`                      | `Configuration#screenWidthDp`                                  |
| `Qualifiers#addSmallestScreenWidth()`              | `Configuration#smallestScreenWidthDp`                          |
| `Qualifiers#getOrientation()`                      | `Configuration#orientation`                                    |
| `Qualifiers#getPlatformVersion()`                  | `Build.VERSION#SDK_INT`                                        |
| `Qualifiers#getScreenWidth()`                      | `Configuration#screenWidthDp`                                  |
| `Qualifiers#getSmallestScreenWidth()`              | `Configuration#smallestScreenWidthDp`                          |
| `RoboSettings`                                     | Read/write the `robolectric.scheduling.global` system property |
| `Scheduler#idleConstantly()`                       | `Scheduler#setIdleState()`                                     |
| `SdkPicker`                                        | `DefaultSdkPicker`                                             |
| `Shadow#directlyOn(T, Class<T>)`                   | Use a combination of `Reflector` and `Direct`                  |
| `ShadowApplication#addWakeLock()`                  | Use the `PowerManager` APIs                                    |
| `ShadowApplication#clearWakeLocks()`               | `ShadowPowerManager#clearWakeLocks()`                          |
| `ShadowApplication#getAppWidgetManager()`          | `Context#getSystemService(Context.APPWIDGET_SERVICE)`          |
| `ShadowApplication#getBluetoothAdapter()`          | `BluetoothAdapter#getDefaultAdapter()`                         |
| `ShadowApplication#getForegroundThreadScheduler()` | Use the `PAUSED` looper mode (which is the default)            |
| `ShadowApplication#getInstance()`                  | `ApplicationProvider#getApplicationContext()`                  |
| `ShadowApplication#getLatestWakeLock()`            | `ShadowPowerManager#getLatestWakeLock()`                       |
| `ShadowApplication#getSingleton()`                 | N/A                                                            |
| `ShadowAssetInputStream#getDelegate()`             | N/A                                                            |
| `ShadowImpl#directlyOn(T, Class<T>)`               | Use a combination of `Reflector` and `Direct`                  |
| `ShadowMap#convertToShadowName()`                  | N/A                                                            |

### Other Changes

- `TestLifecycle` no longer has a generic type.
- Renamed `ActivityData#isClearTaskOnLaungh()` into `ActivityData#isClearTaskOnLaunch()`.
- Renamed `ResourceIds#makeIdentifer()` into `ResourceIds#makeIdentifier()`.

## Migrating to 4.14

### Deprecations

| Deprecated symbol                  | Replacement                                              |
|------------------------------------|----------------------------------------------------------|
| `org.robolectric:shadows-multidex` | No longer needed with min SDK being 21+                  |
| `Implements#looseSignatures()`     | Use either `@ClassName` or `@Implementation(methodName)` |
| `Supercedes`                       | `Supersedes`                                             |

### Removals

| Removed symbol     | Replacement                                                                   |
|--------------------|-------------------------------------------------------------------------------|
| `FragmentTestUtil` | See [Test your fragments](https://developer.android.com/guide/fragments/test) |

## Migrating to 4.13

### Breaking Changes

- This release bumps the min SDK version from 19 to 21, following the move made by the AndroidX
  ecosystem.

### Deprecations

| Deprecated symbol | Replacement                                            |
|-------------------|--------------------------------------------------------|
| `Scheduler`       | Use `LooperMode.Mode.PAUSED` and `ShadowLooper`'s APIs |

### Removals

| Removed symbol                            | Replacement                      |
|-------------------------------------------|----------------------------------|
| `Qualifiers#addPlatformVersion()`         | N/A                              |
| `RuntimeEnvironment#useLegacyResources()` | N/A (it always returned `false`) |

## Migrating to 4.12

### Deprecations

| Deprecated symbol                      | Replacement              |
|----------------------------------------|--------------------------|
| `RoboSettings#isUseGlobalScheduler()`  | `LooperMode.Mode.PAUSED` |
| `RoboSettings#setUseGlobalScheduler()` | `LooperMode.Mode.PAUSED` |

### Removals

| Removed symbol                               | Replacement        |
|----------------------------------------------|--------------------|
| `RobolectricTestRunner#getConfig()`          | `Provider<Config>` |
| `RuntimeEnvironment#setUseLegacyResources()` | N/A                |

## Migrating to 4.11

### Breaking Changes

- This release bumps the min SDK version from 16 to 19, following the move made by the AndroidX
  ecosystem.

### Deprecations

| Deprecated symbol    | Replacement                            |
|----------------------|----------------------------------------|
| `BackgroundTestRule` | `LooperMode.Mode.INSTRUMENTATION_TEST` |

## Migrating to 4.10

### Removals

| Removed symbol          | Replacement |
|-------------------------|-------------|
| `Util#intArrayToList()` | N/A         |

## Migrating to 4.9

### Deprecations

| Deprecated symbol       | Replacement |
|-------------------------|-------------|
| `Util#intArrayToList()` | N/A         |

### Removals

| Removed symbol                      | Replacement                                                                   |
|-------------------------------------|-------------------------------------------------------------------------------|
| `org.robolectric:shadows-supportv4` | See [Test your fragments](https://developer.android.com/guide/fragments/test) |

## Migrating to 4.8

### Deprecations

| Deprecated symbol           | Replacement |
|-----------------------------|-------------|
| `SupportFragmentController` | N/A         |

### Removals

| Removed symbol    | Replacement |
|-------------------|-------------|
| `ShadowScroller`  | N/A         |
| `ShadowTextPaint` | N/A         |
| `ShadowsPlugin`   | N/A         |

## Migrating to 4.7

### Deprecations

| Deprecated symbol                   | Replacement                |
|-------------------------------------|----------------------------|
| `ShadowSwipeRefreshLayout`          | N/A                        |
| `directlyOn` proxy version          | `@Direct` with `reflector` |
| `org.robolectric:shadows-supportv4` | N/A                        |

### Removals

| Removed symbol         | Replacement |
|------------------------|-------------|
| `ShadowBaseLooper`     | N/A         |
| `OldClassInstrumentor` | N/A         |

## Migrating to 4.6

### Deprecations

| Deprecated symbol             | Replacement |
|-------------------------------|-------------|
| `RoboExecutorService`         | N/A         |
| `TextLayoutMode`              | N/A         |
| `ShadowBitmapFactory` methods | N/A         |

### Removals

| Removed symbol                                   | Replacement |
|--------------------------------------------------|-------------|
| `ShadowBuild.Q`                                  | N/A         |
| `ShadowIntrumentation#execStartActivityAsCaller` | N/A         |
| `ShadowBluetoothAdapter#getBluetoothLeAvertiser` | N/A         |

## Migrating to 4.5

### Removals

| Removed symbol          | Replacement        |
|-------------------------|--------------------|
| `RoboCharsets`          | `StandardCharsets` |
| `ShadowContentObserver` | N/A                |
| `ShadowPhoneAccount`    | N/A                |
| `ShadowDateFormat`      | N/A                |

## Migrating to 4.4

### Deprecations

| Deprecated symbol                       | Replacement                                 |
|-----------------------------------------|---------------------------------------------|
| `ShadowContentProviderOperation` APIs   | N/A                                         |
| `ShadowTelephonyManager#setNetworkType` | `ShadowTelephonyManager#getDataNetworkType` |
| `LooperMode.LEGACY`                     | `LooperMode.PAUSED`                         |

### Removals

| Removed symbol                      | Replacement |
|-------------------------------------|-------------|
| `ShadowKeyguardManager#getCallback` | N/A         |
| `ShadowOverscroller`                | N/A         |

## Migrating to 4.3

### Deprecations

| Deprecated symbol                | Replacement |
|----------------------------------|-------------|
| `ShadowRealisticAsyncTaskLoader` | N/A         |
| Some methods in `ShadowView`     | Espresso    |

### Removals

| Removed symbol        | Replacement         |
|-----------------------|---------------------|
| `ShadowExifInterface` | Call actual methods |
| `ShadowHandler`       | N/A                 |

## Migrating to 4.2

### Deprecations

| Deprecated symbol                              | Replacement        |
|------------------------------------------------|--------------------|
| `Robolectric#setupActivity`                    | `ActivityScenario` |
| `RobolectricTestRunner#buildGlobalConfig()`    | N/A                |
| `ShadowPackageManager#addResolveInfoForIntent` | N/A                |

### Removals

| Removed symbol        | Replacement |
|-----------------------|-------------|
| `DefaultConfigMerger` | N/A         |

## Migrating to 4.1

### Deprecations

| Deprecated symbol                 | Replacement                           |
|-----------------------------------|---------------------------------------|
| `ShadowPackageManager#addPackage` | `ShadowPackageManager#installPackage` |

### Removals

| Removed symbol                          | Replacement |
|-----------------------------------------|-------------|
| `ShadowApplication#getLayoutInflater()` | N/A         |
| `RoboLayoutInflator`                    | N/A         |
| `ShadowHandler`                         | N/A         |
| `ShadowView#getDrawingCache()`          | N/A         |

<!-- markdownlint-disable-next-line MD033 -->
## Migrating to 4.0<a name="migrating-to-40"></a>

### Project Configuration

Robolectric 4.0 requires Android Gradle Plugin 3.2 or greater.

Update the configuration in your module's `build.gradle`/`build.gradle.kts` file:

/// tab | Groovy

```groovy
android {
  compileSdkVersion 28 // Or newer
  testOptions.unitTests.includeAndroidResources = true
}
```

///

/// tab | Kotlin

```kotlin
android {
  compileSdkVersion = 28 // Or newer
  testOptions.unitTests.isIncludeAndroidResources = true
}
```

///

Add the following in your `gradle.properties` file:

```properties
android.enableUnitTestBinaryResources=true
```

If you have dependencies on `com.android.support.test`, switch them to `androidx.test`; see
[Migrate to AndroidX][migrate-to-androidx].

### Deprecations

| 3.8                                        | 4.0                                                                                               |
|--------------------------------------------|---------------------------------------------------------------------------------------------------|
| `ShadowApplication.getInstance()`          | [`RuntimeEnvironment.application`][runtime-environment-application-javadoc]                       |
| `ShadowApplication.getLatestAlertDialog()` | [`ShadowAlertDialog.getLatestAlertDialog()`][shadow-alert-dialog-get-latest-alert-dialog-javadoc] |
| `ShadowApplication.getLatestDialog()`      | [`ShadowDialog.getLatestDialog()`][shadow-dialog-get-latest-dialog-javadoc]                       |
| `ShadowApplication.getLatestPopupMenu()`   | [`ShadowPopupMenu.getLatestPopupMenu()`][shadow-popup-menu-get-latest-popup-menu-javadoc]         |
| `ShadowLooper.getShadowMainLooper()`       | [`shadowOf(Looper.getMainLooper())`][shadow-of-looper-javadoc]                                    |

The [automatic migration tool](automated-migration.md) includes a migration to help with this.

The following attributes of the [`@Config`][config-javadoc] annotation are no longer supported when
using binary resources mode:

- [`assetDir`][config-asset-dir-javadoc] and [`resourceDir`][config-resource-dir-javadoc]: follow
  the recommended file structure of your build system.
- [`manifest`][config-manifest-javadoc]: Robolectric always uses the merged manifest generated by
  the Android toolchain. If your test was using a custom manifest you'll need to adapt it to not
  rely on that.
- [`packageName`][config-package-name-javadoc]: to change your package name, override the
  `applicationId` in your build system.

### Improper Use of Shadows

Prior to Robolectric 4.0, it was possible (but ill-advised) to get the shadow for an Android
framework object and invoke framework methods there. This could result in unexpected behavior (e.g.,
code in overridden methods in subclasses wouldn't be called). Shadow implementation methods are now
marked `protected` to guard against this. Always invoke framework methods directly on the Android
class.

| 3.8                                      | 4.0                                                                      |
|------------------------------------------|--------------------------------------------------------------------------|
| `shadowOf(activity).finish();`           | [`activity.finish()`][activity-finish-documentation]                     |
| `ShadowSystemClock.currentTimeMillis();` | [`System.currentTimeMillis()`][system-current-time-millis-documentation] |

The [automatic migration tool](automated-migration.md) will fix most of these for you.

### `androidx.test`

Robolectric 4.0 includes initial support for [`androidx.test` APIs][androidx-test-apis]. We strongly
recommend adding the latest version of `androidx.test:core` as a test dependency and using those
APIs whenever possible rather than using Robolectric-specific APIs.

| 3.8                              | 4.0                                                                                                         |
|----------------------------------|-------------------------------------------------------------------------------------------------------------|
| `RuntimeEnvironment.application` | [`ApplicationProvider.getApplicationContext()`][application-provider-get-application-context-documentation] |
| `ShadowMotionEvent`              | [`MotionEventBuilder`][motion-event-builder-documentation]                                                  |

### Troubleshooting

Robolectric 4.0 replaces its old home-grown resource handling code with a direct adaptation of
Android's resource handling code, using the full Android toolchain. This greatly improves fidelity
to the behavior of a real Android device, but if your tests were relying on the quirks of the old
code, you may need to fix your tests.

Some likely issues include:

!!! quote ""

    > android.view.InflateException: Binary XML file line #3: Failed to resolve attribute at index
    > 17: TypedValue{t=0x2/d=0x7f01000e a=-1}

    This happens when your [`Activity`][activity-documentation] is using a theme that lacks values
    for certain attributes used by layouts. Make sure you've specified an appropriate theme for your
    activities in your `AndroidManifest`.

<!-- markdownlint-disable-next-line MD053 -->
[activity-documentation]: https://developer.android.com/reference/android/app/Activity
[activity-finish-documentation]: https://developer.android.com/reference/android/app/Activity#finish()
[androidx-test-apis]: https://developer.android.com/reference/androidx/test/package-summary
[application-provider-get-application-context-documentation]: https://developer.android.com/reference/androidx/test/core/app/ApplicationProvider#getApplicationContext()
[build-system-integration]: https://robolectric.org/build-system-integration
[config-asset-dir-javadoc]: javadoc/latest/org/robolectric/annotation/Config.html#assetDir()
[config-javadoc]: javadoc/latest/org/robolectric/annotation/Config.html
[config-manifest-javadoc]: javadoc/latest/org/robolectric/annotation/Config.html#manifest()
[config-package-name-javadoc]: javadoc/latest/org/robolectric/annotation/Config.html#packageName()
[config-resource-dir-javadoc]: javadoc/latest/org/robolectric/annotation/Config.html#resourceDir()
[migrate-to-androidx]: https://developer.android.com/jetpack/androidx/migrate
[motion-event-builder-documentation]: https://developer.android.com/reference/androidx/test/core/view/MotionEventBuilder
[runtime-environment-application-javadoc]: javadoc/latest/org/robolectric/RuntimeEnvironment.html#application
[shadow-alert-dialog-get-latest-alert-dialog-javadoc]: javadoc/latest/org/robolectric/shadows/ShadowAlertDialog.html#getLatestAlertDialog()
[shadow-dialog-get-latest-dialog-javadoc]: javadoc/latest/org/robolectric/shadows/ShadowDialog.html#getLatestDialog()
[shadow-of-looper-javadoc]: javadoc/latest/org/robolectric/Shadows.html#shadowOf(android.os.Looper)
[shadow-popup-menu-get-latest-popup-menu-javadoc]: javadoc/latest/org/robolectric/shadows/ShadowPopupMenu.html#getLatestPopupMenu()
[system-current-time-millis-documentation]: https://developer.android.com/reference/java/lang/System#currentTimeMillis()

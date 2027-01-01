# Vendored libxposed 102.0.0 JARs

All three files are `classes.jar` extracted from the Maven Central AARs of the libxposed
102.0.0 release (Apache-2.0):

- `libxposed-api-102.0.0.jar` = `classes.jar` of `io.github.libxposed:api:102.0.0`
  (https://repo1.maven.org/maven2/io/github/libxposed/api/102.0.0/api-102.0.0.aar)
  — used as `compileOnly` (Vector's framework classloader supplies `io.github.libxposed.api.*`
  at runtime; bundling the API would make Vector reject the module) and as `testImplementation`
  for the pure-JVM `FeatureHostTest`.
- `libxposed-service-102.0.0.jar` = `classes.jar` of `io.github.libxposed:service:102.0.0`
  (https://repo1.maven.org/maven2/io/github/libxposed/service/102.0.0/service-102.0.0.aar)
  — manager-side client (`XposedService`, `XposedServiceHelper`, `XposedProvider`, `HookedTarget`).
- `libxposed-interface-102.0.0.jar` = `classes.jar` of `io.github.libxposed:interface:102.0.0`
  (https://repo1.maven.org/maven2/io/github/libxposed/interface/102.0.0/interface-102.0.0.aar)
  — generated AIDL interfaces (`IXposedService`, callbacks).

Why vendored JARs: all three AARs declare `minCompileSdk=37`, so consuming them as AAR
dependencies fails `checkDebugAarMetadata` on AGP 8.7.3 / compileSdk 35. Plain JARs have no AAR
metadata; D8 desugars the service classes (including `HotReloadResult`) for minSdk 26.
The `XposedProvider` manifest entry is declared by hand in `app/src/main/AndroidManifest.xml`.

Licenses: Apache-2.0. Sources: https://github.com/libxposed/api/tree/102.0.0 and
https://github.com/libxposed/service/tree/102.0.0.

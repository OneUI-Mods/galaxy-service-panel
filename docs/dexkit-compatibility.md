# Cached target discovery

Each application contains its own DexKit 2.3.1 dependency, target profiles, provider and private cache. It works independently: neither OneUI Mods Manager, another module nor a shared companion service is needed. The provider is part of this APK and serves only that module’s authenticated hook-host processes; result reads and one-time feature commits validate the caller UID, fixed rule family and installed target paths. No network lookup or shared discovery database is used.

## Discovery lifetime

The provider reads and writes discovery results on a serial worker. Each generation includes the profile schema and digest, module version, Android SDK and build fingerprint, target version and update time, base and split APK metadata, and the reset nonce. A cached result avoids loading DexKit or hashing the APK again. A manual reset invalidates outstanding results immediately, then queues file cleanup and new discovery on the same worker.

A missing target identity, a temporary native loading failure or a storage error leaves the provider unready. The host observes changes and backs off from one second to one minute between retries. The provider requires the Activity class and all four lifecycle methods before returning a ready snapshot. A missing or ambiguous binding, a corrupt result or a permanent discovery failure waits for a new generation. Interrupted exploration is limited to three attempts. The observer remains registered until retirement so a manual reset can resume installation in the same process.

## Proof and compatibility boundaries

Android 15, 16, and 17 have separate profiles. APK hashes retain reviewed exact descriptors. On an unknown APK, resolution requires a unique semantic-string match, a meaningful unchanged class name with multiple matching method contracts, or a proven owner/type relationship. Methods also require parameter, return and static shapes; fields require types plus names or matched readers/writers. Ambiguous or missing bindings disable their feature. Aliases are scoped by APK and defining ClassLoader, not by an obfuscated name alone.

Unknown host versions and all hot reloads wait asynchronously for a verified snapshot. On a cold start, reviewed versions can register using the original names after checking the Activity and method signatures. A failed proof retains the original application behavior. Existing model, SDK, firmware, resource and native-code guards remain. Exact application-version gates are lifted only when the complete recorded contract is proven. Discovery does not guarantee compatibility with arbitrary UI, resources, OS internals, native offsets, protocols or behavior changes.

## Rebuilding and verification

Run the repository's tests, lint, release build and license checks. Cache regression tests cover reuse, negative results, updates, concurrency, interruption, corruption and encoding. Offline tests additionally exercised real DexKit against renamed/ambiguous fixture APKs and the reviewed Android 16/17 APKs. Native arm64/x86_64 load segments use 16 KiB alignment. Tests do not establish future firmware behavior.

Profiles contain bounded selectors and signatures, not APKs, credentials, application databases, ROM images or user content. The external update-resilience test suite and local device evidence must remain separate from distribution. See [dependency licensing and replacement](dexkit-licensing.md).

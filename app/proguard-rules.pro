# MultiDrive uses no reflection-based model binding (no Gson/Moshi/kotlinx.serialization,
# no @Parcelize) — Drive JSON is parsed by hand in DriveApi.kt — so the defaults below, plus
# the consumer rules AndroidX/Compose/Play Services ship with their own AARs, should be enough.
# If a release build misbehaves in a way a debug build doesn't, that's the first place to look:
# add a -keep rule here for whatever class R8 removed or renamed, re-test, repeat.

# Keeps line numbers in stack traces useful without keeping full file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

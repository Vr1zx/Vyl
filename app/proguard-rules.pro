# Vyl release shrinking/obfuscation rules.

# Keep metadata that reflection-heavy libraries (kotlinx.serialization-style
# lookups, annotations) rely on. Compose and AndroidX ship consumer rules.
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature

# The wire protocol is plain org.json (a platform API on Android), so no
# reflection keep rules are needed for model classes.

# Coroutines: R8 handles the shipped rules; silence optional integrations.
-dontwarn kotlinx.coroutines.**

# Keep line numbers out of the shipped APK, but keep source file names off too.
-renamesourcefileattribute SourceFile

# Keep model classes for Gson. The release build shrinks and
# renames code, and Gson matches JSON keys to field names, so
# every class Gson reads or writes keeps its field names. That
# covers the model package and the data package response classes
# (auth replies, link replies, stored history). Without these
# rules a release build parses login and link replies as empty.
-keep class xyz.prognoslabs.app.model.** { *; }
-keep class xyz.prognoslabs.app.data.** { *; }

# The native speech bridge is called from native code by name.
-keep class xyz.prognoslabs.app.voice.SpeechNative { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# App code uses no reflection.

# ML Kit (QR scanner, text of a timetable photo) names its component registrars in the manifest and creates them by
# name with an empty constructor. Its own rules keep only the classes; since AGP 9 R8 no longer keeps the constructor
# with them, so the registrars could not be created, their components were missing, and the first use ended in a
# NullPointerException, in the minified phone build only (user, 2026-12-26). CI checks the APK for them.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# Rhino (shared planner.js runtime) loads its built-in objects and the regexp engine reflectively
# (LazilyLoadedCtor by class name, ServiceLoader for RegExpLoader). Keep its runtime package.
-keep class org.mozilla.javascript.** { *; }
-keepnames class org.mozilla.classfile.** { *; }
# Only reached by features this app never uses: JavaBean <-> JSON conversion (java.beans.Introspector)
# and JVM bytecode generation (StackWalker); Android runs Rhino in interpreted mode.
-dontwarn java.beans.**
-dontwarn java.lang.StackWalker
-dontwarn java.lang.StackWalker$**
-dontwarn javax.lang.model.**
-dontwarn jdk.dynalink.**

# sherpa-onnx (voice wake): its JNI code looks up Kotlin classes, fields and methods by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }

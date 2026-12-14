# App code uses no reflection.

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

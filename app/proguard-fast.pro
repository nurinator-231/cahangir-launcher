# "fast" build type only (see app/build.gradle.kts): same shrinking and optimisation as release, but class and method
# names stay readable in crash logs from the phone.
-dontobfuscate

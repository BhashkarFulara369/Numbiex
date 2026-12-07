# jSerialComm ships Android USB support in its JVM artifact. These classes are
# unreachable in the Windows desktop app and their Android SDK references are
# intentionally absent from the desktop ProGuard classpath.
-dontwarn com.fazecast.jSerialComm.android.**
-dontwarn android.**

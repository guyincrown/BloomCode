-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Discord Social SDK calls back into these classes from native code.
-keep class com.discord.socialsdk.** { *; }
-keep interface com.discord.socialsdk.** { *; }
-dontwarn com.discord.socialsdk.**
-keep class org.webrtc.** { *; }

# JNI bridges (names must match the C++ in src/main/cpp).
-keep class com.bloomcode.ide.rpc.DiscordNative { *; }
-keep class com.bloomcode.ide.runtime.NodeNative { *; }

# JGit references optional classes that are not present on Android.
-dontwarn org.eclipse.jgit.**
-dontwarn javax.management.**
-dontwarn java.lang.management.**
-dontwarn org.ietf.jgss.**
-dontwarn com.jcraft.**
-dontwarn org.slf4j.**

# JNA / lazysodium (Actions secrets encryption)
-keep class com.sun.jna.** { *; }
-keep class com.goterl.lazysodium.** { *; }
-dontwarn java.awt.**

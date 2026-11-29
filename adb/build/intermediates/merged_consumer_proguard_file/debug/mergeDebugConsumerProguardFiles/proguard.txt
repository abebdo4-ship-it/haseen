# LibADB loads Conscrypt by name and calls Conscrypt.exportKeyingMaterial through reflection.
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-keep class com.android.org.conscrypt.** { *; }
-dontwarn com.android.org.conscrypt.**
# BouncyCastle classes used for HKDF / AES-GCM in pairing.
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn org.bouncycastle.**

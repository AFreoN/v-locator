# Google code scanner (ML Kit) registers its internal components by reflection. With R8 full mode
# some of them are stripped, and GmsBarcodeScanning.getClient() crashes with a NullPointerException
# in release builds only. Keep ML Kit intact (adds well under 1 MB).
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_code_scanner.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }

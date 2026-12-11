# Aliyun OSS SDK uses reflection on its model classes.
-keep class com.alibaba.sdk.android.oss.** { *; }
-dontwarn com.alibaba.sdk.android.oss.**
-dontwarn okio.**
-dontwarn org.apache.commons.codec.binary.**

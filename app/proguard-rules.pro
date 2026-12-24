# Pocket NOC R8 / ProGuard rules
-keep class com.pocketnoc.model.** { *; }
-keep class com.pocketnoc.data.NocDb* { *; }
-keep class com.pocketnoc.data.SampleEntity { *; }
-keep class com.pocketnoc.data.SampleDao* { *; }
-keep class com.pocketnoc.worker.** { *; }
-keep class com.pocketnoc.widget.** { *; }
-keep class com.pocketnoc.network.WebhookRetryWorker { *; }
-keep class com.pocketnoc.worker.GuardWatchdogWorker { *; }

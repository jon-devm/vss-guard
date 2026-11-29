# Serviços e workers são achados pelo nome no manifesto / WorkManager.
-keep class lat.vss.guard.service.** { *; }
-keep class * extends androidx.work.ListenableWorker { <init>(...); }

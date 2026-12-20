# Glance instantiates callbacks by class name from PendingIntents.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { public <init>(); }
-keep class * extends androidx.work.ListenableWorker { public <init>(...); }

# WorkManager (which Glance uses to draw the widget) creates these classes by reflection, and
# R8's full mode drops constructors it sees no call to: 0.1.0 crashed on launch (the Room
# database) and 0.1.1 never drew the widget (the input merger and the workers).
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
# Glance creates widget action callbacks (the month arrows) by reflection too: without this the
# arrows did nothing in every release up to 0.1.6.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# WorkManager (used by Glance for the widget) creates its Room database by reflection; R8
# removed the generated implementation and the release crashed on launch (0.1.0).
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Keep KArchiver Text runtime classes
-keep class com.kerneldroid.karchiver.text.api.** { *; }
-keep class com.kerneldroid.karchiver.text.ui.KArchiverTextActivity { *; }
-keep class com.kerneldroid.karchiver.text.ui.KArchiverTextViewModel {
    public <init>();
}
